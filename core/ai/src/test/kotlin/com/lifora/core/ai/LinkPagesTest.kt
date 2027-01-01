package com.lifora.core.ai

import com.lifora.core.model.records.LinkTools
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Reading YouTube and Facebook pages, with the sites' answers given here (no network). */
class LinkPagesTest {
    private val asked = ArrayList<Request>()

    /** [sites]: an address's beginning → its answer; anything else is 404. [movedTo]: where a share link ends up. */
    private fun pages(vararg sites: Pair<String, String>, movedTo: String? = null) = LinkPages(
        OkHttpClient.Builder().addInterceptor(Interceptor { chain ->
            val r = chain.request().also { asked += it }
            val body = sites.firstOrNull { r.url.toString().startsWith(it.first) }?.second
            Response.Builder().request(if (movedTo != null && r.url.encodedPath.startsWith("/share")) r.newBuilder().url(movedTo).build() else r)
                .protocol(Protocol.HTTP_1_1).code(if (body == null) 404 else 200).message("x").body(body.orEmpty().toResponseBody()).build()
        }).build(),
    )

    private val oembed = "https://www.youtube.com/oembed" to """{"title":"আমার সোনার বাংলা","author_name":"BTV","thumbnail_url":"https://i.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg"}"""

    @Test fun everyFormOfAYouTubeLinkGetsItsTitle() {
        listOf("https://youtu.be/dQw4w9WgXcQ?si=x", "https://music.youtube.com/watch?v=dQw4w9WgXcQ", "https://www.youtube.com/live/dQw4w9WgXcQ", "https://m.youtube.com/shorts/dQw4w9WgXcQ").forEach {
            val m = pages(oembed).card(it)!!
            assertEquals("আমার সোনার বাংলা", m.title)
            assertEquals("YouTube · BTV", m.description)
            assertEquals("https://www.youtube.com/watch?v=dQw4w9WgXcQ", asked.last().url.queryParameter("url"))
        }
    }

    @Test fun aVideoThatMayNotBeEmbeddedGetsItsTitleFromItsPage() {
        val p = pages("https://www.youtube.com/watch" to """<title>Don't stop - YouTube</title><script>{"lengthSeconds":"245"}</script>""")
        assertNull(p.card("https://youtu.be/dQw4w9WgXcQ"))
        val m = p.read("https://youtu.be/dQw4w9WgXcQ")
        assertEquals("Don't stop", m.title)
        assertEquals(245L, m.seconds)
    }

    @Test fun facebookIsReadAsADesktopBrowser() {
        val m = pages(
            "https://www.facebook.com/share/r/1AbC" to """<meta property="og:title" content="A reel"><meta property="og:image" content="https://scontent.xx.fbcdn.net/a.jpg?x=1&amp;oe=7F"/>{"browser_native_sd_url":"https:\/\/video.xx.fbcdn.net\/sd.mp4"}""",
            movedTo = "https://www.facebook.com/reel/55/?rdid=1",
        ).read("https://m.facebook.com/share/r/1AbC/?mibextid=x")
        assertEquals("A reel", m.title)
        assertEquals("https://scontent.xx.fbcdn.net/a.jpg?x=1&oe=7F", m.image)
        assertEquals("https://video.xx.fbcdn.net/sd.mp4", m.streamSmall)
        assertEquals("https://www.facebook.com/reel/55/", m.canonical)
        assertEquals(1, asked.size)
        assertTrue(asked.single().header("User-Agent")!!.contains("Windows NT"))
    }

    @Test fun behindTheLoginPageTheEmbedPlayerIsAsked() {
        val m = pages(
            "https://www.facebook.com/share/v/9" to "<title>Log into Facebook</title>",
            "https://www.facebook.com/plugins/video.php" to """<meta property="og:title" content="Public video">{"hd_src":"https:\/\/video.xx.fbcdn.net\/hd.mp4"}""",
            movedTo = "https://www.facebook.com/login/?next=https%3A%2F%2Fwww.facebook.com%2Fwatch%2F%3Fv%3D77",
        ).read("https://www.facebook.com/share/v/9/")
        assertEquals("Public video", m.title)
        assertEquals("https://video.xx.fbcdn.net/hd.mp4", m.stream)
        assertEquals("https://www.facebook.com/watch/?v=77", m.canonical)
        assertEquals("https://www.facebook.com/watch/?v=77", asked.last().url.queryParameter("href"))
    }

    @Test fun aVideoWithoutAPictureIsNotAskedForTwice() {
        val m = pages("https://www.facebook.com/reel/5" to """<meta property="og:title" content="65K views &#xb7; 1.3K reactions | How to share | Facebook">{"browser_native_hd_url":"https:\/\/video.xx.fbcdn.net\/hd.mp4"}""")
            .read("https://www.facebook.com/reel/5/")
        assertEquals("How to share", m.title)
        assertEquals("https://video.xx.fbcdn.net/hd.mp4", m.stream)
        assertEquals(1, asked.size)
    }

    @Test fun aPrivatePostSaysNothing() {
        val m = pages("https://www.facebook.com/" to "<title>Log into Facebook</title>").read("https://www.facebook.com/groups/1/posts/2")
        assertTrue(LinkTools.meaningless(m.title))
        assertEquals("", m.image)
    }
}
