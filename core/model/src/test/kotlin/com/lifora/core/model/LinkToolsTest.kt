package com.lifora.core.model

import com.lifora.core.model.records.LinkKind
import com.lifora.core.model.records.LinkRule
import com.lifora.core.model.records.LinkTools
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LinkToolsTest {
    @Test fun sameYouTubeVideoIsOneKey() {
        val k = "youtube.com/watch?v=dQw4w9WgXcQ"
        assertEquals(k, LinkTools.normalize("https://youtu.be/dQw4w9WgXcQ?si=abc123"))
        assertEquals(k, LinkTools.normalize("https://www.youtube.com/watch?v=dQw4w9WgXcQ&feature=share"))
        assertEquals(k, LinkTools.normalize("https://m.youtube.com/shorts/dQw4w9WgXcQ"))
    }

    @Test fun trackingAndCaseAreDropped() {
        assertEquals("example.com/a/b?id=7", LinkTools.normalize("https://WWW.Example.com/a/b/?utm_source=fb&id=7&fbclid=xyz#top"))
        assertEquals(LinkTools.normalize("https://shop.com/x?b=2&a=1"), LinkTools.normalize("https://shop.com/x?a=1&b=2"))
    }

    @Test fun kinds() {
        assertEquals(LinkKind.YOUTUBE, LinkTools.kind("https://youtu.be/x"))
        assertEquals(LinkKind.FACEBOOK, LinkTools.kind("https://www.facebook.com/groups/123/posts/456"))
        assertEquals(LinkKind.VIDEO, LinkTools.kind("https://vimeo.com/12345"))
        assertEquals(LinkKind.PDF, LinkTools.kind("https://site.org/files/report.pdf"))
        assertEquals(LinkKind.SHOPPING, LinkTools.kind("https://www.daraz.com.bd/products/abc"))
        assertEquals(LinkKind.CODE, LinkTools.kind("https://github.com/org/repo"))
        assertEquals(LinkKind.DOCUMENT, LinkTools.kind("https://docs.google.com/document/d/abc/edit"))
        assertEquals(LinkKind.NEWS, LinkTools.kind("https://www.prothomalo.com/bangladesh/abc"))
        assertEquals(LinkKind.ARTICLE, LinkTools.kind("https://someblog.net/2026/my-post"))
        assertEquals(LinkKind.OTHER, LinkTools.kind("https://example.com"))
    }

    @Test fun rulesPutASiteInItsFolder() {
        val rules = listOf(LinkRule("github.com", "code"), LinkRule("daraz.com.bd", "shop"))
        assertEquals("code", LinkTools.folderFor("https://gist.github.com/x", rules))
        assertEquals("shop", LinkTools.folderFor("https://www.daraz.com.bd/p", rules))
        assertNull(LinkTools.folderFor("https://example.com", rules))
    }

    @Test fun pastedLinksAndBookmarks() {
        assertEquals(2, LinkTools.allLinks("one https://a.com/x and https://youtu.be/v1 then https://www.youtube.com/watch?v=v1").size)
        val html = """<DL><DT><A HREF="https://a.com/x" ADD_DATE="1">A page</A><DT><A HREF="https://b.org">B</A></DL>"""
        assertEquals(listOf("https://a.com/x" to "A page", "https://b.org" to "B"), LinkTools.bookmarks(html))
    }
}

class LinkMediaAndFoldersTest {
    @org.junit.Test fun directMedia() {
        org.junit.Assert.assertTrue(LinkTools.isDirectMedia("https://cdn.site.com/v/talk.mp4?sig=1"))
        org.junit.Assert.assertTrue(LinkTools.isDirectMedia("https://x.org/live/index.m3u8"))
        org.junit.Assert.assertTrue(LinkTools.isAudio("https://x.org/a/quran.mp3"))
        org.junit.Assert.assertTrue(LinkTools.isDirectMedia("https://drive.google.com/uc?export=download&id=abc"))
        org.junit.Assert.assertFalse(LinkTools.isDirectMedia("https://youtu.be/abc"))
    }

    @org.junit.Test fun subfoldersAreIncluded() {
        val parents = mapOf("a" to null, "b" to "a", "c" to "b", "d" to null)
        org.junit.Assert.assertEquals(setOf("a", "b", "c"), com.lifora.core.model.records.LinkFolders.withChildren("a", parents))
        org.junit.Assert.assertEquals(setOf("d"), com.lifora.core.model.records.LinkFolders.withChildren("d", parents))
    }
}

class LinkReaderTest {
    @org.junit.Test fun keepsParagraphsAndDropsNavigation() {
        val html = "<html><head><title>x</title></head><body><nav>Menu Home</nav><article><h1>Title</h1><p>First   para &amp; more.</p><p>Second</p><script>var a=1</script></article></body></html>"
        org.junit.Assert.assertEquals("Title\n\nFirst para & more.\n\nSecond", LinkTools.readable(html))
    }
}

class LinkExportTest {
    @org.junit.Test fun exportedBookmarksReadBackTheSame() {
        val html = LinkTools.toBookmarks(listOf(Triple("A & B", "https://a.com/x?y=1&z=2", "Cooking"), Triple("C", "https://c.org", "")))
        org.junit.Assert.assertTrue(html.contains("<H3>Cooking</H3>"))
        org.junit.Assert.assertEquals(listOf("https://c.org" to "C", "https://a.com/x?y=1&z=2" to "A & B"), LinkTools.bookmarks(html))
    }
}
