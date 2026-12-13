package com.lifora.core.model.records

import kotlinx.serialization.Serializable

/** A saved link: where it points, the site, whether it is a video, and where the details came from. */
@Serializable
data class LinkData(
    val url: String,
    val site: String = "",
    val video: Boolean = false,
    val image: String = "",
    /** "page" (read from the site), "ai" (described by your AI), "" (not yet). */
    val source: String = "",
    val opened: Boolean = false,
    /** You changed the title or description by hand: reading the page again leaves them alone. */
    val edited: Boolean = false,
    /** On the watch-later list; [watched] once seen. */
    val later: Boolean = false,
    val watched: Boolean = false,
    /** Length of the video in seconds (0 = unknown). */
    val seconds: Long = 0,
    /** The "watch tonight" reminder task, if set. */
    val taskId: String = "",
    /** A course or series: how many parts it has and how many are watched (0 = not a series). */
    val parts: Int = 0,
    val partsDone: Int = 0,
    /** The link made comparable ([LinkTools.normalize]): the same link shared twice is kept once. */
    val key: String = "",
    /** Where the video was left (seconds) and when it was last played. */
    val positionSec: Long = 0,
    val lastPlayedAt: Long = 0,
    val pinned: Boolean = false,
    /** 0 = not rated, 1–5 stars. */
    val rating: Int = 0,
    /** When it was last saved (again): a link shared again comes back to the top. */
    val addedAt: Long = 0,
    /** Place in the watch-later queue (smaller first; 0 = by when it was added). */
    val queue: Int = 0,
    /** The page's readable text, kept for reading offline (at most 20 KB). */
    val readerText: String = "",
)

/** A folder of links (a LINK_FOLDER record: its title is the name; [Record.parentId] = the folder above). */
@Serializable
data class LinkFolderData(val icon: String = "📁", val color: Long = 0xFF6366F1, val sort: Int = 0)

/** The folder and the folders inside it (any depth), for "show this folder's links" (pure). */
object LinkFolders {
    fun withChildren(id: String, parentOf: Map<String, String?>): Set<String> {
        val out = linkedSetOf(id)
        var grew = true
        while (grew) {
            grew = false
            parentOf.forEach { (child, parent) -> if (parent in out && out.add(child)) grew = true }
        }
        return out
    }
}

/** What kind of link it is, worked out from the address (a filter only; nothing is stored). */
enum class LinkKind { YOUTUBE, FACEBOOK, VIDEO, ARTICLE, PDF, SHOPPING, CODE, DOCUMENT, NEWS, OTHER }

/** "Links from this site always go to this folder." */
@Serializable
data class LinkRule(val host: String, val folderId: String)

/** What a page says about itself. */
data class LinkMeta(val title: String = "", val description: String = "", val site: String = "", val image: String = "", val seconds: Long = 0)

object LinkTools {
    private val URL = Regex("""https?://[^\s<>"']+""", RegexOption.IGNORE_CASE)
    private val VIDEO_HOSTS = listOf("youtube.com", "youtu.be", "m.youtube.com", "fb.watch", "vimeo.com", "tiktok.com", "dailymotion.com", "dai.ly")

    /**
     * The link when the copied / shared text is just a link (perhaps with a short title, as apps add when sharing).
     * Returns (url, the other words) or null for a normal note that happens to contain a link.
     */
    fun onlyLink(text: String): Pair<String, String>? {
        val t = text.trim()
        val urls = URL.findAll(t).map { it.value.trimEnd('.', ',', ')', ']') }.toList()
        if (urls.size != 1) return null
        val rest = t.replace(URL, " ").replace(Regex("\\s+"), " ").trim()
        return if (rest.length <= 120 && rest.lines().size <= 3) urls.single() to rest else null
    }

    fun host(url: String): String = runCatching { java.net.URI(url).host.orEmpty().removePrefix("www.").removePrefix("m.") }.getOrDefault("")

    fun isVideo(url: String): Boolean {
        val h = host(url)
        return VIDEO_HOSTS.any { h == it || h.endsWith(".$it") } ||
            (h.endsWith("facebook.com") && (url.contains("/videos/") || url.contains("/watch") || url.contains("/reel") || url.contains("/share/v/") || url.contains("/share/r/"))) ||
            (h.endsWith("instagram.com") && url.contains("/reel"))
    }

