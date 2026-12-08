package com.lifora.core.ui

import android.content.Context
import android.content.Intent
import android.os.Build
import android.speech.RecognitionSupport
import android.speech.RecognitionSupportCallback
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.content.ContextCompat
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/** The phone's offline speech model for a language (Android 13+). */
enum class OfflineModel { INSTALLED, DOWNLOADING, CAN_DOWNLOAD, NOT_AVAILABLE, UNKNOWN }

object VoiceOffline {
    private fun intent(lang: String) = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE, VoiceLang.tag(lang))

    private fun matches(list: List<String>, lang: String): Boolean {
        val tag = VoiceLang.tag(lang).lowercase()
        val base = tag.substringBefore('-')
        return list.any { it.lowercase().replace('_', '-').let { l -> l == tag || l == base || l.startsWith("$base-") } }
    }

    private fun recognizer(c: Context): SpeechRecognizer? = runCatching {
        if (Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(c)) SpeechRecognizer.createOnDeviceSpeechRecognizer(c)
        else SpeechRecognizer.createSpeechRecognizer(c)
    }.getOrNull()

    /** Whether the offline model for [lang] ("bn"/"en") is on the phone, can be downloaded, or is not offered. Main thread. */
    suspend fun check(context: Context, lang: String): OfflineModel {
        if (Build.VERSION.SDK_INT < 33) return OfflineModel.UNKNOWN
        val r = recognizer(context) ?: return OfflineModel.UNKNOWN
        return try {
            withTimeoutOrNull(4_000) {
                suspendCancellableCoroutine { cont ->
                    r.checkRecognitionSupport(intent(lang), ContextCompat.getMainExecutor(context), object : RecognitionSupportCallback {
                        override fun onSupportResult(s: RecognitionSupport) {
                            val state = when {
                                matches(s.installedOnDeviceLanguages, lang) -> OfflineModel.INSTALLED
                                matches(s.pendingOnDeviceLanguages, lang) -> OfflineModel.DOWNLOADING
                                matches(s.supportedOnDeviceLanguages, lang) -> OfflineModel.CAN_DOWNLOAD
                                else -> OfflineModel.NOT_AVAILABLE
                            }
                            if (cont.isActive) cont.resume(state)
                        }
                        override fun onError(error: Int) { if (cont.isActive) cont.resume(OfflineModel.UNKNOWN) }
                    })
                }
            } ?: OfflineModel.UNKNOWN
        } catch (e: Exception) {
            OfflineModel.UNKNOWN
        } finally {
            runCatching { r.destroy() }
        }
    }

    /** Asks the phone to download the offline model for [lang] (it shows its own progress). Main thread. */
    fun download(context: Context, lang: String): Boolean {
        if (Build.VERSION.SDK_INT < 33) return false
        val r = recognizer(context) ?: return false
        val ok = runCatching { r.triggerModelDownload(intent(lang)); true }.getOrDefault(false)
        // Let the request reach the recognizer before letting go of it.
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ runCatching { r.destroy() } }, 5_000)
        return ok
    }
}
