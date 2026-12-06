package com.lifora.core.ai

import com.lifora.core.data.records.RecordRepository
import com.lifora.core.model.records.LinkData
import com.lifora.core.model.records.LinkMeta
import com.lifora.core.model.records.LinkTools
import com.lifora.core.model.records.Record
import com.lifora.core.model.records.RecordKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The Links section: a copied or shared link is kept with its title and a short description. The page's own title and
 * description are read first (YouTube through its public oEmbed); when they say nothing useful and an AI is set up,
 * the AI writes one line from the link and title. Offline, the link is kept and filled in later.
 */
@Singleton
class LinkRepository @Inject constructor(
    private val records: RecordRepository,
    private val assistant: AssistantRepository,
) {
    private val http = OkHttpClient.Builder().connectTimeout(10, TimeUnit.SECONDS).readTimeout(15, TimeUnit.SECONDS).followRedirects(true).build()
    private val json = Json { ignoreUnknownKeys = true }

    val links: Flow<List<Record>> = records.observeKind(RecordKind.LINK)

    /** Saves the link at once (title = what came with it, or the site) and fills in the details. Returns the record id. */
    suspend fun save(url: String, hint: String = ""): String {
        // The same link again: keep the one already saved.
        records.observeKind(RecordKind.LINK).first().firstOrNull { runCatching { it.typed<LinkData>().url }.getOrNull() == url }?.let { return it.id }
        val data = LinkData(url, LinkTools.siteName(url), LinkTools.isVideo(url))
        val id = records.save(Record("", RecordKind.LINK, title = hint.ifBlank { LinkTools.siteName(url) }.take(200)).withData(LinkData.serializer(), data))
        runCatching { fill(id) }
        return id
    }

    /** Reads the page (and asks the AI if needed) and updates the saved link. */
    suspend fun fill(id: String) {
        val r = records.get(id) ?: return
        val d = runCatching { r.typed<LinkData>() }.getOrNull() ?: return
        val meta = withContext(Dispatchers.IO) { runCatching { fetch(d.url) }.getOrNull() } ?: LinkMeta()
        var title = meta.title.takeIf { !LinkTools.meaningless(it) } ?: r.title
        var desc = meta.description
        var source = if (meta.title.isNotBlank() || meta.description.isNotBlank()) "page" else ""
        if (desc.isBlank() || LinkTools.meaningless(title) || title == d.site) {
            runCatching { describe(d.url, title, meta) }.getOrNull()?.let { (t, s) ->
                if (LinkTools.meaningless(title) || title == d.site) title = t.ifBlank { title }
                desc = s
                source = "ai"
            }
        }
        records.save(r.copy(title = title.take(200), body = desc.take(600)).withData(LinkData.serializer(), d.copy(site = meta.site.ifBlank { d.site }, image = meta.image, source = source)))
    }

    private fun get(url: String): String? {
        val req = Request.Builder().url(url)
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124 Mobile Safari/537.36")
            .header("Accept-Language", "bn,en;q=0.8").build()
        http.newCall(req).execute().use { res ->
            if (!res.isSuccessful) return null
            val body = res.body ?: return null
            return body.source().let { src -> src.request(600_000); src.buffer.readUtf8(minOf(src.buffer.size, 600_000)) }
        }
    }

    private fun fetch(url: String): LinkMeta {
        if (LinkTools.isYouTube(url)) {
            get("https://www.youtube.com/oembed?format=json&url=" + java.net.URLEncoder.encode(url, "UTF-8"))?.let { text ->
                val o = json.parseToJsonElement(text).jsonObject
                val title = o["title"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val author = o["author_name"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val page = runCatching { get(url)?.let { LinkTools.parse(it) } }.getOrNull()
                return LinkMeta(title, page?.description?.takeIf { it.isNotBlank() } ?: author.let { if (it.isBlank()) "" else "YouTube · $it" }, "YouTube", o["thumbnail_url"]?.jsonPrimitive?.contentOrNull.orEmpty())
            }
        }
        return get(url)?.let { LinkTools.parse(it) } ?: LinkMeta()
    }

    /** One short title and one or two lines about the link, from the AI (it sees the link and what the page said). */
    private suspend fun describe(url: String, title: String, meta: LinkMeta): Pair<String, String> {
        val system = """
            You describe a saved link for a personal app in Bangladesh. You cannot open it: use the address, the site and any title given.
            Reply with two lines only: line 1 a short title (under 60 characters); line 2 one or two short sentences on what the
            video or page is about. Write in Bangla if the title is Bangla, otherwise English. If you cannot tell, say what kind of site it is.
        """.trimIndent()
        val reply = assistant.complete(system, "Link: $url\nSite: ${LinkTools.siteName(url)}\nTitle: $title\nPage text: ${meta.description}")
        val lines = reply.lines().map { it.trim().removePrefix("1.").removePrefix("2.").trim() }.filter { it.isNotEmpty() }
        return (lines.firstOrNull().orEmpty()) to lines.drop(1).joinToString(" ")
    }

    suspend fun markOpened(r: Record) {
        val d = runCatching { r.typed<LinkData>() }.getOrNull() ?: return
        if (!d.opened) records.save(r.withData(LinkData.serializer(), d.copy(opened = true)))
    }

    suspend fun delete(id: String) = records.moveToTrash(id)
}