    fun isYouTube(url: String): Boolean = host(url).let { it == "youtu.be" || it.endsWith("youtube.com") }

    private val TRACKING = Regex("^(utm_.*|fbclid|gclid|dclid|msclkid|igshid|igsh|si|feature|mibextid|ref|ref_src|_ga|mc_cid|mc_eid|share_source)$", RegexOption.IGNORE_CASE)
    private val YT_PATH = Regex("/(?:shorts|embed|live|v)/([A-Za-z0-9_-]+)")

    /**
     * The link made comparable: host in small letters without www./m., tracking bits (utm_…, fbclid, si…) and the
     * #fragment removed, a trailing slash dropped, and every form of a YouTube video (youtu.be/ID, watch?v=ID,
     * shorts/ID) the same.
     */
    fun normalize(url: String): String {
        val u = runCatching { java.net.URI(url.trim()) }.getOrNull() ?: return url.trim().lowercase()
        val h = u.host.orEmpty().lowercase().removePrefix("www.").removePrefix("m.")
        val q = query(u)
        if (h == "youtu.be" || h.endsWith("youtube.com")) {
            val id = if (h == "youtu.be") u.path.orEmpty().trim('/').substringBefore('/') else q["v"] ?: YT_PATH.find(u.path.orEmpty())?.groupValues?.get(1)
            if (!id.isNullOrBlank()) return "youtube.com/watch?v=$id"
        }
        val kept = q.filterKeys { !TRACKING.matches(it) }.toSortedMap().entries.joinToString("&") { (k, v) -> if (v.isEmpty()) k else "$k=$v" }
        val path = u.rawPath.orEmpty().trimEnd('/')
        return h + path + if (kept.isNotEmpty()) "?$kept" else ""
    }

    private val SHOPS = listOf("daraz.com.bd", "amazon.", "aliexpress.", "ebay.", "chaldal.com", "pickaboo.com", "rokomari.com", "othoba.com", "evaly.com.bd", "shajgoj.com", "startech.com.bd", "ryanscomputers.com")
    private val CODE = listOf("github.com", "gitlab.com", "bitbucket.org", "stackoverflow.com", "stackexchange.com", "npmjs.com", "pypi.org", "developer.android.com", "kotlinlang.org", "pub.dev")
    private val DOCS = listOf("docs.google.com", "drive.google.com", "notion.so", "notion.site", "dropbox.com", "onedrive.live.com", "1drv.ms")
    private val NEWS = listOf("prothomalo.com", "bdnews24.com", "thedailystar.net", "jugantor.com", "kalerkantho.com", "bbc.com", "bbc.co.uk", "cnn.com", "aljazeera.com", "dhakatribune.com", "tbsnews.net", "samakal.com", "ittefaq.com.bd", "reuters.com", "nytimes.com", "theguardian.com")

    /** What kind of link [url] is (YouTube, Facebook, other video, PDF, shop, code, document, news, article). */
    fun kind(url: String): LinkKind {
        val h = host(url).lowercase()
        val path = runCatching { java.net.URI(url.trim()).path.orEmpty().lowercase() }.getOrDefault("")
        fun on(list: List<String>) = list.any { d -> if (d.endsWith(".")) h.startsWith(d) || h.contains(".$d") else h == d || h.endsWith(".$d") }
        return when {
            isYouTube(url) -> LinkKind.YOUTUBE
            h.endsWith("facebook.com") || h == "fb.watch" || h == "fb.com" -> LinkKind.FACEBOOK
            isVideo(url) -> LinkKind.VIDEO
            path.endsWith(".pdf") -> LinkKind.PDF
            on(DOCS) -> LinkKind.DOCUMENT
            on(CODE) -> LinkKind.CODE
            on(SHOPS) -> LinkKind.SHOPPING
            on(NEWS) -> LinkKind.NEWS
            path.trim('/').count { it == '/' } >= 1 || listOf("blog", "article", "medium.com", "substack.com", "wikipedia.org").any { it in h || it in path } -> LinkKind.ARTICLE
            else -> LinkKind.OTHER
        }
    }

    private val MEDIA_EXT = Regex("""\.(mp4|m4v|webm|mkv|mov|m3u8|mp3|m4a|aac|ogg|oga|opus|wav|flac)$""", RegexOption.IGNORE_CASE)

