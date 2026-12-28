package com.lifora.core.ui

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.lifora.core.model.smart.SpokenNumbers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import com.lifora.core.model.smart.VoiceLearning

/** Where listening is. */
enum class VoicePhase {
    /** Not started yet, or the microphone is being prepared. */
    STARTING,
    /** Ready and waiting for words. */
    LISTENING,
    /** Words are coming in right now. */
    HEARING,
    /** Listening stopped (Stop, Use, a minute of silence, or editing the text). */
    STOPPED,
    /** Cloud transcription: the recording is with the AI, its words are on the way. */
    WRITING,
    /** Something went wrong; [VoiceEngine.error] says what. */
    ERROR,
}

/** One sentence heard between pauses, with the recognizer's other guesses for it. */
data class VoiceSegment(val text: String, val alternatives: List<String> = emptyList())

/**
 * Listening with the phone's speech recognizer, for every microphone in Lifora.
 *
 * - **One start sound.** On Android 13+ the recognizer is asked for one long session that sends each sentence as it
 *   ends, so it never restarts (and never beeps) at a pause. Phones that can't do that restart after each pause, with
 *   the start sound muted for that moment ([VoicePrefs.quietRepeats]); the user's music is never muted.
 * - Spoken numbers become digits and the user's learned corrections are applied as each sentence arrives.
 * - Up to three guesses per sentence, so a wrong word can be swapped with one tap.
 * - Leans towards the user's own names and words (Android 13+), hears Bangla and English mixed (Android 14+, "auto"),
 *   and uses the phone's offline model when the user prefers it.
 *
 * With Settings → Voice → Cloud transcription on ([CloudSpeech]), the speech is recorded instead and the user's AI
 * writes it down when listening stops ([cloud]); the words then arrive all at once.
 *
 * All callbacks run on the main thread; the state is Compose state, so the UI follows it directly.
 */
class VoiceEngine(context: Context) {
    private val ctx = context.applicationContext
    private val main = Handler(Looper.getMainLooper())

    var phase by mutableStateOf(VoicePhase.STARTING); private set
    /** The sentences heard so far (each can be undone or swapped for another guess). */
    val segments = mutableStateListOf<VoiceSegment>()
    /** Words of the sentence being spoken now (not final yet). */
    var partial by mutableStateOf(""); private set
    /** Loudness now, 0..1. */
    var level by mutableFloatStateOf(0f); private set
    /** The last few loudness values, oldest first, for the wave. */
    val levels = mutableStateListOf<Float>().apply { repeat(WAVE_BARS) { add(0f) } }
    /** A string resource when something went wrong, or the reason listening stopped by itself. */
    var error by mutableStateOf<Int?>(null); private set
    /** "bn", "en" or "auto" (Android 14+: both, in one sentence). */
    var lang by mutableStateOf(VoiceLang.effective(ctx).let { if (it != "en" && VoicePrefs.autoLanguage(ctx) && autoLanguageAvailable) "auto" else it }); private set
    /** The language the recognizer says it heard ("auto" only). */
    var detected by mutableStateOf<String?>(null); private set
    /** Listening with the phone's offline model. */
    var offline by mutableStateOf(false); private set
    /** This listening is recorded for the AI instead of heard by the phone's recognizer. */
    var cloud by mutableStateOf(CloudSpeech.on(ctx)); private set
    /** A recording the AI could not write down (no internet, busy): [retry] sends it again. */
    private var unsent by mutableStateOf<ByteArray?>(null)
    val canRetry: Boolean get() = unsent != null && phase != VoicePhase.WRITING && !active
    /** When this listening began (for the timer), and when words were last heard (for the one-minute stop). */
    var startedAt by mutableLongStateOf(0L); private set
    var lastHeard by mutableLongStateOf(0L); private set

    /** All that was heard, as one text. */
    val text: String get() = segments.joinToString(" ") { it.text }.trim()
    /** [text] with the words still coming. */
    val live: String get() = listOf(text, partial).filter { it.isNotBlank() }.joinToString(" ")
    val active: Boolean get() = phase == VoicePhase.LISTENING || phase == VoicePhase.HEARING || phase == VoicePhase.STARTING

    private var recognizer: SpeechRecognizer? = null
    private var keepOn = false
    private var restarts = 0
    private var gotReady = false
    /** This listening round asked for one long segmented session. */
    private var segmentedRound = false
    /** Segmented sessions failed at the start on this phone in this session: use restarts instead. */
    private var segmentedOff = false
    private val muter = EarconMuter(ctx)
    private var released = false

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val recorder = AudioRecorder(ctx)
    private val gate = SpeechGate()
    private var waiting: Job? = null

