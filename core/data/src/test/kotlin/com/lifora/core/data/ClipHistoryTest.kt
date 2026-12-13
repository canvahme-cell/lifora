package com.lifora.core.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lifora.core.data.capture.ClipHistoryRepository
import com.lifora.core.database.LiforaDatabase
import com.lifora.core.model.clip.ClipKind
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class ClipHistoryTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val db = Room.inMemoryDatabaseBuilder(context, LiforaDatabase::class.java).allowMainThreadQueries().build()
    private val repo = ClipHistoryRepository(context, db.clipDao(), CoroutineScope(Dispatchers.Unconfined))

    @After fun close() = db.close()

    @Test fun sameTextIsOneClipThatMovesUp() = runBlocking {
        val a = repo.add("Buy rice", "focus")!!
        repo.add("https://example.com", "in_app")
        val again = repo.add("  Buy rice ", "tile")!!
        assertEquals(a.id, again.id)
        assertEquals(2, again.useCount)
        val list = repo.clips.first()
        assertEquals(2, list.size)
        assertEquals(ClipKind.LINK, list.first { it.text.startsWith("https") }.kind)
    }

    @Test fun sensitiveAndPasswordsAreNotKept() = runBlocking {
        assertNull(repo.add("my secret", "focus", sensitive = true))
        assertNull(repo.add("Tr0ub4dor&3x", "focus"))
        assertTrue(repo.clips.first().isEmpty())
    }

    @Test fun otpGetsAnExpiry() = runBlocking {
        val c = repo.add("Your code is 482913", "focus")!!
        assertEquals(ClipKind.OTP, c.kind)
        assertTrue((c.expiresAt ?: 0) > System.currentTimeMillis())
    }

    @Test fun deleteAndUndo() = runBlocking {
        val c = repo.add("Call the plumber", "focus")!!
        val gone = repo.delete(listOf(c.id))
        assertTrue(repo.clips.first().isEmpty())
        repo.restore(gone)
        assertEquals(listOf(c.id), repo.clips.first().map { it.id })
    }

    @Test fun pinnedStayWhenTheRestIsCleared() = runBlocking {
        val p = repo.add("House 12, Road 5, Dhanmondi", "focus")!!
        repo.add("something else", "focus")
        repo.pin(p.id, true)
        repo.deleteUnpinned()
        assertEquals(listOf(p.id), repo.clips.first().map { it.id })
        assertTrue(repo.clips.first().single().pinned)
    }
}
