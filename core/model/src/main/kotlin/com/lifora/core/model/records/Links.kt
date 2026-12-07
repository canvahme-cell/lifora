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
)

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

    fun clean(s: String): String = s.replace(Regex("<[^>]+>"), "")
        .replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'").replace("&#x27;", "'").replace("&lt;", "<").replace("&gt;", ">").replace("&nbsp;", " ")
        .replace(Regex("&#(\\d+);")) { m -> m.groupValues[1].toIntOrNull()?.let { String(Character.toChars(it)) } ?: m.value }
        .replace(Regex("\\s+"), " ").trim().take(300)
}
