package com.lifora.core.database

import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Change tracking for cloud sync, done with SQLite triggers so every write is caught, whichever code made it
 * (DAOs, cascades, Trash purges, raw SQL). Each change leaves one entry in sync_outbox; pulled rows are written
 * while sync_flag.v = 1 so they are not sent back.
 */
object SyncSchema {
    /** Local-only tables: derived data, logs and AI chats stay on the phone. */
    val LOCAL_ONLY = setOf("secret_log", "record_version", "search_entry", "chat_thread", "chat_message", "ai_memory", "ai_skill", "ai_skill_version", "space", "ai_usage", "clip_item")

    private fun now() = "CAST((julianday('now') - 2440587.5) * 86400000 AS INTEGER)"

    fun install(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS sync_outbox (tbl TEXT NOT NULL, pk TEXT NOT NULL, at INTEGER NOT NULL, PRIMARY KEY (tbl, pk))")
        db.execSQL("CREATE TABLE IF NOT EXISTS sync_flag (v INTEGER NOT NULL)")
        db.query("SELECT COUNT(*) FROM sync_flag").use { c -> if (c.moveToFirst() && c.getInt(0) == 0) db.execSQL("INSERT INTO sync_flag (v) VALUES (0)") }
        db.execSQL("UPDATE sync_flag SET v = 0")
        syncedTables(db).forEach { t ->
            val pk = pkColumns(db, t)
            if (pk.isEmpty()) return@forEach
            fun expr(prefix: String) = pk.joinToString(" || '|' || ") { "CAST($prefix.\"$it\" AS TEXT)" }
            val guard = "WHEN (SELECT v FROM sync_flag LIMIT 1) = 0"
            db.execSQL("CREATE TRIGGER IF NOT EXISTS sync_ins_$t AFTER INSERT ON \"$t\" $guard BEGIN INSERT OR REPLACE INTO sync_outbox (tbl, pk, at) VALUES ('$t', ${expr("NEW")}, ${now()}); END")
            db.execSQL("CREATE TRIGGER IF NOT EXISTS sync_upd_$t AFTER UPDATE ON \"$t\" $guard BEGIN INSERT OR REPLACE INTO sync_outbox (tbl, pk, at) VALUES ('$t', ${expr("NEW")}, ${now()}); END")
            db.execSQL("CREATE TRIGGER IF NOT EXISTS sync_del_$t AFTER DELETE ON \"$t\" $guard BEGIN INSERT OR REPLACE INTO sync_outbox (tbl, pk, at) VALUES ('$t', ${expr("OLD")}, ${now()}); END")
        }
    }

    fun syncedTables(db: SupportSQLiteDatabase): List<String> {
        val out = ArrayList<String>()
        db.query("SELECT name FROM sqlite_master WHERE type = 'table'").use { c ->
            while (c.moveToNext()) {
                val n = c.getString(0)
                if (n.startsWith("sqlite_") || n.startsWith("room_") || n.startsWith("android_") || n.startsWith("sync_") || n in LOCAL_ONLY) continue
                out += n
            }
        }
        return out.sorted()
    }

    fun pkColumns(db: SupportSQLiteDatabase, table: String): List<String> = columns(db, table).filter { it.second > 0 }.sortedBy { it.second }.map { it.first }

    /** (name, pk position) for every column of [table]. */
    fun columns(db: SupportSQLiteDatabase, table: String): List<Pair<String, Int>> {
        val out = ArrayList<Pair<String, Int>>()
        db.query("PRAGMA table_info(\"$table\")").use { c ->
            val name = c.getColumnIndex("name")
            val pk = c.getColumnIndex("pk")
            while (c.moveToNext()) out += c.getString(name) to c.getInt(pk)
        }
        return out
    }
}
