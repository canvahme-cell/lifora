package com.lifora.core.sync

import android.content.Context
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lifora.core.database.LiforaDatabase
import com.lifora.core.database.SyncSchema
import com.lifora.core.database.entity.FxRateEntity
import com.lifora.core.database.entity.HabitCheckEntity
import com.lifora.core.database.entity.PersonEntity
import com.lifora.core.database.entity.SecretItemEntity
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The server's rules (newer edit wins, a revision per change), in memory. Mirrors supabase/migrations. */
class FakeServer : SyncRemote {
    private var seq = 0L
    val rows = LinkedHashMap<Pair<String, String>, RemoteRow>()

    override fun pull(sinceRev: Long, limit: Int): List<RemoteRow> =
        rows.values.filter { it.rev > sinceRev }.sortedBy { it.rev }.take(limit)

    override fun push(rows: List<RemoteRow>): Int {
        var n = 0
        rows.forEach { r ->
            val key = r.tbl to r.pk
            val old = this.rows[key]
            if (old == null || r.updatedAt >= old.updatedAt) {
                this.rows[key] = r.copy(rev = ++seq)
                n++
            }
        }
        return n
    }
}

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class SyncEngineTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private fun newDb(): LiforaDatabase = Room.inMemoryDatabaseBuilder(context, LiforaDatabase::class.java)
        .allowMainThreadQueries()
        .addCallback(object : RoomDatabase.Callback() {
            override fun onOpen(db: SupportSQLiteDatabase) = SyncSchema.install(db)
        })
        .build()

    private val a = newDb()
    private val b = newDb()
    private val server = FakeServer()
    private val ea = SyncEngine(a.openHelper.writableDatabase)
    private val eb = SyncEngine(b.openHelper.writableDatabase)
    private var revA = 0L
    private var revB = 0L

    @After
    fun close() {
        a.close()
        b.close()
    }

    private fun syncA() { revA = ea.sync(server, revA).lastRev }
    private fun syncB() { revB = eb.sync(server, revB).lastRev }

    private fun person(id: String, name: String, at: Long) = PersonEntity(id, "s", name, createdAt = at, updatedAt = at)

    @Test
    fun rowsTravelBetweenPhones() = runBlocking {
        a.financeDao().upsertPerson(person("p1", "Rahim", 100))
        a.financeDao().upsertFx(FxRateEntity("s", "USD", 122_000_000, 100))
        a.habitDao().check(HabitCheckEntity("h1", 20_000, 100))
        syncA()
        assertEquals(0, ea.pendingCount())
        syncB()
        assertEquals("Rahim", b.financeDao().getPerson("p1")?.name)
        assertEquals(1, b.habitDao().isChecked("h1", 20_000))
        // What B received is not sent back.
        assertEquals(0, eb.pendingCount())
        assertTrue(server.rows.containsKey("fx_rate" to "s|USD"))
    }

    @Test
    fun newerEditWinsAndDeletesTravel() = runBlocking {
        a.financeDao().upsertPerson(person("p1", "Rahim", 100))
        syncA(); syncB()
        // Both phones edit; B's edit is newer.
        a.financeDao().upsertPerson(person("p1", "Rahim (A)", 200))
        b.financeDao().upsertPerson(person("p1", "Rahim (B)", 300))
        syncA(); syncB(); syncA()
        assertEquals("Rahim (B)", a.financeDao().getPerson("p1")?.name)
        assertEquals("Rahim (B)", b.financeDao().getPerson("p1")?.name)

        // Deleted for good on A (e.g. emptied Trash): gone on B too.
        a.financeDao().setPersonDeleted("p1", 400, 400)
        a.financeDao().deletePersonForever("p1")
        syncA(); syncB()
        assertNull(b.financeDao().getPerson("p1"))
    }

    @Test
    fun encryptedSecretsTravelAsTheSameBytes() = runBlocking {
        val bytes = ByteArray(64) { (it * 7).toByte() }
        a.secretDao().upsert(SecretItemEntity("s1", "s", bytes, 100, 100))
        syncA(); syncB()
        assertArrayEquals(bytes, b.secretDao().all().single().ciphertext)
        assertFalse(server.rows.values.joinToString().contains("password"))
    }

    @Test
    fun firstSyncUploadsEverythingAndVaultHeaderTravels() = runBlocking {
        // Data made before signing in is not in the outbox yet ...
        a.openHelper.writableDatabase.execSQL("UPDATE sync_flag SET v = 1")
        a.financeDao().upsertPerson(person("old", "Before sign-in", 50))
        a.openHelper.writableDatabase.execSQL("UPDATE sync_flag SET v = 0")
        assertEquals(0, ea.pendingCount())
        // ... until the first sign-in queues it all.
        ea.enqueueAll()
        var header: Pair<String, Long>? = "{\"vaultId\":\"v1\"}" to 10L
        var adopted: String? = null
        val vaultA = object : VaultHeaderSync {
            override fun header() = header
            override fun adopt(text: String, updatedAt: Long) = true
        }
        val vaultB = object : VaultHeaderSync {
            override fun header(): Pair<String, Long>? = null
            override fun adopt(text: String, updatedAt: Long): Boolean { adopted = text; return true }
        }
        revA = ea.sync(server, revA, vaultA).lastRev
        revB = eb.sync(server, revB, vaultB).lastRev
        assertEquals("Before sign-in", b.financeDao().getPerson("old")?.name)
        assertEquals("{\"vaultId\":\"v1\"}", adopted)
        header = null
    }

    @Test
    fun jsonValuesRoundTrip() {
        val o: JsonObject = buildJsonObject { put("x", buildJsonObject { put("\$b64", JsonPrimitive("AQI=")) }) }
        assertArrayEquals(byteArrayOf(1, 2), SyncEngine.value(o["x"]!!) as ByteArray)
        assertEquals(5L, SyncEngine.value(JsonPrimitive(5)))
        assertEquals(1L, SyncEngine.value(JsonPrimitive(true)))
    }
}
