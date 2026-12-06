package com.lifora.core.scan

import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume

/**
 * English → Bangla on the phone (Google ML Kit). The language pack (about 30 MB) downloads once on Wi-Fi or data;
 * after that it works without the internet and nothing leaves the phone.
 */
@Singleton
class OfflineTranslator @Inject constructor() {
    private val en2bn by lazy {
        Translation.getClient(TranslatorOptions.Builder().setSourceLanguage(TranslateLanguage.ENGLISH).setTargetLanguage(TranslateLanguage.BENGALI).build())
    }

    /** Gets the Bangla pack ready; false when it could not be downloaded (offline the first time). */
    suspend fun prepare(): Boolean = suspendCancellableCoroutine { c ->
        en2bn.downloadModelIfNeeded(DownloadConditions.Builder().build())
            .addOnSuccessListener { c.resume(true) }
            .addOnFailureListener { c.resume(false) }
    }

    /** The text in Bangla, or null when the pack is not ready. Lines already in Bangla stay as they are. */
    suspend fun toBangla(text: String): String? {
        if (text.isBlank()) return text
        if (!prepare()) return null
        return text.lines().map { line ->
            if (line.isBlank() || line.any { it in 'ঀ'..'৿' }) line
            else suspendCancellableCoroutine { c -> en2bn.translate(line).addOnSuccessListener { c.resume(it) }.addOnFailureListener { c.resume(line) } }
        }.joinToString("\n")
    }
}
