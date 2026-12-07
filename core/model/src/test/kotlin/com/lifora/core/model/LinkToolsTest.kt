package com.lifora.core.model

import com.lifora.core.model.records.LinkTools
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LinkToolsTest {
    @Test
    fun spotsALinkOnlyCopy() {
        assertEquals("https://youtu.be/abc123" to "", LinkTools.onlyLink("https://youtu.be/abc123"))
        assertEquals("https://www.facebook.com/share/v/xyz/", LinkTools.onlyLink("Watch this https://www.facebook.com/share/v/xyz/")!!.first)
        assertNull(LinkTools.onlyLink("বাজার ৫০০ টাকা"))
        assertNull(LinkTools.onlyLink("two https://a.com and https://b.com"))
        assertTrue(LinkTools.isVideo("https://youtu.be/abc123"))
        assertTrue(LinkTools.isVideo("https://www.facebook.com/watch/?v=1"))
        assertFalse(LinkTools.isVideo("https://prothomalo.com/news/1"))
        assertEquals("YouTube", LinkTools.siteName("https://m.youtube.com/watch?v=1"))
    }

    @Test
    fun readsPageTags() {
        val html = """<html><head><title>Old</title><meta property="og:title" content="Rice price &amp; you"><meta name="description" content="A short &quot;guide&quot;"><meta property="og:site_name" content="Prothom Alo"></head></html>"""
        val m = LinkTools.parse(html)
        assertEquals("Rice price & you", m.title)
        assertEquals("A short \"guide\"", m.description)
        assertEquals("Prothom Alo", m.site)
        assertEquals("Hello", LinkTools.parse("<title>\n Hello </title>").title)
        assertTrue(LinkTools.meaningless("Log in or sign up to view"))
    }

    @Test
    fun embedsAndText() {
        assertEquals("https://www.youtube.com/embed/abc123", LinkTools.embedUrl("https://youtu.be/abc123?si=x"))
        assertEquals("https://www.youtube.com/embed/abc123", LinkTools.embedUrl("https://m.youtube.com/watch?v=abc123&t=4"))
        assertEquals("https://www.youtube.com/embed/xyz", LinkTools.embedUrl("https://www.youtube.com/shorts/xyz"))
        assertEquals("https://player.vimeo.com/video/42", LinkTools.embedUrl("https://vimeo.com/42"))
        assertTrue(LinkTools.embedUrl("https://www.facebook.com/user/videos/123")!!.startsWith("https://www.facebook.com/plugins/video.php"))
        assertEquals(null, LinkTools.embedUrl("https://example.com/page"))
        assertEquals("https://www.tiktok.com/embed/v2/7312345", LinkTools.embedUrl("https://www.tiktok.com/@me/video/7312345?lang=en"))
        assertEquals("https://www.instagram.com/reel/AbC_1/embed", LinkTools.embedUrl("https://www.instagram.com/reels/AbC_1/"))
        assertEquals("https://drive.google.com/file/d/F1x/preview", LinkTools.embedUrl("https://drive.google.com/file/d/F1x/view?usp=sharing"))
        assertEquals("https://www.youtube.com/embed/videoseries?list=PL1", LinkTools.embedUrl("https://www.youtube.com/playlist?list=PL1"))
        val p = LinkTools.playerUrl("https://m.youtube.com/watch?v=abc123&t=1m30s", "https://com.lifora.app")!!
        assertTrue(p.startsWith("https://www.youtube.com/embed/abc123?playsinline=1"))
        assertTrue(p.contains("origin=https%3A%2F%2Fcom.lifora.app") && p.endsWith("&start=90"))
        assertEquals(3723L, LinkTools.startSeconds("1h2m3s"))
        assertEquals("Hi there & you", LinkTools.pageText("<head><title>x</title></head><body><script>var a=1</script><p>Hi  there</p> &amp; you</body>"))
    }

    @Test
    fun duration() {
        assertEquals(754L, LinkTools.durationSeconds("""..."lengthSeconds":"754",..."""))
        assertEquals(3725L, LinkTools.durationSeconds("""<meta itemprop="duration" content="PT1H2M5S">"""))
        assertEquals(0L, LinkTools.durationSeconds("<html></html>"))
        assertEquals("12:34", LinkTools.clock(754))
        assertEquals("1:02:05", LinkTools.clock(3725))
    }
}
