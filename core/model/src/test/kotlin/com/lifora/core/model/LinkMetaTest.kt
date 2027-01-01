package com.lifora.core.model

import com.lifora.core.model.records.LinkTools
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** What a page says about itself, as Facebook, YouTube and ordinary sites really write it. */
class LinkMetaTest {
    @Test fun anApostropheDoesNotCutTheTitle() {
        assertEquals("Don't miss it", LinkTools.parse("""<meta property="og:title" content="Don't miss it">""").title)
    }

    @Test fun banglaTitlesFromFacebookAreReadable() {
        assertEquals("বাংলা", LinkTools.parse("""<meta property="og:title" content="&#x9ac;&#x9be;&#x982;&#x9b2;&#x9be;" />""").title)
    }

    @Test fun thePictureAddressIsUsable() {
        val m = LinkTools.parse("""<meta property="og:image" content="https://scontent.xx.fbcdn.net/v/a.jpg?stp=x&amp;oh=00_A&amp;oe=6A000000" />""")
        assertEquals("https://scontent.xx.fbcdn.net/v/a.jpg?stp=x&oh=00_A&oe=6A000000", m.image)
    }

    @Test fun aLoginPageIsNotATitle() {
        listOf("Facebook – log in or sign up", "Log in or sign up to view", "Log into Facebook", "Facebook").forEach { assertTrue(it, LinkTools.meaningless(it)) }
    }
}

/** Facebook's pages (the first two are BackTune's own cases). */
class FacebookPageTest {
    @Test fun videoFilesTitleAndPage() {
        val html = """<html><head><meta property="og:title" content="Amazing Tech Talk &amp; Demo" />
            <meta property="og:image" content="https:\/\/scontent.xx.fbcdn.net\/thumb.jpg" /></head><body><script>
            {"browser_native_hd_url":"https:\/\/video.xx.fbcdn.net\/hd.mp4?a=1\u0026b=2","browser_native_sd_url":"https:\/\/video.xx.fbcdn.net\/sd.mp4?a=1\u0026b=2",
            "playable_duration_in_ms":95000,"owner":{"name":"Tech Page"}}</script></body></html>"""
        val m = LinkTools.parseFacebook(html, "https://www.facebook.com/watch/?v=123&rdid=abc")
        assertEquals("Amazing Tech Talk & Demo", m.title)
        assertEquals("Tech Page", m.description)
        assertEquals("https://scontent.xx.fbcdn.net/thumb.jpg", m.image)
        assertEquals("https://video.xx.fbcdn.net/hd.mp4?a=1&b=2", m.stream)
        assertEquals("https://video.xx.fbcdn.net/sd.mp4?a=1&b=2", m.streamSmall)
        assertEquals(95L, m.seconds)
        assertEquals("https://www.facebook.com/watch/?v=123", m.canonical)
    }

    @Test fun onlyFacebooksOwnServersArePlayed() {
        listOf("https://evil.example.com/payload.mp4", "http://video.xx.fbcdn.net/a.mp4", "https://fbcdn.net.evil.com/a.mp4").forEach {
            assertEquals(it, "", LinkTools.parseFacebook("""{"browser_native_sd_url":"$it"}""").streamSmall)
        }
    }

    @Test fun countsAndPageNameAreNotPartOfTheTitle() {
        val html = """<meta property="og:title" content="1.2M views &#xb7; 13K reactions | &#x986;&#x9ae;&#x9be;&#x9b0; &#x997;&#x9be;&#x9a8; | Amar Page" />{"owner":{"__typename":"User","name":"Amar Page"}}"""
        assertEquals("আমার গান", LinkTools.parseFacebook(html).title)
    }

    @Test fun aLoginPageGivesNoTitleButTellsWhatIsBehindIt() {
        val m = LinkTools.parseFacebook(
            "<title>Log into Facebook | Facebook</title>",
            "https://www.facebook.com/login/?next=https%3A%2F%2Fwww.facebook.com%2Freel%2F987%2F%3Frdid%3Dx",
        )
        assertEquals("", m.title)
        assertEquals("https://www.facebook.com/reel/987/", m.canonical)
    }

    private fun reel(id: Int, ms: Int, who: String) = """"playable_duration_in_ms":$ms},"u":"https:\/\/video.xx.fbcdn.net\/dash_mpd_debug.mpd?v=$id\u0026x=1","browser_native_sd_url":"https:\/\/video.xx.fbcdn.net\/$id-sd.mp4","browser_native_hd_url":"https:\/\/video.xx.fbcdn.net\/$id-hd.mp4",
        "preferred_thumbnail":{"image":{"uri":"https:\/\/scontent.xx.fbcdn.net\/$id.jpg"}},"video_owner":{"__typename":"User","name":"$who"}"""

    @Test fun aReelsPageAlsoHoldsTheNextReels() {
        val html = """<meta property="og:title" content="9.9K views &#xb7; 339 reactions | Second one | Camp"><meta property="og:url" content="https://www.facebook.com/camp/videos/second-one/22/">""" +
            reel(11, 5_000, "Other") + reel(22, 9_579, "Camp") + reel(33, 15_000, "Other")
        val m = LinkTools.parseFacebook(html, "https://www.facebook.com/reel/22/?rdid=x")
        assertEquals("Second one", m.title)
        assertEquals("Camp", m.description)
        assertEquals("https://video.xx.fbcdn.net/22-hd.mp4", m.stream)
        assertEquals("https://video.xx.fbcdn.net/22-sd.mp4", m.streamSmall)
        assertEquals("https://scontent.xx.fbcdn.net/22.jpg", m.image)
        assertEquals(9L, m.seconds)
        // Its own files are missing: better none than another reel's.
        val gone = LinkTools.parseFacebook(html.replace("v=22", "v=44"), "https://www.facebook.com/reel/22/")
        assertEquals("", gone.stream + gone.streamSmall + gone.image)
        assertEquals(0L, gone.seconds)
        assertEquals("Second one", gone.title)
    }

