package com.lifora.core.ui

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * The AI that can write down recorded speech. The app connects it at start (this module knows nothing about AI
 * accounts); [VoiceEngine] uses it instead of the phone's recognizer when the user turned on Settings → Voice →
 * Cloud transcription.
 */
object CloudSpeech {
    enum class Problem { NETWORK, BUSY, KEY, OTHER }
    class Failure(val problem: Problem, cause: Throwable? = null) : Exception(problem.name, cause)

    /** An AI account that understands audio is set up; null until that has been read. */
    val ready = MutableStateFlow<Boolean?>(null)

    /** (audio, MIME type, language name) → the words spoken, empty when nobody spoke. Throws [Failure]. */
    @Volatile var writer: (suspend (ByteArray, String, String) -> String)? = null

    /** Speech is sent to the AI now. */
    fun on(c: Context): Boolean = VoicePrefs.cloudTranscribe(c) && ready.value == true && writer != null

    /** Wanted, but the app has only just started and does not know yet whether an account is set up. */
    fun undecided(c: Context): Boolean = VoicePrefs.cloudTranscribe(c) && ready.value == null
}

/**
 * Whether a recording has speech in it, from its loudness. A recording of silence is never sent: some models make up
 * whole sentences for it. Deliberately easy to pass, so quiet speech is not lost.
 */
class SpeechGate {
    private var loud = 0
    private var usual = 0f
    val spoke: Boolean get() = loud >= NEEDED

    /** One loudness reading (0..32767, every [VoiceEngine.METER_MS]); true when it is loud enough to be a voice. */
    fun hear(amplitude: Int): Boolean = (amplitude >= VOICE).also { if (it) loud++ }

    /**
     * Whether the voice goes on at this reading. A steady noise in the room is louder than silence but much weaker than the
     * voice before it, so it does not count.
     */
    fun goesOn(amplitude: Int): Boolean = (amplitude >= VOICE && amplitude > usual / 3).also { if (it) usual = usual * 0.9f + amplitude * 0.1f }

    fun reset() { loud = 0; usual = 0f }

    private companion object {
        const val VOICE = 700
        const val NEEDED = 3
    }
}
