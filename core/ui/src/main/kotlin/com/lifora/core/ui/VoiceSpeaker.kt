package com.lifora.core.ui

import android.content.Context
import android.speech.tts.TextToSpeech
import java.util.Locale

/**
 * Says a short confirmation aloud after a voice command ("যোগ হয়েছে: খরচ"), with the phone's own text-to-speech,
 * in Bangla when the text is Bangla. Silent when the phone has no voice for the language.
 */
object VoiceSpeaker {
    private var tts: TextToSpeech? = null
    private var ready = false
    private var waiting: String? = null

    fun say(context: Context, text: String) {
        if (text.isBlank()) return
        val t = tts
        if (t != null && ready) { speak(t, text); return }
        waiting = text
        if (t == null) {
            tts = TextToSpeech(context.applicationContext) { status ->
                ready = status == TextToSpeech.SUCCESS
                val w = waiting
                waiting = null
                val engine = tts
                if (ready && w != null && engine != null) speak(engine, w)
            }
        }
    }

    private fun speak(t: TextToSpeech, text: String) {
        val bangla = text.any { it in 'ঀ'..'৿' }
        val locale = if (bangla) Locale.forLanguageTag("bn-BD") else Locale.US
        val ok = runCatching { t.setLanguage(locale) }.getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED)
        if (ok == TextToSpeech.LANG_MISSING_DATA || ok == TextToSpeech.LANG_NOT_SUPPORTED) {
            // No Bangla voice on this phone: try plain Bangla before giving up.
            if (!bangla || runCatching { t.setLanguage(Locale.forLanguageTag("bn")) }.getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED) < 0) return
        }
        runCatching { t.speak(text, TextToSpeech.QUEUE_FLUSH, null, "lifora-voice") }
    }
}