    /** A link straight to a media file (mp4, mp3, m3u8…) or a Drive direct download: played by Lifora's own player. */
    fun isDirectMedia(url: String): Boolean {
        val u = runCatching { java.net.URI(url.trim()) }.getOrNull() ?: return false
        val path = u.path.orEmpty()
        return MEDIA_EXT.containsMatchIn(path) || (host(url) == "drive.google.com" && (u.rawQuery.orEmpty().contains("export=download")))
    }

    /** Only sound (mp3, m4a…): no picture to show. */
    fun isAudio(url: String): Boolean = Regex("""\.(mp3|m4a|aac|ogg|oga|opus|wav|flac)$""", RegexOption.IGNORE_CASE).containsMatchIn(runCatching { java.net.URI(url.trim()).path.orEmpty() }.getOrDefault(""))

    /** The folder a rule puts links from [url]'s site into, or null. */
    fun folderFor(url: String, rules: List<LinkRule>): String? {
        val h = host(url).lowercase()
        return rules.firstOrNull { r -> h == r.host || h.endsWith("." + r.host) }?.folderId
    }

    /** Several links pasted at once (one per line, or among other words): each address once. */
    fun allLinks(text: String): List<String> = URL.findAll(text).map { it.value.trimEnd('.', ',', ')', ']') }.distinctBy { normalize(it) }.toList()

