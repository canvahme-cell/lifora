package com.lifora.core.ui

import android.content.Context
import android.media.MediaRecorder
import android.os.Build
import java.io.File

/**
 * Records the microphone to a small AAC (ADTS) file and hands back the bytes — a format Gemini accepts for
 * transcription. Mono, 16 kHz, 64 kbps: tiny files, plenty for speech. One recording at a time.
 */
internal class AudioRecorder(private val context: Context) {
    private var recorder: MediaRecorder? = null
    private var file: File? = null

    val mimeType: String get() = "audio/aac"

    val recording: Boolean get() = recorder != null

    /** The loudest sound since the last call, 0..32767. */
    fun amplitude(): Int = runCatching { recorder?.maxAmplitude }.getOrNull() ?: 0

    /** Starts recording. Returns false if the microphone could not be opened (no permission, busy). */
    fun start(): Boolean {
        stopInternal(delete = true)
        val out = File(context.cacheDir, "voice_${System.currentTimeMillis()}.aac")
        val r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(context) else @Suppress("DEPRECATION") MediaRecorder()
        return try {
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.AAC_ADTS)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioChannels(1)
            r.setAudioSamplingRate(16_000)
            r.setAudioEncodingBitRate(64_000)
            r.setOutputFile(out.absolutePath)
            r.prepare()
            r.start()
            recorder = r
            file = out
            true
        } catch (t: Throwable) {
            runCatching { r.release() }
            out.delete()
            recorder = null
            file = null
            false
        }
    }

    /** Stops recording and returns the recorded audio, or null if nothing usable was captured. */
    fun stop(): ByteArray? {
        val f = file
        val r = recorder
        recorder = null
        file = null
        if (r == null || f == null) return null
        val ok = runCatching { r.stop() }.isSuccess
        runCatching { r.release() }
        val bytes = if (ok && f.exists() && f.length() > 0) f.readBytes() else null
        f.delete()
        return bytes
    }

    /** Throws away the current recording without transcribing. */
    fun cancel() = stopInternal(delete = true)

    private fun stopInternal(delete: Boolean) {
        recorder?.let { r -> runCatching { r.stop() }; runCatching { r.release() } }
        recorder = null
        if (delete) file?.delete()
        file = null
    }
}