    val available: Boolean get() = canListen(ctx)

    /** Starts (or goes on) listening. Words heard are added after the ones before. */
    fun start() {
        if (released || recorder.recording || phase == VoicePhase.WRITING) return
        if (CloudSpeech.undecided(ctx)) {
            // The app was only just opened (e.g. from the bubble): a moment to learn whether an AI account is set up.
            keepOn = true
            phase = VoicePhase.STARTING
            waiting?.cancel()
            waiting = scope.launch {
                withTimeoutOrNull(1_500) { CloudSpeech.ready.first { it != null } }
                if (keepOn && !released) begin()
            }
        } else {
            begin()
        }
    }

    private fun begin() {
        cloud = CloudSpeech.on(ctx)
        if (cloud) { record(); return }
        // Already listening (e.g. a new language): end that session first.
        if (active) runCatching { recognizer?.cancel() }
        keepOn = true
        error = null
        restarts = 0
        val now = SystemClock.elapsedRealtime()
        if (startedAt == 0L || phase == VoicePhase.STOPPED || phase == VoicePhase.ERROR) startedAt = now
        lastHeard = now
        heardNow = false
        main.removeCallbacks(quiet)
        if (stopAfterMs > 0) main.postDelayed(quiet, 200)
        listen()
    }

    /** Stops listening; the sentence being spoken is still finished and added. */
    fun stop() {
        keepOn = false
        if (cloud) { finishRecording(); return }
        if (phase == VoicePhase.LISTENING || phase == VoicePhase.HEARING || phase == VoicePhase.STARTING) {
            runCatching { recognizer?.stopListening() }
            // If the recognizer sends nothing more, end here anyway (keeping the words still on screen).
            main.postDelayed(finishStop, 1_800)
        }
    }

    private val finishStop = Runnable {
        if (phase != VoicePhase.STOPPED && phase != VoicePhase.ERROR) {
            commitPartial()
            runCatching { recognizer?.cancel() }
            settle(VoicePhase.STOPPED)
        }
    }

    /** Stops at once (to edit the text): the words still coming are kept as they are. */
    fun pause() {
        keepOn = false
        if (cloud) { finishRecording(); return }
        main.removeCallbacks(restart)
        main.removeCallbacks(finishStop)
        runCatching { recognizer?.cancel() }
        commitPartial()
        if (phase != VoicePhase.ERROR) settle(VoicePhase.STOPPED)
    }

    /** Ends listening and forgets what was said. */
    fun abandon() {
        keepOn = false
        waiting?.cancel()
        main.removeCallbacks(meter)
        main.removeCallbacks(restart)
        main.removeCallbacks(finishStop)
        recorder.cancel()
        runCatching { recognizer?.cancel() }
        clear()
        error = null
        phase = VoicePhase.STOPPED
        level = 0f
        muter.restore()
    }

    /** Switches language ("bn", "en" or "auto") and listens again. */
    fun switchLanguage(l: String) {
        if (l == lang) return
        lang = l
        detected = null
        if (l == "auto") VoicePrefs.setAutoLanguage(ctx, true) else {
            VoicePrefs.setAutoLanguage(ctx, false)
            VoiceLang.set(ctx, l)
        }
        start()
    }

    /**
     * Changes who listens, the user's AI or the phone, and goes on listening. Remembered for every microphone. Words
     * already said are kept: the phone's stay as they are, and a recording is written down by the AI first.
     */
    fun switchListener(ai: Boolean) {
        if (ai == cloud || phase == VoicePhase.WRITING) return
        VoicePrefs.setCloudTranscribe(ctx, ai)
        if (recorder.recording) {
            main.removeCallbacks(meter)
            if (gate.spoke) {
                startAfterWriting = true
                finishRecording()
                return
            }
            recorder.cancel()
        } else if (!cloud) {
            main.removeCallbacks(restart)
            main.removeCallbacks(finishStop)
            runCatching { recognizer?.cancel() }
            commitPartial()
            // Let go of the microphone completely, or the recording may be silent.
            runCatching { recognizer?.destroy() }
            recognizer = null
            muter.restore()
        }
        phase = VoicePhase.STOPPED
        start()
    }

