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
    @dagger.hilt.android.qualifiers.ApplicationContext private val context: android.content.Context,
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
     * the sheet does not stop it. The same link again (any form of it: youtu.be or watch?v=, with or without utm_…)
     * is not kept twice: the one already saved comes back to the top. A site rule puts it in its folder.
     */
    suspend fun save(url: String, hint: String = ""): String = saveWithStatus(url, hint).first

    /** [save], also saying whether the link was already there (true = "saved again"). */
    suspend fun saveWithStatus(url: String, hint: String = ""): Pair<String, Boolean> {
        val key = LinkTools.normalize(url)
        val now = System.currentTimeMillis()
        records.observeKind(RecordKind.LINK).first().firstOrNull { r ->
            runCatching { r.typed<LinkData>() }.getOrNull()?.let { it.key == key || it.url == url || LinkTools.normalize(it.url) == key } == true
        }?.let { r ->
            val d = r.typed<LinkData>()
            records.save(r.withData(LinkData.serializer(), d.copy(key = key, addedAt = now)))
            return r.id to true
        }
        val data = LinkData(url, LinkTools.siteName(url), LinkTools.isVideo(url), key = key, addedAt = now)
        val folder = LinkTools.folderFor(url, rules())
        val id = records.save(Record("", RecordKind.LINK, title = hint.ifBlank { LinkTools.siteName(url) }.take(200), parentId = folder).withData(LinkData.serializer(), data))
        appScope.launch { runCatching { fill(id) } }
        return id to false
    }

    /** Every link in [text] (pasted together, or a bookmarks file's), each saved once. Returns how many were new. */
    suspend fun saveAll(links: List<Pair<String, String>>): Int = links.count { (u, t) -> !saveWithStatus(u, t).second }

    /** Links saved before keys existed get theirs (once, when Links opens). */
    suspend fun ensureKeys() {
        records.observeKind(RecordKind.LINK).first().forEach { r ->
            val d = runCatching { r.typed<LinkData>() }.getOrNull() ?: return@forEach
            if (d.key.isEmpty()) records.save(r.withData(LinkData.serializer(), d.copy(key = LinkTools.normalize(d.url))))
        }
    }

    // ---------------------------------------------------------------- folders and rules

    val folders: Flow<List<Record>> = records.observeKind(RecordKind.LINK_FOLDER)

    suspend fun saveFolder(id: String, title: String, icon: String, color: Long, parentId: String? = null): String {
        val base = id.takeIf { it.isNotEmpty() }?.let { records.get(it) } ?: Record("", RecordKind.LINK_FOLDER)
        return records.save(base.copy(title = title.trim().take(60), parentId = parentId).withData(com.lifora.core.model.records.LinkFolderData.serializer(), com.lifora.core.model.records.LinkFolderData(icon.ifBlank { "📁" }, color)))
    }

    /** Removes a folder: its links stay (outside any folder), its rules go. */
    suspend fun deleteFolder(id: String) {
        records.observeKind(RecordKind.LINK).first().filter { it.parentId == id }.forEach { records.save(it.copy(parentId = null)) }
        setRules(rules().filter { it.folderId != id })
        records.moveToTrash(id)
    }

    suspend fun move(ids: Collection<String>, folderId: String?) = ids.forEach { id -> records.get(id)?.let { records.save(it.copy(parentId = folderId)) } }

    private val rulePrefs = context.getSharedPreferences("link_rules", android.content.Context.MODE_PRIVATE)

    fun rules(): List<com.lifora.core.model.records.LinkRule> = runCatching {
        json.decodeFromString(kotlinx.serialization.builtins.ListSerializer(com.lifora.core.model.records.LinkRule.serializer()), rulePrefs.getString("rules", "[]") ?: "[]")
    }.getOrDefault(emptyList())

    private fun setRules(l: List<com.lifora.core.model.records.LinkRule>) =
        rulePrefs.edit().putString("rules", json.encodeToString(kotlinx.serialization.builtins.ListSerializer(com.lifora.core.model.records.LinkRule.serializer()), l)).apply()

    /** "Links from this site always go to this folder" (and the links of that site already saved move there). */
    suspend fun alwaysTo(host: String, folderId: String) {
        val h = host.lowercase().removePrefix("www.")
        setRules(rules().filter { it.host != h } + com.lifora.core.model.records.LinkRule(h, folderId))
        records.observeKind(RecordKind.LINK).first().filter { LinkTools.host(runCatching { it.typed<LinkData>().url }.getOrDefault("")).lowercase().let { x -> x == h || x.endsWith(".$h") } }
            .forEach { records.save(it.copy(parentId = folderId)) }
    }

    // ---------------------------------------------------------------- playing

    /** Where the video is now: kept, so it goes on from there next time. At 90% it counts as watched (+1 part). */
    suspend fun played(id: String, positionSec: Long, durationSec: Long) {
        val r = records.get(id) ?: return
        val d = runCatching { r.typed<LinkData>() }.getOrNull() ?: return
        val done = durationSec > 0 && positionSec >= durationSec * 9 / 10
        val next = d.copy(
            positionSec = if (done) 0 else positionSec, lastPlayedAt = System.currentTimeMillis(),
            seconds = if (durationSec > 0) durationSec else d.seconds, opened = true,
            watched = d.watched || (done && d.parts == 0),
            partsDone = if (done && d.parts > 0 && !d.watched) (d.partsDone + 1).coerceAtMost(d.parts) else d.partsDone,
        )
        if (next != d) records.save(r.withData(LinkData.serializer(), next))
    }

    suspend fun setPinned(id: String, on: Boolean) = update(id) { it.copy(pinned = on) }

    // ---------------------------------------------------------------- watch queue

    /** The watch-later list in queue order (set order first, then when added). */
    suspend fun queue(): List<Record> = records.observeKind(RecordKind.LINK).first().mapNotNull { r ->
        runCatching { r.typed<LinkData>() }.getOrNull()?.takeIf { it.later && !it.watched }?.let { r to it }
    }.sortedWith(compareBy<Pair<Record, LinkData>> { if (it.second.queue > 0) it.second.queue else Int.MAX_VALUE }.thenBy { maxOf(it.first.createdAt, it.second.addedAt) }).map { it.first }

    /** Puts the queue in [ids]' order. */
    suspend fun setQueue(ids: List<String>) = ids.forEachIndexed { i, id -> update(id) { it.copy(queue = i + 1) } }

    /** The link after [id] in the queue (or the first one), or null. */
    suspend fun nextInQueue(id: String): String? {
        val q = queue().map { it.id }
        val i = q.indexOf(id)
        return if (i < 0) q.firstOrNull() else q.getOrNull(i + 1)
    }

    // ---------------------------------------------------------------- reading

    /** The page's readable text, read once and kept (at most 20 KB) so it can be read offline. */
    suspend fun reader(id: String): String? {
        val r = records.get(id) ?: return null
        val d = runCatching { r.typed<LinkData>() }.getOrNull() ?: return null
        if (d.readerText.isNotBlank()) return d.readerText
        val text = withContext(Dispatchers.IO) { runCatching { get(d.url) }.getOrNull()?.let { LinkTools.readable(it) } }?.takeIf { it.length > 40 } ?: return null
        records.save(r.withData(LinkData.serializer(), d.copy(readerText = text.take(20_000))))
        return text
    }
    suspend fun setRating(id: String, stars: Int) = update(id) { it.copy(rating = stars.coerceIn(0, 5)) }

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

    /**
     * Asks your AI which of your folders fits a link (from its title, site and description). Returns the folder's id,
     * or null when none fits, there are no folders, or no AI is set up. Only names and the link's own details are sent.
     */
    suspend fun suggestFolder(id: String): String? {
        val r = records.get(id) ?: return null
        val d = runCatching { r.typed<LinkData>() }.getOrNull() ?: return null
        val folders = folders.first()
        if (folders.isEmpty()) return null
        val list = folders.mapIndexed { i, f -> "${i + 1}. ${f.title}" }.joinToString("\n")
        val system = """
            You sort saved links into the user's folders. Reply with only the number of the best folder, or 0 if none fits.
        """.trimIndent()
        val reply = runCatching { assistant.complete(system, "Folders:\n$list\n\nLink: ${d.url}\nSite: ${d.site}\nTitle: ${r.title}\nAbout: ${r.body.take(300)}") }.getOrNull() ?: return null
        val n = Regex("\\d+").find(reply)?.value?.toIntOrNull() ?: return null
        return folders.getOrNull(n - 1)?.id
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
