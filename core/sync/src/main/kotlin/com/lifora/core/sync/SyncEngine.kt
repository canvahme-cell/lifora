package com.lifora.core.sync

import android.database.Cursor
import androidx.sqlite.db.SupportSQLiteDatabase
import com.lifora.core.database.SyncSchema
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.util.Base64

/** The server side of sync, as the engine sees it (Supabase in the app, a fake in tests). */
interface SyncRemote {
    fun pull(sinceRev: Long, limit: Int): List<RemoteRow>
    fun push(rows: List<RemoteRow>): Int
}

/** Vault header hooks: the vault key travels only wrapped by the master password (see SecretsRepository). */
interface VaultHeaderSync {
    fun header(): Pair<String, Long>?
    /** Returns false when the cloud holds a different vault than this phone. */
    fun adopt(text: String, updatedAt: Long): Boolean
}

data class SyncReport(val pulled: Int, val pushed: Int, val lastRev: Long, val vaultConflict: Boolean)

/**
 * Two-way sync of every tracked table. Pull first (newer edits win; a pending local edit that is newer is kept),
 * then push the outbox. Rows are moved as JSON of their columns, so every table syncs the same way.
 */
class SyncEngine(private val db: SupportSQLiteDatabase) {

    fun pendingCount(): Int = db.query("SELECT COUNT(*) FROM sync_outbox").use { if (it.moveToFirst()) it.getInt(0) else 0 }

    /** Puts every existing row in the outbox, for the first sync of an account on this phone. */
    fun enqueueAll() {
        val now = System.currentTimeMillis()
        SyncSchema.syncedTables(db).forEach { t ->
            val pk = SyncSchema.pkColumns(db, t).takeIf { it.isNotEmpty() } ?: return@forEach
            val expr = pk.joinToString(" || '|' || ") { "CAST(\"$it\" AS TEXT)" }
            db.execSQL("INSERT OR IGNORE INTO sync_outbox (tbl, pk, at) SELECT '$t', $expr, $now FROM \"$t\"")
        }
    }

    fun clearOutbox() = db.execSQL("DELETE FROM sync_outbox")