    /** After this much silence (once something was said) listening ends by itself; 0 = only when told to. */
    var stopAfterMs = 0L
    /** Listening ended ([VoicePhase.STOPPED] or [VoicePhase.ERROR]) and [text] is complete. */
    var onEnd: ((VoicePhase) -> Unit)? = null
    /** Words have come since listening began (the phone's recognizer). */
    private var heardNow = false

    /** The phone's recognizer has no end of its own here: this watches for the silence. */
    private val quiet: Runnable = object : Runnable {
        override fun run() {
            if (!keepOn || cloud || stopAfterMs <= 0) return
            val silent = SystemClock.elapsedRealtime() - lastHeard
            // Still marked as speaking: some recognizers show no words for a while, so wait longer.
            if (heardNow && silent > stopAfterMs * (if (phase == VoicePhase.HEARING) 2 else 1)) {
                if (partial.isBlank()) pause() else stop()
            } else main.postDelayed(this, 200)
        }
    }

    /** The user switched to the phone while recording: listen on once the recording is written down. */
    private var startAfterWriting = false

    /** The text after editing by hand: it becomes one sentence. */
    fun setText(t: String) {
        segments.clear()
        if (t.isNotBlank()) segments.add(VoiceSegment(t))
        partial = ""
    }

    fun removeLast() { if (segments.isNotEmpty()) segments.removeAt(segments.lastIndex) }

    /** Swaps the last sentence for another of the recognizer's guesses. */
    fun useAlternative(alt: String) {
        val i = segments.lastIndex
        if (i < 0) return
        val s = segments[i]
        segments[i] = VoiceSegment(alt, (listOf(s.text) + s.alternatives).filter { it != alt })
    }

    fun clear() { segments.clear(); partial = ""; unsent = null }

    /** Lets go of the phone's recognizer until the next start (the engine stays usable). */
    fun dropRecognizer() {
        if (active) return
        runCatching { recognizer?.destroy() }
        recognizer = null
    }

    fun release() {
        released = true
        keepOn = false
        scope.cancel()
        recorder.cancel()
        main.removeCallbacksAndMessages(null)
        runCatching { recognizer?.cancel() }
        runCatching { recognizer?.destroy() }
        recognizer = null
        muter.restore()
    }

    // ---- Cloud transcription ----

    private fun record() {
        runCatching { recognizer?.cancel() }
        keepOn = true
        error = null
        unsent = null
        gate.reset()
        val now = SystemClock.elapsedRealtime()
        startedAt = now
        lastHeard = now
        if (!recorder.start()) { fail(R.string.voice_err_record); return }
        phase = VoicePhase.LISTENING
        main.postDelayed(meter, METER_MS)
    }

    /** Follows the loudness while recording: moves the wave, and stops after a minute of silence or a very long take. */
    private val meter: Runnable = object : Runnable {
        override fun run() {
            if (!recorder.recording) return
            val now = SystemClock.elapsedRealtime()
            val amp = recorder.amplitude()
            pushLevel(kotlin.math.sqrt(amp / 32_767f).coerceIn(0f, 1f))
            gate.hear(amp)
            if (gate.goesOn(amp)) {
                lastHeard = now
                phase = VoicePhase.HEARING
            } else if (phase == VoicePhase.HEARING && now - lastHeard > 600) {
                phase = VoicePhase.LISTENING
            }
            when {
                stopAfterMs > 0 && gate.spoke && now - lastHeard > stopAfterMs -> finishRecording()
                now - lastHeard > IDLE_LIMIT_MS -> finishRecording(idle = true)
                now - startedAt > MAX_RECORDING_MS -> finishRecording()
                else -> main.postDelayed(this, METER_MS)
            }
        }
    }

    private fun finishRecording(idle: Boolean = false) {
        // Stopped before the microphone was ready.
        if (!recorder.recording) { if (phase == VoicePhase.STARTING) { waiting?.cancel(); settle(VoicePhase.STOPPED) }; return }
        keepOn = false
        main.removeCallbacks(meter)
        val audio = recorder.stop()
        if (audio == null || !gate.spoke) {
            error = if (idle) R.string.voice_idle_stop else R.string.voice_err_nothing
            settle(VoicePhase.STOPPED)
        } else {
            write(audio)
        }
    }

    /** Sends the recording that failed once more. */
    fun retry() { if (canRetry) unsent?.let(::write) }