    private val BOOKMARK = Regex("<A\\s+[^>]*HREF=\"(https?://[^\"]+)\"[^>]*>(.*?)</A>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))

    /** A bookmarks file browsers can import (Netscape format): links grouped by folder (title, address, folder or ""). */
    fun toBookmarks(links: List<Triple<String, String, String>>): String = buildString {
        fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
        append("<!DOCTYPE NETSCAPE-Bookmark-file-1>\n<META HTTP-EQUIV=\"Content-Type\" CONTENT=\"text/html; charset=UTF-8\">\n<TITLE>Lifora links</TITLE>\n<H1>Lifora links</H1>\n<DL><p>\n")
        links.groupBy { it.third }.toSortedMap().forEach { (folder, l) ->
            if (folder.isNotBlank()) append("<DT><H3>").append(esc(folder)).append("</H3>\n<DL><p>\n")
            l.forEach { (title, url, _) -> append("<DT><A HREF=\"").append(esc(url)).append("\">").append(esc(title.ifBlank { url })).append("</A>\n") }
            if (folder.isNotBlank()) append("</DL><p>\n")
        }
        append("</DL><p>\n")
    }

    /** Links in a browser's bookmarks file (Chrome / Firefox "Export bookmarks" HTML): (address, title). */
    fun bookmarks(html: String): List<Pair<String, String>> =
        BOOKMARK.findAll(html).map { unescape(it.groupValues[1]) to unescape(clean(it.groupValues[2])).trim() }.distinctBy { normalize(it.first) }.toList()

    private fun unescape(s: String) = s.replace("&quot;", "\"").replace("&lt;", "<").replace("&gt;", ">").replace("&#39;", "'").replace("&amp;", "&")

    /** Friendly site name: "YouTube", "Facebook", or the host. */
    fun siteName(url: String): String = when {
        isYouTube(url) -> "YouTube"
        host(url).endsWith("facebook.com") || host(url) == "fb.watch" -> "Facebook"
        host(url).endsWith("instagram.com") -> "Instagram"
        host(url).endsWith("tiktok.com") -> "TikTok"
        host(url) == "wa.me" || host(url).endsWith("whatsapp.com") -> "WhatsApp"
        else -> host(url)
    }

    /** Reads <title>, Open Graph / Twitter tags and the description meta from a page's HTML head. */
    fun parse(html: String): LinkMeta {
        val head = html.take(400_000)
        fun meta(vararg keys: String): String = keys.firstNotNullOfOrNull { k ->
            Regex("""<meta[^>]+(?:property|name)\s*=\s*["']$k["'][^>]*>""", RegexOption.IGNORE_CASE).find(head)?.value?.let { tag ->
                Regex("""content\s*=\s*["']([^"']*)["']""", RegexOption.IGNORE_CASE).find(tag)?.groupValues?.get(1)
            }?.takeIf { it.isNotBlank() }
        }.orEmpty()
        val title = meta("og:title", "twitter:title").ifBlank {
            Regex("""<title[^>]*>(.*?)</title>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)).find(head)?.groupValues?.get(1).orEmpty()
        }
        return LinkMeta(clean(title), clean(meta("og:description", "twitter:description", "description")), clean(meta("og:site_name")), meta("og:image", "twitter:image"))
    }

    /** Titles that only say "log in" (Facebook, Instagram) carry no meaning. */
    fun meaningless(title: String): Boolean = title.isBlank() || title.lowercase().let { t ->
        t == "facebook" || t == "instagram" || t.startsWith("log in") || t.contains("log into facebook") || t == "youtube" || t == "tiktok - make your day"
    }

    /** A video's length from its page: YouTube's lengthSeconds, or the og:video:duration / itemprop duration tags. */
    fun durationSeconds(html: String): Long {
        Regex(""""lengthSeconds"\s*:\s*"(\d+)"""").find(html)?.let { return it.groupValues[1].toLong() }
        Regex("""<meta[^>]+(?:property|name)\s*=\s*["'](?:og:video:duration|video:duration)["'][^>]*content\s*=\s*["'](\d+)["']""", RegexOption.IGNORE_CASE).find(html)?.let { return it.groupValues[1].toLong() }
        Regex("""itemprop\s*=\s*["']duration["'][^>]*content\s*=\s*["']PT(?:(\d+)H)?(?:(\d+)M)?(?:(\d+)S)?["']""", RegexOption.IGNORE_CASE).find(html)?.let { m ->
            val (h, mi, s) = m.destructured
            return (h.toLongOrNull() ?: 0) * 3600 + (mi.toLongOrNull() ?: 0) * 60 + (s.toLongOrNull() ?: 0)
        }
        return 0
    }

    /** "1:05:09" or "12:30". */
    fun clock(seconds: Long): String = if (seconds >= 3600) "%d:%02d:%02d".format(seconds / 3600, seconds % 3600 / 60, seconds % 60) else "%d:%02d".format(seconds / 60, seconds % 60)

    /** A player address that can be shown inside the app (YouTube, Facebook, Vimeo, TikTok, Instagram, Dailymotion, Google Drive), or null. */
    fun embedUrl(url: String): String? {
        val h = host(url)
        val u = runCatching { java.net.URI(url.trim()) }.getOrNull() ?: return null
        val path = u.path.orEmpty()
        val q = query(u)
        return when {
            h == "youtu.be" -> path.trim('/').substringBefore('/').takeIf { it.isNotBlank() }?.let { "https://www.youtube.com/embed/$it" }
            h.endsWith("youtube.com") || h.endsWith("youtube-nocookie.com") -> {
                val id = q["v"]?.takeIf { it.isNotBlank() }
                    ?: Regex("""/(?:shorts|embed|live|v)/([A-Za-z0-9_-]+)""").find(path)?.groupValues?.get(1)
                when {
                    id != null -> "https://www.youtube.com/embed/$id"
                    q["list"] != null -> "https://www.youtube.com/embed/videoseries?list=" + q["list"]
                    else -> null
                }
            }
            h == "fb.watch" || (h.endsWith("facebook.com") && (path.contains("/videos/") || path.startsWith("/watch") || path.startsWith("/reel") || path.startsWith("/share/v/") || path.startsWith("/share/r/"))) ->
                "https://www.facebook.com/plugins/video.php?show_text=false&href=" + java.net.URLEncoder.encode(url.trim(), "UTF-8")
            h.endsWith("vimeo.com") -> Regex("""/(\d+)""").find(path)?.groupValues?.get(1)?.let { "https://player.vimeo.com/video/$it" }
            h.endsWith("tiktok.com") -> Regex("""/video/(\d+)""").find(path)?.groupValues?.get(1)?.let { "https://www.tiktok.com/embed/v2/$it" }
            h.endsWith("instagram.com") -> Regex("""/(p|reel|reels|tv)/([A-Za-z0-9_-]+)""").find(path)?.groupValues?.let { "https://www.instagram.com/" + (if (it[1] == "reels") "reel" else it[1]) + "/" + it[2] + "/embed" }
            h.endsWith("dailymotion.com") -> Regex("""/video/([A-Za-z0-9]+)""").find(path)?.groupValues?.get(1)?.let { "https://www.dailymotion.com/embed/video/$it" }
            h == "dai.ly" -> path.trim('/').takeIf { it.isNotBlank() }?.let { "https://www.dailymotion.com/embed/video/$it" }
            h == "drive.google.com" -> Regex("""/file/d/([A-Za-z0-9_-]+)""").find(path)?.groupValues?.get(1)?.let { "https://drive.google.com/file/d/$it/preview" }
            else -> null
        }
    }

    /**
     * The address the in-app player loads: [embedUrl] with the start time from the link (t=90, t=1m30s) and, for
     * YouTube, inline play and the app's origin (YouTube refuses embeds that don't say which app they are in).
     */
    fun playerUrl(url: String, origin: String): String? {
        val e = embedUrl(url) ?: return null
        val u = runCatching { java.net.URI(url.trim()) }.getOrNull()
        val start = u?.let { startSeconds(query(it)["t"] ?: query(it)["start"] ?: u.rawFragment?.removePrefix("t=")) } ?: 0
        val sep = if ('?' in e) "&" else "?"
        return when {
            e.startsWith("https://www.youtube.com/embed/") ->
                e + sep + "playsinline=1&rel=0&modestbranding=1&enablejsapi=1&origin=" + java.net.URLEncoder.encode(origin, "UTF-8") + if (start > 0) "&start=$start" else ""
            e.startsWith("https://player.vimeo.com/") && start > 0 -> "$e#t=${start}s"
            e.startsWith("https://www.dailymotion.com/embed/") && start > 0 -> "$e?start=$start"
            else -> e
        }
    }

    /** "90", "90s", "1m30s", "1h2m3s" → seconds. */
    fun startSeconds(t: String?): Long {
        if (t.isNullOrBlank()) return 0
        t.toLongOrNull()?.let { return it }
        val m = Regex("""(?:(\d+)h)?(?:(\d+)m)?(?:(\d+)s)?""").matchEntire(t) ?: return 0
        val (hh, mm, ss) = m.destructured
        return (hh.toLongOrNull() ?: 0) * 3600 + (mm.toLongOrNull() ?: 0) * 60 + (ss.toLongOrNull() ?: 0)
    }

    private fun query(u: java.net.URI): Map<String, String> =
        u.rawQuery.orEmpty().split('&').filter { it.isNotBlank() }.associate { p ->
            p.substringBefore('=') to runCatching { java.net.URLDecoder.decode(p.substringAfter('=', ""), "UTF-8") }.getOrDefault(p.substringAfter('=', ""))
        }

    /** The readable words of a page (no scripts, styles or tags), for a short summary. */
    fun pageText(html: String, max: Int = 6000): String {
        val body = html.take(800_000)
            .replace(Regex("""<(script|style|noscript|svg|head)[^>]*>.*?</\1>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), " ")
            .replace(Regex("""<[^>]+>"""), " ")
        return body.replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'").replace("&nbsp;", " ")
            .replace(Regex("\\s+"), " ").trim().take(max)
    }

    /** A page's text for reading: the article (when the page marks one) with its paragraphs and headings kept. */
    fun readable(html: String, max: Int = 20_000): String {
        val page = html.take(1_500_000)
        val article = Regex("<article[^>]*>(.*?)</article>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)).find(page)?.groupValues?.get(1)
            ?: Regex("<main[^>]*>(.*?)</main>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)).find(page)?.groupValues?.get(1) ?: page
        return article
            .replace(Regex("<(script|style|noscript|svg|head|nav|footer|aside|form)[^>]*>.*?</\\1>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), " ")
            .replace(Regex("<br\\s*/?>|</(p|h[1-6]|li|div|blockquote|tr)>", RegexOption.IGNORE_CASE), "\n\n")
            .replace(Regex("<[^>]+>"), " ")
            .replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'").replace("&nbsp;", " ").replace("&lt;", "<").replace("&gt;", ">")
            .lines().map { it.replace(Regex("[ \t]+"), " ").trim() }.joinToString("\n")
            .replace(Regex("\n{3,}"), "\n\n").trim().take(max)
    }

    fun clean(s: String): String = s.replace(Regex("<[^>]+>"), "")
        .replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'").replace("&#x27;", "'").replace("&lt;", "<").replace("&gt;", ">").replace("&nbsp;", " ")
        .replace(Regex("&#(\\d+);")) { m -> m.groupValues[1].toIntOrNull()?.let { String(Character.toChars(it)) } ?: m.value }
        .replace(Regex("\\s+"), " ").trim().take(300)
}
