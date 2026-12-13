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
import kotlinx.coroutines.launch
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
 * The Links section: a copied or shared link is kept with the page's own title and description (YouTube through its
 * public oEmbed). Nothing is guessed. An AI summary is written only when you ask, from the page's real text.
 * Offline, the link is kept and filled in later.
 */
@Singleton
class LinkRepository @Inject constructor(
    private val records: RecordRepository,
    private val assistant: AssistantRepository,
    @com.lifora.core.common.ApplicationScope private val appScope: kotlinx.coroutines.CoroutineScope,
) {
    private val http = OkHttpClient.Builder().connectTimeout(10, TimeUnit.SECONDS).readTimeout(15, TimeUnit.SECONDS).followRedirects(true).build()
    private val json = Json { ignoreUnknownKeys = true }

    val links: Flow<List<Record>> = records.observeKind(RecordKind.LINK)

    /**
     * Saves the link at once (title = what came with it, or the site) and returns its id straight away; the page's
     * details are read afterwards in the app's own scope, so a slow network never holds up the share sheet and closing
     * the sheet does not stop it.
     */
    suspend fun save(url: String, hint: String = ""): String {
        // The same link again: keep the one already saved.
        records.observeKind(RecordKind.LINK).first().firstOrNull { runCatching { it.typed<LinkData>().url }.getOrNull() == url }?.let { return it.id }
        val data = LinkData(url, LinkTools.siteName(url), LinkTools.isVideo(url))
        val id = records.save(Record("", RecordKind.LINK, title = hint.ifBlank { LinkTools.siteName(url) }.take(200)).withData(LinkData.serializer(), data))
        appScope.launch { runCatching { fill(id) } }
        return id
    }

    /**
     * Reads the page's own title and description and updates the saved link. Nothing is guessed: when the page says
     * nothing, the description stays empty. Text you edited by hand is never replaced.
     */
    suspend fun fill(id: String) {
        val r = records.get(id) ?: return
        val d = runCatching { r.typed<LinkData>() }.getOrNull() ?: return
        val meta = withContext(Dispatchers.IO) { runCatching { fetch(d.url) }.getOrNull() } ?: LinkMeta()
        val title = if (d.edited) r.title else meta.title.takeIf { !LinkTools.meaningless(it) } ?: r.title
        val desc = if (d.edited) r.body else meta.description
        val source = when {
            d.edited -> d.source
            meta.title.isNotBlank() || meta.description.isNotBlank() -> "page"
            else -> ""
        }
        records.save(r.copy(title = title.take(200), body = desc.take(600)).withData(LinkData.serializer(), d.copy(site = meta.site.ifBlank { d.site }, image = meta.image, source = source, seconds = meta.seconds.takeIf { it > 0 } ?: d.seconds)))
    }

    /** Your own title and description; reading the page again will not change them. */
    suspend fun edit(id: String, title: String, description: String) {
        val r = records.get(id) ?: return
        val d = runCatching { r.typed<LinkData>() }.getOrNull() ?: return
        records.save(r.copy(title = title.trim().ifBlank { r.title }.take(200), body = description.trim().take(600)).withData(LinkData.serializer(), d.copy(edited = true, source = "you")))
    }

    /**
     * Opens the page, gives its real text to your AI and keeps a very short summary. When the page has too little
     * text (videos often do), the AI says so and nothing is saved. Returns the summary, or null.
     */
    suspend fun summarize(id: String): String? {
        val r = records.get(id) ?: return null
        val d = runCatching { r.typed<LinkData>() }.getOrNull() ?: return null
        val text = withContext(Dispatchers.IO) {
            val html = runCatching { get(d.url) }.getOrNull().orEmpty()
            val meta = runCatching { fetch(d.url) }.getOrNull() ?: LinkMeta()
            listOf(meta.title, meta.description, LinkTools.pageText(html)).filter { it.isNotBlank() }.joinToString("\n")
        }
        if (text.length < 40) return null
        val system = """
            Summarize a saved web page or video for a personal app in Bangladesh, using ONLY the page text given.
            Reply with one or two very short sentences (under 220 characters) on what it is about. No guessing.
            If the text does not say what the page or video is about (for example only a login wall), reply exactly: UNKNOWN
            Write in Bangla if the page is mostly Bangla, otherwise English.
        """.trimIndent()
        val reply = assistant.complete(system, "Link: ${d.url}\nPage text:\n$text").trim().removeSurrounding("\"")
        if (reply.isBlank() || reply.contains("UNKNOWN")) return null
        records.save(r.copy(body = reply.take(600)).withData(LinkData.serializer(), d.copy(source = "ai", edited = true)))
        return reply
    }

    suspend fun link(id: String): Record? = records.get(id)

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
                val html = runCatching { get(url) }.getOrNull().orEmpty()
                val page = LinkTools.parse(html)
                return LinkMeta(title, page.description.takeIf { it.isNotBlank() } ?: author.let { if (it.isBlank()) "" else "YouTube · $it" }, "YouTube", o["thumbnail_url"]?.jsonPrimitive?.contentOrNull.orEmpty(), LinkTools.durationSeconds(html))
            }
        }
        return get(url)?.let { html -> LinkTools.parse(html).copy(seconds = LinkTools.durationSeconds(html)) } ?: LinkMeta()
    }

    /** Puts a link on (or off) the watch-later list. */
    suspend fun setLater(id: String, on: Boolean) = update(id) { it.copy(later = on, watched = if (on) false else it.watched) }

    /** Marks it watched; its "tonight" reminder goes away. */
    suspend fun setWatched(id: String, on: Boolean) {
        val r = records.get(id) ?: return
        val d = runCatching { r.typed<LinkData>() }.getOrNull() ?: return
        if (on && d.taskId.isNotEmpty()) records.moveToTrash(d.taskId)
        records.save(r.withData(LinkData.serializer(), d.copy(watched = on, opened = true, taskId = if (on) "" else d.taskId)))
    }

    /** A reminder at [hour]:00 today (or tomorrow when that has passed) to watch it. Returns the time. */
    suspend fun remindTonight(id: String, title: String, hour: Int = 21): Long? {
        val r = records.get(id) ?: return null
        val d = runCatching { r.typed<LinkData>() }.getOrNull() ?: return null
        val zone = java.time.ZoneId.systemDefault()
        var at = java.time.LocalDate.now().atTime(hour, 0)
        if (at.isBefore(java.time.LocalDateTime.now())) at = at.plusDays(1)
        val millis = at.atZone(zone).toInstant().toEpochMilli()
        val base = d.taskId.takeIf { it.isNotEmpty() }?.let { records.get(it) }
            ?: Record("", RecordKind.TASK, status = com.lifora.core.model.records.TaskStatus.TODO.name)
        val taskId = records.save(
            base.copy(title = title, body = d.url, dueAt = millis, status = com.lifora.core.model.records.TaskStatus.TODO.name, doneAt = null)
                .withData(com.lifora.core.model.records.TaskData.serializer(), com.lifora.core.model.records.TaskData(remindAtTime = true, alert = com.lifora.core.model.records.AlertStyle.SOUND)),
        )
        records.save(r.withData(LinkData.serializer(), d.copy(later = true, taskId = taskId)))
        return millis
    }

    private suspend fun update(id: String, block: (LinkData) -> LinkData) {
        val r = records.get(id) ?: return
        val d = runCatching { r.typed<LinkData>() }.getOrNull() ?: return
        records.save(r.withData(LinkData.serializer(), block(d)))
    }

    /** A course or series: total parts and parts watched (the link counts as watched when all are done). */
    suspend fun setParts(id: String, parts: Int, done: Int) = update(id) {
        val p = parts.coerceIn(0, 999)
        val d = done.coerceIn(0, p)
        it.copy(parts = p, partsDone = d, watched = p > 0 && d == p || (p == 0 && it.watched))
    }

    /** Folders: the link's tags (shown as chips to filter the list). */
    suspend fun setTags(id: String, tags: List<String>) {
        val r = records.get(id) ?: return
        records.save(r.copy(tags = tags.map { it.trim().removePrefix("#") }.filter { it.isNotBlank() }.distinct()))
    }

    suspend fun markOpened(r: Record) {
        val d = runCatching { r.typed<LinkData>() }.getOrNull() ?: return
        if (!d.opened) records.save(r.withData(LinkData.serializer(), d.copy(opened = true)))
    }

    suspend fun delete(id: String) = records.moveToTrash(id)
}
