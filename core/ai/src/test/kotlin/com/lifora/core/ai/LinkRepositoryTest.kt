package com.lifora.core.ai

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lifora.core.data.records.RecordRepository
import com.lifora.core.data.records.SearchIndexer
import com.lifora.core.database.LiforaDatabase
import com.lifora.core.model.records.LinkData
import com.lifora.core.model.records.Record
import com.lifora.core.model.records.RecordKind
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.IOException
import java.time.Clock

/** A saved link through its whole life: saved offline, read later, read again, changed meanwhile. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class LinkRepositoryTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val db = Room.inMemoryDatabaseBuilder(context, LiforaDatabase::class.java).allowMainThreadQueries().build()
    private val records = RecordRepository(db, db.recordDao(), SearchIndexer(db.searchDao()), Clock.systemUTC())

    /** The sites' answer to an address; null = no internet. */
    private var site: (String) -> String? = { null }
    private var calls = 0
    private val pages = LinkPages(
        OkHttpClient.Builder().addInterceptor(Interceptor { chain ->
            calls++
            val body = site(chain.request().url.toString()) ?: throw IOException("offline")
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(if (body.isEmpty()) 404 else 200).message("x").body(body.toResponseBody()).build()
        }).build(),
    )
    private val repo = LinkRepository(context, records, { error("no AI here") }, pages, CoroutineScope(Dispatchers.Unconfined))

    private val video = "https://youtu.be/dQw4w9WgXcQ"
    private val youTube = { url: String ->
        if ("/oembed" in url) """{"title":"একটি গান","author_name":"BTV","thumbnail_url":"https://i.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg"}""" else """<meta name="description" content="About the song">{"lengthSeconds":"60"}"""
    }

    @After fun close() = db.close()

    private suspend fun data(id: String) = records.get(id)!!.typed<LinkData>()
    private suspend fun saved(title: String, d: LinkData) = records.save(Record("", RecordKind.LINK, title = title).withData(LinkData.serializer(), d))

    @Test fun savedOfflineAndFilledLater() = runBlocking {
        val id = repo.save(video)
        assertEquals("YouTube", records.get(id)!!.title)
        site = youTube
        records.save(records.get(id)!!.withData(LinkData.serializer(), data(id).copy(triedAt = 0)))
        assertFalse(repo.fillMissing())
        val r = records.get(id)!!
        assertEquals("একটি গান", r.title)
        assertEquals("About the song", r.body)
        assertEquals(60L, data(id).seconds)
        calls = 0
        repo.fillMissing()
        assertEquals("a finished link is not read again", 0, calls)
    }

    @Test fun readingAgainWithoutInternetLosesNothing() = runBlocking {
        val id = saved("A reel", LinkData("https://www.facebook.com/reel/1", image = "https://scontent.xx.fbcdn.net/a.jpg", source = "page"))
        records.save(records.get(id)!!.copy(body = "About it"))
        repo.fill(id)
        assertEquals("A reel", records.get(id)!!.title)
        assertEquals("About it", records.get(id)!!.body)
        assertEquals("https://scontent.xx.fbcdn.net/a.jpg", data(id).image)
    }

    @Test fun pinnedWhileThePageWasRead() = runBlocking {
        val id = saved("YouTube", LinkData(video))
        site = { url -> if ("/watch" in url) runBlocking { repo.setPinned(id, true) }; youTube(url) }
        assertTrue(repo.fill(id))
        assertTrue(data(id).pinned)
        assertEquals("একটি গান", records.get(id)!!.title)
    }

    @Test fun yourOwnTitleStays() = runBlocking {
        val id = saved("My name for it", LinkData(video, edited = true, source = "you"))
        site = youTube
        repo.fill(id)
        assertEquals("My name for it", records.get(id)!!.title)
        assertEquals("you", data(id).source)
    }

    @Test fun aGeneralShareLinkTurnsOutToBeAVideo() = runBlocking {
        val id = saved("Facebook", LinkData("https://www.facebook.com/share/1AbCdEf/"))
        site = { """<meta property="og:title" content="&#x997;&#x9be;&#x9a8;"><meta property="og:image" content="https://scontent.xx.fbcdn.net/a.jpg?a=1&amp;b=2"><link rel="canonical" href="https://www.facebook.com/reel/77/"/>""" }
        assertTrue(repo.fill(id))
        assertEquals("গান", records.get(id)!!.title)
        val d = data(id)
        assertTrue(d.video)
        assertEquals("https://www.facebook.com/reel/77/", d.target)
        assertEquals("https://scontent.xx.fbcdn.net/a.jpg?a=1&b=2", d.image)
    }

    @Test fun previewsAreOnlyForYouTubeAndFacebookAndReadOnce() = runBlocking {
        site = youTube
        assertNull(repo.preview("https://bank.example.com/reset?token=abc"))
        assertEquals(0, calls)
        assertEquals("একটি গান", repo.preview(video)!!.title)
        assertEquals("একটি গান", repo.preview("https://www.youtube.com/watch?v=dQw4w9WgXcQ&si=1")!!.title)
        assertEquals(1, calls)
    }

    @Test fun aCopiedLinkAlreadyInLinksNeedsNoInternet() = runBlocking {
        saved("Saved reel", LinkData("https://www.facebook.com/reel/1", key = "facebook.com/reel/1", image = "https://a.fbcdn.net/a.jpg"))
        assertEquals("Saved reel", repo.preview("https://www.facebook.com/reel/1/?fbclid=x")!!.title)
        assertEquals(0, calls)
    }

    @Test fun aFacebookVideoPlaysFromItsOwnFile() = runBlocking {
        site = { """<meta property="og:title" content="x"><meta property="og:image" content="https://a.fbcdn.net/a.jpg">{"browser_native_hd_url":"https:\/\/video.xx.fbcdn.net\/hd.mp4"}""" }
        assertEquals("https://video.xx.fbcdn.net/hd.mp4", repo.facebookStream("https://www.facebook.com/reel/1").file)
        site = { null }
        assertEquals(LinkStream("https://www.facebook.com/reel/1"), repo.facebookStream("https://www.facebook.com/reel/1"))
    }
}
