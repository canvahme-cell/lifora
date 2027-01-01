package com.lifora.core.ai

import com.lifora.core.model.records.LinkMeta
import com.lifora.core.model.records.LinkTools
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Reads what a link's page says about itself. YouTube answers through its public oEmbed (small and quick), then its
 * page adds the description and length. Facebook shows a phone browser only its login page, so it is read the way
 * BackTune does: as a desktop browser, taking the title, picture and the video's own files from the page; a page that
 * still hides behind the login is asked for through Facebook's public embed player. Every call blocks: run it on IO.
 */
@Singleton
class LinkPages internal constructor(private val http: OkHttpClient) {
    @Inject constructor() : this(
        OkHttpClient.Builder().connectTimeout(10, TimeUnit.SECONDS).readTimeout(15, TimeUnit.SECONDS).callTimeout(25, TimeUnit.SECONDS).followRedirects(true).build(),
    )

    private class Page(val url: String, val html: String)

    private val json = Json { ignoreUnknownKeys = true }

    /** The quick, small answer: a YouTube video's title, channel and picture. Null for other sites, or when it has none. */
    fun card(url: String): LinkMeta? {
        if (!LinkTools.isYouTube(url)) return null
        // Its plainest address: oEmbed does not know every form (music.youtube.com, /live/…).
        val asked = LinkTools.youTubeId(url)?.let { "https://www.youtube.com/watch?v=$it" } ?: url
        val text = get("https://www.youtube.com/oembed?format=json&url=" + URLEncoder.encode(asked, "UTF-8"))?.html ?: return null
        val o = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull() ?: return null
        fun s(key: String) = runCatching { o[key]?.jsonPrimitive?.contentOrNull }.getOrNull().orEmpty()
        val title = s("title").trim()
        if (title.isBlank()) return null
        return LinkMeta(title, s("author_name").let { if (it.isBlank()) "" else "YouTube · $it" }, "YouTube", s("thumbnail_url"))
    }

    /** All the page says. Blank fields where it says nothing; throws [IOException] when it could not be reached. */
    fun read(url: String): LinkMeta = when {
        LinkTools.isYouTube(url) -> youTube(url)
        LinkTools.isFacebook(url) -> facebook(url)
        else -> get(url)?.let { p -> LinkTools.parse(p.html).copy(seconds = LinkTools.durationSeconds(p.html)) } ?: LinkMeta()
    }

    /** The page's HTML, or null when the site refuses. */
    fun html(url: String): String? = (if (LinkTools.isFacebook(url)) get(LinkTools.facebookDesktop(url), DESKTOP) else get(url))?.html

    private fun youTube(url: String): LinkMeta {
        val watch = LinkTools.youTubeId(url)?.let { "https://www.youtube.com/watch?v=$it" } ?: url
        val html = get(watch, DESKTOP)?.html.orEmpty()
        val page = LinkTools.parse(html)
        val title = page.title.removeSuffix(" - YouTube").trim()
        return page.copy(title = if (LinkTools.meaningless(title)) "" else title, site = "YouTube", seconds = LinkTools.durationSeconds(html))
    }

    private fun facebook(url: String): LinkMeta {
        val page = get(LinkTools.facebookDesktop(url), DESKTOP)
        val own = page?.let { LinkTools.parseFacebook(it.html, it.url) } ?: LinkMeta(site = "Facebook")
        val target = own.canonical.ifBlank { url }
        val video = LinkTools.isVideo(target) || LinkTools.isVideo(url)
        // Some videos' pages name no picture; the embed player has none either.
        if (own.title.isNotBlank() && if (video) own.stream.isNotBlank() || own.streamSmall.isNotBlank() else own.image.isNotBlank()) return own
        // Facebook's own embed player shows public videos without logging in.
        val kind = if (video) "video" else "post"
        val embed = runCatching { get("https://www.facebook.com/plugins/$kind.php?show_text=true&href=" + URLEncoder.encode(target, "UTF-8"), DESKTOP) }.getOrNull() ?: return own
        return own.or(LinkTools.parseFacebook(embed.html).copy(canonical = ""))
    }

    private fun get(url: String, agent: String = PHONE): Page? {
        val desktop = agent == DESKTOP
        val req = Request.Builder().url(url).header("User-Agent", agent)
            // Facebook's English page, so that "… views · … reactions" before the title is recognised.
            .header("Accept-Language", if (desktop) "en-US,en;q=0.9" else "bn,en;q=0.8")
        if (desktop) {
            req.header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                .header("Sec-Fetch-Dest", "document").header("Sec-Fetch-Mode", "navigate").header("Sec-Fetch-Site", "none")
        }
        http.newCall(req.build()).execute().use { res ->
            if (!res.isSuccessful) return null
            val src = res.body?.source() ?: return null
            // YouTube and Facebook put what we need far down; more than this is not worth the data.
            src.request(MAX)
            return Page(res.request.url.toString(), src.buffer.readUtf8(minOf(src.buffer.size, MAX)))
        }
    }

    private companion object {
        const val MAX = 3_000_000L
        const val PHONE = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124 Mobile Safari/537.36"
        const val DESKTOP = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
    }
}
