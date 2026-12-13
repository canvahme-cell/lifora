package com.lifora.core.data.notify

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import com.lifora.core.data.R

/**
 * Lifora's own short chime, played when a reminder card pops up and no alarm is set, so it is recognised at once.
 * It plays on the notification volume: silent and vibrate mode keep it quiet.
 */
object ReminderChime {
    fun play(context: Context) {
        val am = context.getSystemService(AudioManager::class.java)
        if (am != null && am.ringerMode != AudioManager.RINGER_MODE_NORMAL) return
        runCatching {
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_NOTIFICATION_EVENT)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            val afd = context.resources.openRawResourceFd(R.raw.lifora_chime) ?: return
            MediaPlayer().apply {
                setAudioAttributes(attrs)
                afd.use { setDataSource(it.fileDescriptor, it.startOffset, it.length) }
                setOnCompletionListener { it.release() }
                setOnErrorListener { mp, _, _ -> mp.release(); true }
                prepare()
                start()
            }
        }
    }
}
