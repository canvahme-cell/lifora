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
    /** The real address behind a share link (facebook.com/share/…, fb.watch/…), once it is known. */
    val canonical: String = "",
    /** How often reading the page found nothing, and when it was last tried ([LinkTools.needsDetails]). */
    val tries: Int = 0,
    val triedAt: Long = 0,
) {
    /** The address to play or read: the real one when the saved one only points to it. */
    val target: String get() = canonical.ifBlank { url }
}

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

/**
 * What a page says about itself. [canonical] is the page's real address when it differs from the one asked for;
 * [stream] and [streamSmall] are a Facebook video's own files (HD and SD), good for a few hours only.
 */
@Serializable
data class LinkMeta(
    val title: String = "", val description: String = "", val site: String = "", val image: String = "", val seconds: Long = 0,
    val canonical: String = "", val stream: String = "", val streamSmall: String = "",
    /** The page says it is a video (a Facebook post's address does not tell). */
    val video: Boolean = false,
) {
    /** This, with what it lacks taken from [o]. */
    fun or(o: LinkMeta) = LinkMeta(
        title.ifBlank { o.title }, description.ifBlank { o.description }, site.ifBlank { o.site }, image.ifBlank { o.image },
        if (seconds > 0) seconds else o.seconds, canonical.ifBlank { o.canonical }, stream.ifBlank { o.stream }, streamSmall.ifBlank { o.streamSmall },
        video || o.video,
    )
}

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

    /** The id of a YouTube video (any form of its link), or null for channels and playlists. */
    fun youTubeId(url: String): String? = if (isYouTube(url)) normalize(url).takeIf { it.startsWith("youtube.com/watch?v=") }?.substringAfter("v=") else null

    fun isFacebook(url: String): Boolean = host(url).lowercase().let { it == "fb.watch" || it == "fb.com" || it == "facebook.com" || it.endsWith(".facebook.com") }

    /** A link Lifora plays itself or in the site's own player. */
    fun playable(d: LinkData): Boolean = isDirectMedia(d.target) || embedUrl(d.target) != null || embedUrl(d.url) != null || (d.video && isFacebook(d.url))

    /**
     * Whether a saved link still lacks its own title or picture and is worth reading again now: after a minute the
     * first time, then ever longer (up to a day), and no more after eight tries. Your own title is left alone.
     */
    fun needsDetails(title: String, d: LinkData, now: Long): Boolean {
        if (d.edited) return false
        val lacking = meaningless(title) || title == siteName(d.url) || title.contains("&#") || (d.image.isBlank() && isFacebook(d.url))
        if (!lacking || d.tries >= 8) return false
        val wait = if (d.tries <= 0) 0L else minOf(DAY, 60_000L shl (2 * (d.tries - 1)))
        return now - d.triedAt >= wait
    }

    private const val DAY = 86_400_000L

    /** A picture or video address that says it is no longer good (fbcdn's oe=, others' expire=). */
    fun expired(mediaUrl: String, now: Long): Boolean {
        val q = runCatching { query(java.net.URI(entities(mediaUrl))) }.getOrNull() ?: return false
        val until = q["oe"]?.toLongOrNull(16) ?: q["expire"]?.toLongOrNull() ?: return false
        return now / 1000 >= until
    }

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

    private val META = Regex("""<meta\b(?:[^>"']++|"[^"]*"|'[^']*')*+>""", RegexOption.IGNORE_CASE)
    private val LINK_TAG = Regex("""<link\b(?:[^>"']++|"[^"]*"|'[^']*')*+>""", RegexOption.IGNORE_CASE)
    private val ATTR = Regex("""([\w:-]+)\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s"'>]+))""")
    private val TITLE = Regex("""<title[^>]*>(.*?)</title>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))

    private fun attributes(tag: String): Map<String, String> =
        ATTR.findAll(tag).associate { m -> m.groupValues[1].lowercase() to m.groupValues.drop(2).firstOrNull { it.isNotEmpty() }.orEmpty() }

    /** Reads <title>, Open Graph / Twitter tags and the description meta from a page's HTML. */
    fun parse(html: String): LinkMeta {
        val tags = HashMap<String, String>()
        META.findAll(html).forEach { m ->
            val a = attributes(m.value)
            val content = a["content"]?.takeIf { it.isNotBlank() } ?: return@forEach
            listOfNotNull(a["property"], a["name"]).forEach { tags.putIfAbsent(it.lowercase(), content) }
        }
        fun meta(vararg keys: String): String = keys.firstNotNullOfOrNull { tags[it] }.orEmpty()
        val title = meta("og:title", "twitter:title").ifBlank { TITLE.find(html)?.groupValues?.get(1).orEmpty() }
        return LinkMeta(
            clean(title), clean(meta("og:description", "twitter:description", "description")), clean(meta("og:site_name")),
            // The address as the browser would use it: "&amp;" in it breaks signed pictures (Facebook's).
            entities(unJson(meta("og:image", "twitter:image"))).trim(),
        )
    }

    /** Titles that only say "log in" or name the site (Facebook, Instagram) carry no meaning. */
    fun meaningless(title: String): Boolean {
        val t = title.trim().lowercase()
        return t.isBlank() || t in EMPTY_TITLES || LOGIN.containsMatchIn(t)
    }

    private val EMPTY_TITLES = setOf(
        "facebook", "facebook watch", "video", "watch", "watch | facebook", "reels", "reels | facebook", "video | facebook", "videos | facebook", "error", "error facebook",
        "instagram", "youtube", "- youtube", "tiktok - make your day", "before you continue to youtube", "content not found", "page not found",
    )
    private val LOGIN = Regex("""^log in\b|log in or sign up|log into facebook|^facebook\s*[-–—]\s*log|content isn.?t available|^redirecting""")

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

    private val ENTITY = Regex("""&(?:#[xX]([0-9a-fA-F]{1,6})|#(\d{1,7})|(amp|quot|apos|lt|gt|nbsp));""")

    /** HTML's &amp; &#39; &#x9ac; … as the characters they stand for (each once: "&amp;lt;" is "&lt;"). */
    fun entities(s: String): String = if ('&' !in s) s else ENTITY.replace(s) { m ->
        val code = m.groupValues[1].toIntOrNull(16) ?: m.groupValues[2].toIntOrNull()
        when {
            code != null -> if (code > 0 && Character.isValidCodePoint(code)) String(Character.toChars(code)) else ""
            else -> when (m.groupValues[3]) { "amp" -> "&"; "quot" -> "\""; "apos" -> "'"; "lt" -> "<"; "gt" -> ">"; else -> " " }
        }
    }

    private val JSON_ESCAPE = Regex("""\\(?:u([0-9a-fA-F]{4})|(.))""")

    /** A text taken out of a page's JSON: \/ \" \n \u09ac as the characters they stand for. */
    internal fun unJson(s: String): String = if ('\\' !in s) s else JSON_ESCAPE.replace(s) { m ->
        m.groupValues[1].toIntOrNull(16)?.toChar()?.toString() ?: when (val c = m.groupValues[2]) { "n", "r", "t" -> " "; "b", "f" -> ""; else -> c }
    }

    fun clean(s: String): String = entities(s.replace(Regex("<[^>]+>"), "")).replace(Regex("\\s+"), " ").trim().take(300)

    // ---------------------------------------------------------------- Facebook (the way BackTune reads it)

    private val FB_HD = listOf("browser_native_hd_url", "playable_url_quality_hd", "hd_src").map(::jsonText)
    private val FB_SD = listOf("browser_native_sd_url", "playable_url", "sd_src").map(::jsonText)
    private val FB_OWNER = listOf("owner", "owning_profile", "video_owner").map { Regex(""""$it"\s*:\s*\{[^{}]*?"name"\s*:\s*"((?:[^"\\]|\\.)+)"""") }
    private val FB_THUMB = Regex(""""preferred_thumbnail"\s*:\s*\{[^{}]*"image"\s*:\s*\{[^{}]*"uri"\s*:\s*"((?:[^"\\]|\\.)+)"""")
    private val FB_LENGTH = Regex(""""playable_duration_in_ms"\s*:\s*(\d+)""")
    private val FB_COUNTS = Regex("""^[\d.,]+\s*[KMB]?\s+(?:views?|reactions?|likes?|comments?|shares?)\b[^|]*\|\s*""", RegexOption.IGNORE_CASE)
    /** Comes just before a video's files and names the video; a reel's page carries the next reels too. */
    private val FB_MARK = Regex("""dash_mpd_debug\.mpd\?v=(\d+)""")
    private val FB_ID = Regex("""/(?:reel|videos(?:/[^/?]+)*)/(\d+)/?(?:\?|$)|[?&]v=(\d+)""")
    /** The embed player's own heading: the video's title, then the page it is from. */
    private val FB_EMBED_TITLE = Regex("""<a\b[^>]*\bhref="[^"]*\bref=embed_video&amp;v=\d+"[^>]*>([^<]+)</a>""")
    private val FB_EMBED_OWNER = Regex("""<a\b[^>]*\btitle="([^"]+)"[^>]*\bhref="[^"]*\?ref=embed_video"""")
    private val FB_KEEP = setOf("v", "story_fbid", "id", "fbid", "set")

    private fun jsonText(key: String) = Regex(""""$key"\s*:\s*"((?:[^"\\]|\\.)+)"""")

    /** Only Facebook's own servers are played from (the address comes out of a web page). */
    private fun facebookMedia(url: String): Boolean {
        val u = runCatching { java.net.URI(url) }.getOrNull() ?: return false
        val h = u.host?.lowercase() ?: return false
        return u.scheme.equals("https", true) && listOf("fbcdn.net", "facebook.com", "fbsbx.com").any { h == it || h.endsWith(".$it") }
    }

    /** The full site's address of a Facebook link (m., web. and mbasic. show less about a video). */
    fun facebookDesktop(url: String): String = url.trim().replaceFirst(Regex("^https?://(?:m|web|mbasic|touch)\\.facebook\\.com", RegexOption.IGNORE_CASE), "https://www.facebook.com")

    /**
     * The real address of a Facebook page reached through a share link, without what only tracks; a login page names
     * the page behind it (next=…). Null when [url] is not a page of its own.
     */
    fun facebookPage(url: String): String? {
        val u = runCatching { java.net.URI(entities(url.trim())) }.getOrNull() ?: return null
        if (!isFacebook(url) || host(url) == "fb.watch") return null
        val path = u.path.orEmpty()
        val q = query(u)
        if (path.startsWith("/login")) return q["next"]?.takeIf { !it.contains("/login") }?.let(::facebookPage)
        if (path.trim('/').isEmpty() || listOf("/share", "/checkpoint", "/plugins", "/l.php", "/unsupportedbrowser").any { path.startsWith(it) }) return null
        val kept = q.filterKeys { it in FB_KEEP }.entries.joinToString("&") { (k, v) -> "$k=" + java.net.URLEncoder.encode(v, "UTF-8") }
        return "https://www.facebook.com" + u.rawPath + if (kept.isNotEmpty()) "?$kept" else ""
    }

    /**
     * A Facebook video, reel or post from its page's HTML: title, page name, picture, length and the video's files.
     * Pages also carry other people's videos (the next reels, suggestions), and a page that is gone carries only those:
     * nothing is taken from them.
     */
    fun parseFacebook(html: String, finalUrl: String = ""): LinkMeta {
        val page = parse(html)
        val metas = META.findAll(html).map { attributes(it.value) }.toList()
        fun tag(key: String) = metas.firstOrNull { it["property"] == key }?.get("content").orEmpty()
        val canonical = facebookPage(tag("og:url"))
            ?: LINK_TAG.findAll(html).map { attributes(it.value) }.firstOrNull { it["rel"].equals("canonical", true) }?.get("href")?.let(::facebookPage)
            ?: facebookPage(finalUrl)
        // "1.2M views · 13K reactions | The title | The page": only the title is kept.
        val heading = page.title.replace(FB_COUNTS, "")
        val embedTitle = FB_EMBED_TITLE.find(html)?.groupValues?.get(1)?.let(::clean).orEmpty()
        val marks = FB_MARK.findAll(html).toList()
        val id = canonical?.let { FB_ID.find(it) }?.groupValues?.drop(1)?.firstOrNull { it.isNotEmpty() }
        val mark = marks.indexOfFirst { it.groupValues[1] == id }
        // Is this page about the thing asked for, or does it only suggest others?
        val about = mark >= 0 || embedTitle.isNotBlank() || tag("og:title").isNotBlank() || tag("og:url").isNotBlank()
        val files = when {
            mark >= 0 -> html.substring(marks[mark].range.first, marks.getOrNull(mark + 1)?.range?.first ?: html.length)
            // Not named: everything from the first name on is another video's.
            about || finalUrl.isBlank() -> html.substring(0, marks.firstOrNull()?.range?.first ?: html.length)
            else -> ""
        }
        fun first(l: List<Regex>, from: String) = l.firstNotNullOfOrNull { it.find(from)?.groupValues?.get(1) }?.let { entities(unJson(it)) }.orEmpty()
        val stream = first(FB_HD, files).takeIf(::facebookMedia).orEmpty()
        val small = first(FB_SD, files).takeIf(::facebookMedia).orEmpty()
        // A post's page is headed "Who - What they wrote…", and its og:title is only who.
        val post = clean(TITLE.find(html)?.groupValues?.get(1).orEmpty()).startsWith("$heading - ") && heading.isNotBlank()
        val owner = when {
            post -> heading
            heading != page.title && " | " in heading -> heading.substringAfterLast(" | ")
            about -> FB_EMBED_OWNER.find(html)?.groupValues?.get(1)?.let(::clean) ?: clean(first(FB_OWNER, html))
            else -> ""
        }
        val title = heading.removeSuffix(" | Facebook").let { t -> if (owner.isNotBlank()) t.removeSuffix(" | $owner").removeSuffix(" | $owner") else t }.trim()
        val text = page.description.takeUnless { meaningless(it) || it.startsWith("Log into Facebook", true) }.orEmpty()
        val headline = (if (post || meaningless(title)) embedTitle.ifBlank { headline(text) } else title).ifBlank { if (owner.isBlank()) "" else "$owner · Facebook" }
        // A video's length stands before its files, in the same entry.
        val length = when {
            mark >= 0 -> FB_LENGTH.findAll(html.substring(0, marks[mark].range.first)).lastOrNull() ?: FB_LENGTH.find(files)
            stream.isNotBlank() || small.isNotBlank() -> FB_LENGTH.find(files)
            else -> null
        }
        return LinkMeta(
            title = headline,
            // Who it is from, and what the title leaves out.
            description = listOf(owner, text.takeUnless { headline.startsWith(it.trimEnd('.', '…', ' ')) }.orEmpty()).filter { it.isNotBlank() }.joinToString(" · "),
            site = "Facebook",
            image = page.image.ifBlank { FB_THUMB.find(files)?.groupValues?.get(1)?.let { entities(unJson(it)) }.orEmpty() },
            seconds = length?.groupValues?.get(1)?.toLongOrNull()?.div(1000) ?: durationSeconds(html),
            canonical = canonical.orEmpty(), stream = stream, streamSmall = small,
            // Not og:type: Facebook says "video.other" of written posts as well.
            video = stream.isNotBlank() || small.isNotBlank() || tag("og:video").isNotBlank() || tag("og:video:url").isNotBlank(),
        )
    }

    /** The start of a text as a title: 120 letters at most, ending at a word. */
    private fun headline(text: String): String =
        if (text.length <= 120) text else text.take(120).let { it.substringBeforeLast(' ', it) }.trimEnd(',', '.', ';', ':', ' ') + "…"
}
