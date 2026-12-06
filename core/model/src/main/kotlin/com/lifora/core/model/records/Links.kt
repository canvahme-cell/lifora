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
)

/** What a page says about itself. */
data class LinkMeta(val title: String = "", val description: String = "", val site: String = "", val image: String = "")

object LinkTools {
    private val URL = Regex("""https?://[^\s<>"']+""", RegexOption.IGNORE_CASE)
    private val VIDEO_HOSTS = listOf("youtube.com", "youtu.be", "m.youtube.com", "fb.watch", "vimeo.com", "tiktok.com", "dailymotion.com")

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
            (h.endsWith("facebook.com") && (url.contains("/videos/") || url.contains("/watch") || url.contains("/reel"))) ||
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

    fun clean(s: String): String = s.replace(Regex("<[^>]+>"), "")
        .replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'").replace("&#x27;", "'").replace("&lt;", "<").replace("&gt;", ">").replace("&nbsp;", " ")
        .replace(Regex("&#(\\d+);")) { m -> m.groupValues[1].toIntOrNull()?.let { String(Character.toChars(it)) } ?: m.value }
        .replace(Regex("\\s+"), " ").trim().take(300)
}
