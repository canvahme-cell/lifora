package com.lifora.core.scan

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.lifora.core.ai.AssistantRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume

/**
 * Reads photos. On-phone text recognition (ML Kit, Latin script, works offline) for searchable photos; for receipts
 * and Bangla text the user's AI reads the photo when a key is set, otherwise the on-phone text is parsed.
 */
@Singleton
class ScanEngine @Inject constructor(private val ai: AssistantRepository) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    /** Smaller JPEG (longest side [max] px) so uploads are quick and cheap. */
    fun shrink(bytes: ByteArray, max: Int = 1600): ByteArray {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        var sample = 1
        while (maxOf(opts.outWidth, opts.outHeight) / sample > max * 2) sample *= 2
        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return bytes
        val scale = max.toFloat() / maxOf(bmp.width, bmp.height)
        val out = if (scale < 1f) Bitmap.createScaledBitmap(bmp, (bmp.width * scale).toInt(), (bmp.height * scale).toInt(), true) else bmp
        return ByteArrayOutputStream().use { out.compress(Bitmap.CompressFormat.JPEG, 85, it); it.toByteArray() }
    }

    /** On-phone text recognition. Empty when nothing was found or the image could not be read. */
    suspend fun readText(bytes: ByteArray): String = withContext(Dispatchers.Default) {
        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return@withContext ""
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        try {
            suspendCancellableCoroutine { cont ->
                recognizer.process(InputImage.fromBitmap(bmp, 0))
                    .addOnSuccessListener { cont.resume(it.text) }
                    .addOnFailureListener { cont.resume("") }
            }
        } finally {
            recognizer.close()
        }
    }

    @Serializable
    private data class AiItem(val name: String = "", val quantity: Double? = null, val unit: String = "", val total: Double = 0.0)

    @Serializable
    private data class AiReceipt(val shop: String = "", val date: String? = null, val total: Double? = null, val items: List<AiItem> = emptyList())

    /** All text in a photo (Bangla or English) with a one-line summary, read by the AI. Throws when no AI is set up. */
    suspend fun describe(photo: ByteArray): String = ai.vision(
        "You read photos for a personal notes app in Bangladesh. Copy the text in the photo exactly as written (Bangla or English). " +
            "If it is a bill, receipt or SMS, keep amounts and dates. If there is no text, describe the photo in one short sentence. Reply with plain text only.",
        "Read this photo.",
        photo,
    )

    /** Reads a receipt: AI first when available (Bangla too), else on-phone text + rules. */
    /**
     * Text from a photo. The phone's own reader handles printed English; for Bangla and handwriting (which it cannot
     * read) the photo AI is used when set up. Returns the text and whether the AI read it.
     */
    suspend fun readAnyText(photo: ByteArray): Pair<String, Boolean> {
        val jpeg = withContext(Dispatchers.Default) { shrink(photo) }
        if (runCatching { ai.ready() }.getOrDefault(false)) {
            runCatching {
                val t = ai.vision(
                    "You copy the text in a photo exactly, including Bangla and handwriting. Reply with the text only, keeping line breaks. No comments.",
                    "Copy all the text in this photo.", jpeg,
                ).trim()
                if (t.isNotBlank()) return t to true
            }
        }
        return readText(jpeg) to false
    }

    suspend fun readReceipt(photo: ByteArray): Receipt {
        val jpeg = withContext(Dispatchers.Default) { shrink(photo) }
        if (runCatching { ai.ready() }.getOrDefault(false)) {
            runCatching {
                val reply = ai.vision(
                    "You read shop receipts and bills from Bangladesh (Bangla or English). Reply with JSON only.",
                    """Read this receipt. Reply with one JSON object: {"shop": "...", "date": "yyyy-mm-dd" or null, "total": number (amount paid, BDT), "items": [{"name": "...", "quantity": number or null, "unit": "kg|g|L|ml|piece|dozen or empty", "total": number}]}. Keep item names as printed (Bangla stays Bangla). Convert Bangla digits.""",
                    jpeg,
                )
                val s = reply.indexOf('{')
                val e = reply.lastIndexOf('}')
                val r = json.decodeFromString(AiReceipt.serializer(), reply.substring(s, e + 1))
                return Receipt(
                    r.shop, r.date?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
                    r.total?.let { (it * 100).toLong() },
                    r.items.filter { it.name.isNotBlank() && it.total > 0 }.map { ReceiptItem(it.name, it.quantity, it.unit, (it.total * 100).toLong()) },
                    "ai",
                )
            }
        }
        return ReceiptParser.parse(readText(jpeg))
    }
}