    private fun write(audio: ByteArray) {
        error = null
        settle(VoicePhase.WRITING)
        val language = when (lang) { "en" -> "English"; "auto" -> "Bangla and English"; else -> "Bangla" }
        scope.launch {
            try {
                val words = (CloudSpeech.writer ?: throw CloudSpeech.Failure(CloudSpeech.Problem.KEY))(audio, recorder.mimeType, language).trim()
                unsent = null
                if (words.isBlank()) error = R.string.voice_err_nothing else segments.add(VoiceSegment(clean(words)))
                settle(VoicePhase.STOPPED)
                if (startAfterWriting) { startAfterWriting = false; start() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                unsent = audio
                startAfterWriting = false
                error = when ((e as? CloudSpeech.Failure)?.problem) {
                    CloudSpeech.Problem.NETWORK -> R.string.voice_ai_network
                    CloudSpeech.Problem.BUSY -> R.string.voice_ai_busy
                    CloudSpeech.Problem.KEY -> R.string.voice_ai_key
                    else -> R.string.voice_ai_failed
                }
                settle(VoicePhase.ERROR)
            }
        }
    }

    private fun pushLevel(v: Float) {
        level = level * 0.4f + v * 0.6f
        if (levels.size >= WAVE_BARS) levels.removeAt(0)
        levels.add(level)
    }

    // ---- Listening ----

    private fun recognizerFor(): SpeechRecognizer? {
        recognizer?.let { return it }
        val wantOffline = VoicePrefs.preferOffline(ctx) && Build.VERSION.SDK_INT >= 31 && !offlineFailed &&
            runCatching { SpeechRecognizer.isOnDeviceRecognitionAvailable(ctx) }.getOrDefault(false)
        val r = runCatching {
            if (wantOffline && Build.VERSION.SDK_INT >= 31) SpeechRecognizer.createOnDeviceSpeechRecognizer(ctx) else SpeechRecognizer.createSpeechRecognizer(ctx)
        }.getOrNull() ?: return null
        offline = wantOffline
        r.setRecognitionListener(listener)
        recognizer = r
        return r
    }

    /** The offline model could not listen in this language: the normal recognizer is used from now on. */
    private var offlineFailed = false

    private fun listen() {
        main.removeCallbacks(restart)
        main.removeCallbacks(finishStop)
        val r = recognizerFor() ?: run { fail(R.string.voice_err_other); return }
        // (No cancel() here: the last session has ended, and cancelling an ended one makes some phones report an error.)
        partial = ""
        gotReady = false
        phase = VoicePhase.STARTING
        // A restart after a pause (not the first start): mute the start sound for this moment.
        if (restarts > 0 && VoicePrefs.quietRepeats(ctx)) muter.mute()
        segmentedRound = Build.VERSION.SDK_INT >= 33 && !segmentedOff && VoicePrefs.segmented(ctx) != "no"
        runCatching { r.startListening(intent()) }.onFailure { muter.restore(); fail(R.string.voice_err_other) }
    }

    private fun intent(): Intent {
        val tag = VoiceLang.tag(if (lang == "auto") "bn" else lang)
        return Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, tag)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, tag)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, ctx.packageName)
            if (offline) putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            if (Build.VERSION.SDK_INT >= 33) {
                if (segmentedRound) {
                    // One long session: sentences arrive one by one; it ends only after a long silence.
                    putExtra(RecognizerIntent.EXTRA_SEGMENTED_SESSION, RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS)
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, SESSION_SILENCE_MS)
                } else {
                    // People pause while thinking: wait a little longer before deciding the sentence is over.
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 2000L)
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1500L)
                }
                val words = VoiceVocabulary.words.filter { it.isNotBlank() }.distinct().take(100)
                if (words.isNotEmpty()) putExtra(RecognizerIntent.EXTRA_BIASING_STRINGS, ArrayList(words))
            } else {
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 2000L)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1500L)
            }
            if (lang == "auto" && Build.VERSION.SDK_INT >= 34) {
                val both = arrayListOf("bn-BD", "en-US")
                putExtra(RecognizerIntent.EXTRA_ENABLE_LANGUAGE_DETECTION, true)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_DETECTION_ALLOWED_LANGUAGES, both)
                putExtra(RecognizerIntent.EXTRA_ENABLE_LANGUAGE_SWITCH, RecognizerIntent.LANGUAGE_SWITCH_BALANCED)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_SWITCH_ALLOWED_LANGUAGES, both)
            }
        }
    }

    private val restart = Runnable { if (keepOn && !released) { restarts++; listen() } }

    /** After a pause or a finished session: listen again, unless stopped or a minute passed with nothing said. */
    private fun next(delay: Long = RESTART_DELAY_MS) {
        if (!keepOn) { settle(VoicePhase.STOPPED); return }
        if (SystemClock.elapsedRealtime() - lastHeard > IDLE_LIMIT_MS) {
            keepOn = false
            error = R.string.voice_idle_stop
            settle(VoicePhase.STOPPED)
            return
        }
        main.removeCallbacks(restart)
        main.postDelayed(restart, delay)
    }

    private fun settle(p: VoicePhase) {
        main.removeCallbacks(finishStop)
        phase = p
        level = 0f
        partial = ""
        muter.restore()
        if (p == VoicePhase.STOPPED || p == VoicePhase.ERROR) onEnd?.invoke(p)
    }

    private fun fail(res: Int) {
        keepOn = false
        commitPartial()
        error = res
        settle(VoicePhase.ERROR)
    }

    private fun commitPartial() {
        val p = partial.trim()
        if (p.isNotBlank()) segments.add(VoiceSegment(clean(p)))
        partial = ""
    }

    /** Numbers as digits and the user's learned corrections, applied to each sentence as it arrives. */
    private fun clean(s: String): String = VoiceLearning.apply(SpokenNumbers.normalize(s.trim()), VoicePrefs.rules(ctx))

    private fun take(results: Bundle?) {
        val all = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty().map { it.trim() }.filter { it.isNotBlank() }
        partial = ""
        val best = all.firstOrNull() ?: return
        val first = clean(best)
        val others = all.drop(1).map(::clean).filter { it != first }.distinct().take(2)
        segments.add(VoiceSegment(first, others))
        heardNow = true
        lastHeard = SystemClock.elapsedRealtime()
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            gotReady = true
            error = null
            if (phase == VoicePhase.STARTING) phase = VoicePhase.LISTENING
            // The start sound plays around now; give it a moment, then bring the sound back.
            main.postDelayed({ muter.restore() }, 450)
        }
        override fun onBeginningOfSpeech() { if (keepOn || phase != VoicePhase.STOPPED) phase = VoicePhase.HEARING }
        override fun onRmsChanged(rmsdB: Float) {
            pushLevel(((rmsdB + 2f) / 12f).coerceIn(0f, 1f))
        }
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() { if (phase == VoicePhase.HEARING) phase = VoicePhase.LISTENING }

        override fun onError(code: Int) {
            level = 0f
            muter.restore()
            // A segmented session refused at the start: listen the ordinary way for the rest of this session.
            if (segmentedRound && !gotReady && !segmentedOff && code !in ORDINARY_ERRORS) {
                segmentedOff = true
                if (keepOn) { next(150); return }
            }
            // The offline model can't do this language: use the normal recognizer.
            if (offline && (code == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED || code == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE)) {
                offlineFailed = true
                runCatching { recognizer?.destroy() }
                recognizer = null
                offline = false
                if (keepOn) { next(150); return }
            }
            val quiet = code == SpeechRecognizer.ERROR_NO_MATCH || code == SpeechRecognizer.ERROR_SPEECH_TIMEOUT
            val transient = code == SpeechRecognizer.ERROR_RECOGNIZER_BUSY || code == SpeechRecognizer.ERROR_CLIENT
            if (!keepOn && (quiet || transient)) { commitPartial(); settle(VoicePhase.STOPPED); return }
            if (keepOn && (quiet || transient)) {
                commitPartial()
                next(if (code == SpeechRecognizer.ERROR_RECOGNIZER_BUSY) 400 else RESTART_DELAY_MS)
                return
            }
            fail(
                when (code) {
                    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT, SpeechRecognizer.ERROR_SERVER,
                    SpeechRecognizer.ERROR_SERVER_DISCONNECTED, SpeechRecognizer.ERROR_TOO_MANY_REQUESTS -> R.string.voice_err_network
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> R.string.voice_err_permission
                    SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> R.string.voice_err_language
                    else -> R.string.voice_err_other
                },
            )
        }

        override fun onResults(results: Bundle?) {
            // Asked for a segmented session but got a plain result: this phone restarts at each pause instead.
            // (Not when the user stopped it: some recognizers end a stopped session this way.)
            if (segmentedRound && keepOn) VoicePrefs.setSegmented(ctx, "no")
            take(results)
            next()
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val p = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
            partial = p
            if (p.isNotBlank()) { lastHeard = SystemClock.elapsedRealtime(); heardNow = true }
        }

        override fun onSegmentResults(segmentResults: Bundle) {
            VoicePrefs.setSegmented(ctx, "yes")
            take(segmentResults)
            if (phase == VoicePhase.HEARING) phase = VoicePhase.LISTENING
            // Stopped by the user: the sentence being spoken is in, so end here.
            if (!keepOn) { runCatching { recognizer?.cancel() }; settle(VoicePhase.STOPPED) }
        }

        override fun onEndOfSegmentedSession() {
            commitPartial()
            next()
        }

        override fun onLanguageDetection(results: Bundle) {
            results.getString(SpeechRecognizer.DETECTED_LANGUAGE)?.let { detected = if (it.startsWith("en")) "en" else "bn" }
        }

        override fun onEvent(eventType: Int, params: Bundle?) {}
    }

    companion object {
        const val WAVE_BARS = 28
        internal const val METER_MS = 80L
        /** The longest single recording sent to the AI. */
        private const val MAX_RECORDING_MS = 5 * 60_000L
        /** This phone can listen inside Lifora: with the AI, or with its own recognizer. */
        fun canListen(c: Context): Boolean = (VoicePrefs.cloudTranscribe(c) && CloudSpeech.ready.value != false) || SpeechRecognizer.isRecognitionAvailable(c)
        /** Listening stops by itself after this long with nothing said (so the mic is never left on by mistake). */
        const val IDLE_LIMIT_MS = 60_000L
        /** A segmented session ends after this much silence (then a new one starts, quietly). */
        private const val SESSION_SILENCE_MS = 20_000L
        private const val RESTART_DELAY_MS = 120L
        /** Errors that happen in any session, so they say nothing about segmented sessions. */
        private val ORDINARY_ERRORS = setOf(
            SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT, SpeechRecognizer.ERROR_RECOGNIZER_BUSY,
            SpeechRecognizer.ERROR_CLIENT, SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS, SpeechRecognizer.ERROR_SERVER_DISCONNECTED, SpeechRecognizer.ERROR_TOO_MANY_REQUESTS,
            SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE,
        )
        /** Bangla and English mixed in one sentence needs Android 14. */
        val autoLanguageAvailable: Boolean get() = Build.VERSION.SDK_INT >= 34
    }
}