    fun sync(remote: SyncRemote, sinceRev: Long, vault: VaultHeaderSync? = null, lastVaultPush: Long = 0, onVaultPushed: (Long) -> Unit = {}): SyncReport {
        var rev = sinceRev
        var pulled = 0
        var conflict = false
        val tables = SyncSchema.syncedTables(db).toSet()
        while (true) {
            val page = remote.pull(rev, PAGE)
            if (page.isEmpty()) break
            // One transaction per page: the app's own writes wait, so none happens while tracking is paused.
            db.beginTransaction()
            try {
                page.forEach { r ->
                    when {
                        r.tbl == VAULT -> if (vault != null && r.data != null && !r.deleted) {
                            val text = r.data["header"]?.jsonPrimitive?.contentOrNull
                            if (text != null && !vault.adopt(text, r.updatedAt)) conflict = true
                        }
                        r.tbl in tables -> if (apply(r)) pulled++
                    }
                    rev = maxOf(rev, r.rev)
                }
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
            if (page.size < PAGE) break
        }
        var pushed = 0
        while (true) {
            val batch = outbox(PAGE)
            if (batch.isEmpty()) break
            val rows = batch.map { (tbl, pk, at) -> readRow(tbl, pk, at) }
            remote.push(rows)
            batch.forEach { (tbl, pk, at) -> db.execSQL("DELETE FROM sync_outbox WHERE tbl = ? AND pk = ? AND at = ?", arrayOf<Any>(tbl, pk, at)) }
            pushed += rows.size
            if (batch.size < PAGE) break
        }
        if (vault != null && !conflict) {
            vault.header()?.let { (text, at) ->
                if (at > lastVaultPush) {
                    remote.push(listOf(RemoteRow(VAULT, "header", buildJsonObject { put("header", JsonPrimitive(text)) }, at, false)))
                    onVaultPushed(at)
                }
            }
        }
        return SyncReport(pulled, pushed, rev, conflict)
    }

    private fun outbox(limit: Int): List<Triple<String, String, Long>> =
        db.query("SELECT tbl, pk, at FROM sync_outbox ORDER BY at LIMIT $limit").use { c ->
            buildList { while (c.moveToNext()) add(Triple(c.getString(0), c.getString(1), c.getLong(2))) }
        }

    private fun where(table: String, pk: String): Pair<String, Array<Any>> {
        val cols = SyncSchema.pkColumns(db, table)
        val values = pk.split('|', limit = cols.size)
        return cols.joinToString(" AND ") { "CAST(\"$it\" AS TEXT) = ?" } to values.toTypedArray<Any>()
    }

    /** The row as JSON, or a deletion marker when it no longer exists. */
    private fun readRow(table: String, pk: String, at: Long): RemoteRow {
        val (w, args) = where(table, pk)
        db.query("SELECT * FROM \"$table\" WHERE $w", args).use { c ->
            if (!c.moveToFirst()) return RemoteRow(table, pk, null, at, deleted = true)
            val data = rowJson(c)
            val updated = listOf("updated_at", "created_at", "at").firstNotNullOfOrNull { k -> data[k]?.jsonPrimitive?.longOrNull } ?: at
            return RemoteRow(table, pk, data, maxOf(updated, 0), deleted = false)
        }
    }

    /** Writes a pulled row unless this phone has a newer pending edit of it. Returns true when applied. */
    private fun apply(r: RemoteRow): Boolean {
        val pending = db.query("SELECT at FROM sync_outbox WHERE tbl = ? AND pk = ?", arrayOf<Any>(r.tbl, r.pk)).use { if (it.moveToFirst()) it.getLong(0) else null }
        if (pending != null) {
            val local = readRow(r.tbl, r.pk, pending)
            if (local.updatedAt > r.updatedAt) return false
        }
        db.execSQL("UPDATE sync_flag SET v = 1")
        try {
            val (w, args) = where(r.tbl, r.pk)
            if (r.deleted || r.data == null) {
                db.execSQL("DELETE FROM \"${r.tbl}\" WHERE $w", args)
            } else {
                val cols = SyncSchema.columns(db, r.tbl)
                val names = cols.map { it.first }.filter { r.data.containsKey(it) }
                val pk = cols.filter { it.second > 0 }.sortedBy { it.second }.map { it.first }
                if (names.isEmpty()) return false
                val update = names.filter { it !in pk }.joinToString(", ") { "\"$it\" = excluded.\"$it\"" }
                val sql = "INSERT INTO \"${r.tbl}\" (${names.joinToString(", ") { "\"$it\"" }}) VALUES (${names.joinToString(", ") { "?" }}) " +
                    "ON CONFLICT (${pk.joinToString(", ") { "\"$it\"" }}) DO " + (if (update.isEmpty()) "NOTHING" else "UPDATE SET $update")
                db.execSQL(sql, names.map { value(r.data[it]!!) }.toTypedArray())
            }
            db.execSQL("DELETE FROM sync_outbox WHERE tbl = ? AND pk = ?", arrayOf<Any>(r.tbl, r.pk))
        } finally {
            db.execSQL("UPDATE sync_flag SET v = 0")
        }
        return true
    }

    companion object {
        const val PAGE = 400
        const val VAULT = "vault_header"

        fun rowJson(c: Cursor): JsonObject = buildJsonObject {
            for (i in 0 until c.columnCount) {
                val v: JsonElement = when (c.getType(i)) {
                    Cursor.FIELD_TYPE_NULL -> JsonNull
                    Cursor.FIELD_TYPE_INTEGER -> JsonPrimitive(c.getLong(i))
                    Cursor.FIELD_TYPE_FLOAT -> JsonPrimitive(c.getDouble(i))
                    Cursor.FIELD_TYPE_BLOB -> buildJsonObject { put("\$b64", JsonPrimitive(Base64.getEncoder().encodeToString(c.getBlob(i)))) }
                    else -> JsonPrimitive(c.getString(i))
                }
                put(c.getColumnName(i), v)
            }
        }

        fun value(e: JsonElement): Any? = when (e) {
            is JsonNull -> null
            is JsonObject -> e["\$b64"]?.jsonPrimitive?.contentOrNull?.let { Base64.getDecoder().decode(it) } ?: e.toString()
            is JsonPrimitive -> when {
                e.isString -> e.content
                e.booleanOrNull != null -> if (e.booleanOrNull == true) 1L else 0L
                e.longOrNull != null -> e.longOrNull
                else -> e.doubleOrNull
            }
            else -> e.toString()
        }
    }
}
