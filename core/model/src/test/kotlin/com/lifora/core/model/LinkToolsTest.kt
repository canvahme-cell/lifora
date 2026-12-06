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
}
