package com.lifora.core.ai

import android.content.Context
import android.util.LruCache
import com.lifora.core.model.records.LinkMeta
import com.lifora.core.model.records.LinkTools
import com.lifora.core.model.records.RecordJson
import java.io.File
import java.security.MessageDigest

/** Titles and pictures of links that were only copied, not saved: kept in the app's cache so each is read once. */
internal class LinkPreviews(context: Context) {
    private val dir = File(context.cacheDir, "link_previews")
    private val memory = LruCache<String, LinkMeta>(200)
    /** Links that said nothing: not asked again until Lifora is opened afresh. */
    private val silent = LruCache<String, Boolean>(200)

    private fun file(key: String) = File(dir, MessageDigest.getInstance("SHA-1").digest(key.toByteArray()).joinToString("") { "%02x".format(it) } + ".json")

    fun get(url: String): LinkMeta? {
        val key = LinkTools.normalize(url)
        return memory.get(key) ?: runCatching { RecordJson.decodeFromString(LinkMeta.serializer(), file(key).readText()) }.getOrNull()?.also { memory.put(key, it) }
    }

    fun put(url: String, meta: LinkMeta) {
        val key = LinkTools.normalize(url)
        // A video's own files are good for hours only: never kept.
        val m = meta.copy(stream = "", streamSmall = "")
        memory.put(key, m)
        runCatching {
            dir.mkdirs()
            file(key).writeText(RecordJson.encodeToString(LinkMeta.serializer(), m))
            dir.listFiles()?.takeIf { it.size > MAX }?.sortedBy { it.lastModified() }?.take(MAX / 4)?.forEach { it.delete() }
        }
    }

    fun isSilent(url: String): Boolean = silent.get(LinkTools.normalize(url)) == true
    fun silence(url: String) { silent.put(LinkTools.normalize(url), true) }

    private companion object { const val MAX = 200 }
}