/**
 * Mutes the recognizer's start sound when listening starts again after a pause (phones without segmented sessions).
 * Only streams that are not muted already are touched, music only while none is playing, and everything is put back
 * a moment later, when listening stops, or after two seconds at the most.
 */
internal class EarconMuter(context: Context) {
    private val audio = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val muted = mutableListOf<Int>()
    private val main = Handler(Looper.getMainLooper())
    private val safety = Runnable { restore() }

    fun mute() {
        val a = audio ?: return
        if (muted.isNotEmpty()) return
        val streams = buildList {
            // Only in normal ringer mode: in vibrate or silent mode these are quiet already, and touching them could
            // change the ringer mode.
            if (a.ringerMode == AudioManager.RINGER_MODE_NORMAL) {
                add(AudioManager.STREAM_NOTIFICATION)
                add(AudioManager.STREAM_SYSTEM)
            }
            if (!a.isMusicActive) add(AudioManager.STREAM_MUSIC)
        }
        streams.forEach { s ->
            // Do Not Disturb may refuse a stream; then it is simply left alone.
            if (!a.isStreamMute(s) && runCatching { a.adjustStreamVolume(s, AudioManager.ADJUST_MUTE, 0) }.isSuccess) muted += s
        }
        main.removeCallbacks(safety)
        main.postDelayed(safety, 2_000)
    }

    fun restore() {
        main.removeCallbacks(safety)
        val a = audio ?: return
        muted.forEach { s -> runCatching { a.adjustStreamVolume(s, AudioManager.ADJUST_UNMUTE, 0) } }
        muted.clear()
    }
}

/**
 * A voice engine for this screen, released when the screen goes away; listening stops when the app goes to the
 * background (the microphone is never left on behind the user's back).
 */
@Composable
fun rememberVoiceEngine(): VoiceEngine {
    val context = LocalContext.current
    val engine = remember { VoiceEngine(context) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(engine, owner) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_STOP && engine.active) engine.pause() }
        owner.lifecycle.addObserver(obs)
        onDispose {
            owner.lifecycle.removeObserver(obs)
            engine.release()
        }
    }
    return engine
}
