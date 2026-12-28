package com.lifora.core.ui

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * The voice settings, kept on the phone: how listening sounds and feels, the floating microphones, offline listening,
 * and the corrections Lifora has learned from the user's own edits.
 */
object VoicePrefs {
    private fun prefs(c: Context): SharedPreferences = c.applicationContext.getSharedPreferences("voice", Context.MODE_PRIVATE)

    /** Start sound only once: Google's sound is muted when listening starts again after a pause. */
    fun quietRepeats(c: Context) = prefs(c).getBoolean("quiet_repeats", true)
    fun setQuietRepeats(c: Context, v: Boolean) = prefs(c).edit().putBoolean("quiet_repeats", v).apply()

    /** A light buzz when listening starts, at each sentence and at the end. */
    fun haptics(c: Context) = prefs(c).getBoolean("haptics", true)
    fun setHaptics(c: Context, v: Boolean) = prefs(c).edit().putBoolean("haptics", v).apply()

    /** Say aloud what was saved after a voice command ("ঠিক আছে, খরচ ২০০ টাকা"). */
    fun readBack(c: Context) = prefs(c).getBoolean("read_back", false)
    fun setReadBack(c: Context, v: Boolean) = prefs(c).edit().putBoolean("read_back", v).apply()

    /** What is said or typed is read by the AI by itself (when an AI account is set up); off = only with the button. */
    fun aiAuto(c: Context) = prefs(c).getBoolean("ai_auto", true)
    fun setAiAuto(c: Context, v: Boolean) = prefs(c).edit().putBoolean("ai_auto", v).apply()

    /** What the AI is sure of is saved by itself, with Undo and Edit afterwards; off = every card waits for a yes. */
    fun saveItself(c: Context) = prefs(c).getBoolean("save_itself", true)
    fun setSaveItself(c: Context, v: Boolean) = prefs(c).edit().putBoolean("save_itself", v).apply()

    /** The assistant's window begins to listen as soon as it opens. */
    fun listenAtOnce(c: Context) = prefs(c).getBoolean("listen_at_once", true)
    fun setListenAtOnce(c: Context, v: Boolean) = prefs(c).edit().putBoolean("listen_at_once", v).apply()

    /** Seconds of silence (in tenths) after which the assistant takes what was said as complete; 0 = only when told to. */
    val PAUSES = listOf(15, 20, 30, 50, 0)
    fun pause(c: Context) = prefs(c).getInt("pause_tenths", 20)
    fun setPause(c: Context, tenths: Int) = prefs(c).edit().putInt("pause_tenths", tenths).apply()

    /** Listen with the phone's own offline model when it has one for the language. */
    fun preferOffline(c: Context) = prefs(c).getBoolean("offline", false)
    fun setPreferOffline(c: Context, v: Boolean) = prefs(c).edit().putBoolean("offline", v).apply()

    /** Record speech and let the AI (your Voice route) turn it into text — far better for mixed Bangla+English. */
    fun cloudTranscribe(c: Context) = prefs(c).getBoolean("cloud_stt", false)
    fun setCloudTranscribe(c: Context, v: Boolean) = prefs(c).edit().putBoolean("cloud_stt", v).apply()

    /** Android 14+: hear Bangla and English mixed in one sentence ("Auto" in the language switch). */
    fun autoLanguage(c: Context) = prefs(c).getBoolean("auto_lang", false)
    fun setAutoLanguage(c: Context, v: Boolean) = prefs(c).edit().putBoolean("auto_lang", v).apply()

    private val _floatingMic = MutableStateFlow<Boolean?>(null)
    /** The floating microphone on the main screens (on unless the user turned it off). */
    fun floatingMic(c: Context): StateFlow<Boolean?> {
        if (_floatingMic.value == null) _floatingMic.value = prefs(c).getBoolean("floating_mic", true)
        return _floatingMic
    }
    fun setFloatingMic(c: Context, v: Boolean) {
        prefs(c).edit().putBoolean("floating_mic", v).apply()
        _floatingMic.value = v
    }

    /** Where the floating microphone was left: side (0 left, 1 right) and height (0..1 of the screen). */
    fun micSpot(c: Context): Pair<Float, Float> = prefs(c).let { it.getFloat("mic_side", 1f) to it.getFloat("mic_y", 0.62f) }
    fun setMicSpot(c: Context, side: Float, y: Float) = prefs(c).edit().putFloat("mic_side", side).putFloat("mic_y", y).apply()

    /** The bubble over other apps (needs "Display over other apps"). */
    fun bubble(c: Context) = prefs(c).getBoolean("bubble", false)
    fun setBubble(c: Context, v: Boolean) {
        prefs(c).edit().putBoolean("bubble", v).apply()
        bubbleSwitch?.invoke(c.applicationContext, v)
    }

    /** Set by the app: starts or stops the bubble service (the service lives in the app module). */
    @Volatile var bubbleSwitch: ((Context, Boolean) -> Unit)? = null

    /**
     * Whether the phone's recognizer keeps one long listening session (Android 13+): "yes", "no" or "" (not known yet).
     * Learned the first time; when "no", listening restarts after each pause, with the start sound muted.
     */
    internal fun segmented(c: Context): String = prefs(c).getString("segmented", "").orEmpty()
    internal fun setSegmented(c: Context, v: String) { if (segmented(c) != v) prefs(c).edit().putString("segmented", v).apply() }

    // ---- Learned corrections: "heard → kept" word swaps, used by themselves once seen twice. ----

    private const val LEARN_KEY = "learned"
    private const val LEARN_AFTER = 2
    private const val LEARN_MAX = 200
    @Volatile private var rulesCache: Map<String, String>? = null

    private fun learned(c: Context): MutableMap<Pair<String, String>, Int> =
        prefs(c).getString(LEARN_KEY, "").orEmpty().lines().mapNotNull { l ->
            val p = l.split('\t')
            if (p.size == 3) (p[0] to p[1]) to (p[2].toIntOrNull() ?: 1) else null
        }.toMap(LinkedHashMap())

    /** Remembers the swaps the user made by hand; each is applied by itself from the second time on. */
    fun learn(c: Context, swaps: List<Pair<String, String>>) {
        if (swaps.isEmpty()) return
        val m = learned(c)
        swaps.forEach { s -> m[s] = (m[s] ?: 0) + 1 }
        val kept = m.entries.toList().takeLast(LEARN_MAX)
        prefs(c).edit().putString(LEARN_KEY, kept.joinToString("\n") { "${it.key.first}\t${it.key.second}\t${it.value}" }).apply()
        rulesCache = null
    }

    /** The corrections in use (heard word → the user's word). */
    fun rules(c: Context): Map<String, String> = rulesCache ?: learned(c).filterValues { it >= LEARN_AFTER }.keys.toMap().also { rulesCache = it }

    fun learnedCount(c: Context): Int = rules(c).size

    fun forgetLearned(c: Context) {
        prefs(c).edit().remove(LEARN_KEY).apply()
        rulesCache = null
    }
}

/**
 * Names and words Lifora knows (people, categories, bazar items), so the recognizer leans towards them on
 * Android 13+. Filled by the app as they change.
 */
object VoiceVocabulary {
    @Volatile var words: List<String> = emptyList()
}
