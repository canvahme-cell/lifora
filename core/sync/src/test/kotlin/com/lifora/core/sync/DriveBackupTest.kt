package com.lifora.core.sync

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lifora.core.database.LiforaDatabase
import com.lifora.core.security.BackupCrypto
import com.lifora.core.sync.google.DriveApi
import com.lifora.core.sync.google.FullBackup
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class DriveBackupTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun backupThenRestoreBringsEverythingBack() {
        val db = Room.databaseBuilder(context, LiforaDatabase::class.java, LiforaDatabase.NAME).allowMainThreadQueries().build()
        db.openHelper.writableDatabase.execSQL("CREATE TABLE IF NOT EXISTS probe(v TEXT)")
        db.openHelper.writableDatabase.execSQL("INSERT INTO probe VALUES ('before backup')")
        val att = File(context.filesDir, "attachments/r1/photo.jpg").apply { parentFile!!.mkdirs(); writeBytes(byteArrayOf(1, 2, 3)) }
        context.getSharedPreferences("prayer", Context.MODE_PRIVATE).edit().putString("city", "Sylhet").commit()
        context.getSharedPreferences("reminders", Context.MODE_PRIVATE).edit().putString("x", "y").commit()

        val out = File(context.cacheDir, "b.lfbk")
        FullBackup.create(context, db, ByteArray(32) { 7 }, ByteArray(32) { 9 }, BackupCrypto.newKey("backup-pw".toCharArray(), 1000), out)
        assertTrue(out.length() > 0)

        // The phone changes after the backup.
        db.openHelper.writableDatabase.execSQL("DELETE FROM probe")
        db.close()
        att.delete()
        context.getSharedPreferences("prayer", Context.MODE_PRIVATE).edit().putString("city", "Dhaka").commit()

        try {
            FullBackup.stage(context, out, "wrong".toCharArray())
            throw AssertionError("wrong password accepted")
        } catch (e: BackupCrypto.WrongPasswordException) { }
        assertFalse(FullBackup.applyIfReady(context) { _, _ -> })

        FullBackup.stage(context, out, "backup-pw".toCharArray())
        var keys: Pair<ByteArray, ByteArray?>? = null
        assertTrue(FullBackup.applyIfReady(context) { d, f -> keys = d to f })
        assertArrayEquals(ByteArray(32) { 7 }, keys!!.first)
        assertArrayEquals(ByteArray(32) { 9 }, keys!!.second)
        assertArrayEquals(byteArrayOf(1, 2, 3), att.readBytes())
        assertTrue(File(context.applicationInfo.dataDir, "shared_prefs/prayer.xml").readText().contains("Sylhet"))
        assertFalse(File(context.applicationInfo.dataDir, "shared_prefs/reminders.xml").exists())

        val again = Room.databaseBuilder(context, LiforaDatabase::class.java, LiforaDatabase.NAME).allowMainThreadQueries().build()
        again.openHelper.readableDatabase.query("SELECT v FROM probe").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("before backup", c.getString(0))
        }
        again.close()
        // Done once: nothing left to apply.
        assertFalse(FullBackup.applyIfReady(context) { _, _ -> })
    }

    @Test
    fun driveApiTalksToTheAppFolder() {
        val server = MockWebServer()
        server.start()
        val api = DriveApi(OkHttpClient(), server.url("/").toString().trimEnd('/'))
        server.enqueue(MockResponse().setBody("""{"files":[{"id":"a","name":"lifora-1.lfbk","size":"2048","modifiedTime":"2026-12-05T10:00:00Z"}]}"""))
        val files = api.list("tok")
        assertEquals(1, files.size)
        assertEquals(2048L, files[0].size)
        val req = server.takeRequest()
        assertTrue(req.path!!.contains("spaces=appDataFolder"))
        assertEquals("Bearer tok", req.getHeader("Authorization"))

        server.enqueue(MockResponse().setHeader("Location", server.url("/upload/session1").toString()))
        server.enqueue(MockResponse().setBody("""{"id":"new1"}"""))
        val f = File(context.cacheDir, "u.bin").apply { writeBytes(ByteArray(5000) { 1 }) }
        assertEquals("new1", api.upload("tok", f, "lifora-2.lfbk"))
        val start = server.takeRequest()
        assertTrue(start.body.readUtf8().contains("appDataFolder"))
        assertEquals("5000", start.getHeader("X-Upload-Content-Length"))
        assertEquals(5000L, server.takeRequest().bodySize)
        server.shutdown()
    }
}