    @Test fun aVideoThatIsGoneTakesNothingFromTheSuggestions() {
        val html = """<title>Video</title>{"owner":{"__typename":"User","name":"Someone Else"},"playable_duration_in_ms":11120,"browser_native_sd_url":"https:\/\/video.xx.fbcdn.net\/other.mp4"}"""
        val m = LinkTools.parseFacebook(html, "https://www.facebook.com/page/videos/3676516585958356/")
        assertEquals("", m.title + m.description + m.image + m.stream + m.streamSmall)
        assertEquals(0L, m.seconds)
        assertEquals("https://www.facebook.com/page/videos/3676516585958356/", m.canonical)
    }

    @Test fun aWrittenPostIsNamedByItsWordsAndIsNoVideo() {
        val words = "Every year, I take on a personal challenge to learn new things and grow outside my work at Facebook. My challenges in recent years have been to read two books every month"
        val html = """<title>Some One - Every year, I take on a personal...</title><meta property="og:type" content="video.other"><meta property="og:title" content="Some One">
            <meta property="og:description" content="$words"><meta property="og:url" content="https://www.facebook.com/one/posts/every-year/101/">""" + reel(33, 15_000, "Other")
        val m = LinkTools.parseFacebook(html, "https://www.facebook.com/one/posts/101")
        assertEquals("Every year, I take on a personal challenge to learn new things and grow outside my work at Facebook. My challenges in…", m.title)
        assertEquals("Some One · $words", m.description)
        assertEquals("", m.image + m.stream + m.streamSmall)
        assertEquals(0L, m.seconds)
        assertEquals(false, m.video)
    }

    @Test fun theEmbedPlayerNamesItsVideo() {
        val html = """<title>Facebook</title><a href="https://www.facebook.com/watch/?ref=embed_video&amp;v=77" target="_blank" id="u">Survivor becomes citizen &amp; votes</a>
            <a title="CNN" target="_blank" href="https://www.facebook.com/cnn?ref=embed_video" id="w">CNN</a><script>{"hd_src":"https:\/\/video.xx.fbcdn.net\/hd.mp4"}</script>"""
        val m = LinkTools.parseFacebook(html)
        assertEquals("Survivor becomes citizen & votes", m.title)
        assertEquals("CNN", m.description)
        assertEquals("https://video.xx.fbcdn.net/hd.mp4", m.stream)
    }

    @Test fun shareLinksHaveNoAddressOfTheirOwn() {
        assertEquals(null, LinkTools.facebookPage("https://www.facebook.com/share/r/1AbC/?mibextid=wwXIfr"))
        assertEquals(null, LinkTools.facebookPage("https://fb.watch/abc/"))
        assertEquals("https://www.facebook.com/permalink.php?story_fbid=1&id=2", LinkTools.facebookPage("https://m.facebook.com/permalink.php?story_fbid=1&amp;id=2&amp;__tn__=x"))
        assertEquals("https://www.facebook.com/share/r/1AbC/", LinkTools.facebookDesktop("https://m.facebook.com/share/r/1AbC/"))
    }
}

/** When a saved link is read again by itself. */
class LinkRetryTest {
    private val now = 1_800_000_000_000L
    private val yt = com.lifora.core.model.records.LinkData("https://youtu.be/dQw4w9WgXcQ")

    @Test fun onlyLinksWithoutTheirOwnTitle() {
        assertTrue(LinkTools.needsDetails("YouTube", yt, now))
        assertTrue(LinkTools.needsDetails("&#x9ac;&#x9be;", yt, now))
        assertEquals(false, LinkTools.needsDetails("A real title", yt, now))
        assertEquals(false, LinkTools.needsDetails("YouTube", yt.copy(edited = true), now))
        // A Facebook link without its picture is not finished either.
        assertTrue(LinkTools.needsDetails("A reel", com.lifora.core.model.records.LinkData("https://www.facebook.com/reel/1"), now))
    }

    @Test fun waitsLongerEachTimeAndThenStops() {
        fun due(tries: Int, after: Long) = LinkTools.needsDetails("YouTube", yt.copy(tries = tries, triedAt = now - after), now)
        assertEquals(false, due(1, 30_000)); assertTrue(due(1, 61_000))
        assertEquals(false, due(3, 600_000)); assertTrue(due(3, 961_000))
        assertTrue(due(7, 86_400_000)); assertEquals(false, due(8, 30L * 86_400_000))
    }

    @Test fun signedPicturesRunOut() {
        assertTrue(LinkTools.expired("https://scontent.xx.fbcdn.net/a.jpg?oh=1&amp;oe=5F000000", now))
        assertEquals(false, LinkTools.expired("https://scontent.xx.fbcdn.net/a.jpg?oe=7F000000", now))
        assertEquals(false, LinkTools.expired("https://i.ytimg.com/vi/a/hqdefault.jpg", now))
    }
}
