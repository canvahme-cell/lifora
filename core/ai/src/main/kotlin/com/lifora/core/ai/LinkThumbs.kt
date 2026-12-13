package com.lifora.core.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/**
 * A link's picture (the page's og:image, a video's thumbnail): fetched once, made small, kept on disk (app cache)
 * and in memory, so the Links list shows pictures without the network after the first time.
 */
object LinkThumbs {
    private val http = OkHttpClient.Builder().connectTimeout(8, TimeUnit.SECONDS).readTimeout(12, TimeUnit.SECONDS).build()
    private val memory = object : LruCache<String, Bitmap>(12 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }

    /** A YouTube video's own thumbnail when the page gave none. */
    fun fallback(url: String): String? = com.lifora.core.model.records.LinkTools.normalize(url).takeIf { it.startsWith("youtube.com/watch?v=") }
        ?.substringAfter("v=")?.let { "https://i.ytimg.com/vi/$it/hqdefault.jpg" }

    suspend fun load(context: Context, imageUrl: String, maxPx: Int = 360): Bitmap? {
        if (!imageUrl.startsWith("http")) return null
        memory.get(imageUrl)?.let { return it }
        return withContext(Dispatchers.IO) {
            val dir = File(context.cacheDir, "link_thumbs").apply { mkdirs() }
            val file = File(dir, MessageDigest.getInstance("SHA-1").digest(imageUrl.toByteArray()).joinToString("") { "%02x".format(it) } + ".img")
            val bytes = if (file.exists()) file.readBytes() else runCatching {
                http.newCall(Request.Builder().url(imageUrl).header("User-Agent", "Mozilla/5.0 (Android) Lifora").build()).execute().use { r ->
                    if (!r.isSuccessful) null else r.body?.bytes()?.takeIf { it.size in 1..4_000_000 }
                }
            }.getOrNull()?.also { b -> runCatching { file.writeBytes(b) } }
            bytes?.let { decode(it, maxPx) }?.also { memory.put(imageUrl, it) }
        }
    }

    private fun decode(bytes: ByteArray, maxPx: Int): Bitmap? = runCatching {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
        var sample = 1
        while (o.outWidth / (sample * 2) >= maxPx && o.outHeight / (sample * 2) >= maxPx / 2) sample *= 2
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
    }.getOrNull()
}
