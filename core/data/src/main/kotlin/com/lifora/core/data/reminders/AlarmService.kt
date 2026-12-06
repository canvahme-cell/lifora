package com.lifora.core.data.reminders

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.lifora.core.data.R
import com.lifora.core.data.notify.NotificationCenter

/**
 * A ringing alarm: plays the chosen sound on the alarm volume, again and again, and vibrates, until the user answers
 * (Done / Taken / Later / Stop) or the ring time is over. Its notification opens the full-screen reminder card.
 */
class AlarmService : Service() {
    private var player: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private val handler = Handler(Looper.getMainLooper())
    private var currentId = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) { stopAll(); return START_NOT_STICKY }
        val id = intent?.getIntExtra(ReminderScheduler.EXTRA_ID, 0) ?: 0
        val key = intent?.getStringExtra(ReminderScheduler.EXTRA_KEY).orEmpty()
        val title = intent?.getStringExtra(ReminderScheduler.EXTRA_TITLE).orEmpty()
        val text = intent?.getStringExtra(ReminderScheduler.EXTRA_TEXT).orEmpty()
        val sound = intent?.getStringExtra(EXTRA_SOUND).orEmpty()
        currentId = id
        val n = notification(this, id, key, title, text)
        if (Build.VERSION.SDK_INT >= 29) startForeground(id, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK) else startForeground(id, n)
        play(sound)
        if (NotificationCenter.vibrate(this)) vibrate()
        handler.removeCallbacksAndMessages(null)
        handler.postDelayed({ stopSound() }, NotificationCenter.ringMinutes(this) * 60_000L)
        // Over other apps when allowed; otherwise the full-screen notification shows it (lock screen) or a banner.
        if (NotificationCenter.canOverlay(this)) runCatching { startActivity(ReminderScheduler.popupIntent(this, id, key, title, text)) }
        return START_NOT_STICKY
    }

    private fun play(sound: String) {
        stopSound()
        val uri = sound.takeIf { it.isNotBlank() }?.let { Uri.parse(it) }
            ?: RingtoneManager.getActualDefaultRingtoneUri(this, RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        player = runCatching {
            MediaPlayer().apply {
                setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                setDataSource(this@AlarmService, uri)
                isLooping = true
                prepare()
                start()
            }
        }.getOrNull()
    }

    private fun vibrate() {
        vibrator = ContextCompat.getSystemService(this, Vibrator::class.java)
        val pattern = longArrayOf(0, 800, 600)
        runCatching { vibrator?.vibrate(VibrationEffect.createWaveform(pattern, 0)) }
    }

    private fun stopSound() {
        runCatching { player?.stop(); player?.release() }
        player = null
        runCatching { vibrator?.cancel() }
    }

    private fun stopAll() {
        handler.removeCallbacksAndMessages(null)
        stopSound()
        if (Build.VERSION.SDK_INT >= 24) stopForeground(STOP_FOREGROUND_REMOVE) else @Suppress("DEPRECATION") stopForeground(true)
        stopSelf()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        stopSound()
        super.onDestroy()
    }

    companion object {
        const val ACTION_STOP = "com.lifora.ALARM_STOP"
        const val EXTRA_SOUND = "sound"

        /** Starts ringing. Returns false when Android does not allow it right now (then a normal notification is shown). */
        fun start(context: Context, id: Int, key: String, title: String, text: String, sound: String): Boolean = runCatching {
            NotificationCenter.ensureChannels(context)
            val i = Intent(context, AlarmService::class.java).putExtra(ReminderScheduler.EXTRA_ID, id).putExtra(ReminderScheduler.EXTRA_KEY, key)
                .putExtra(ReminderScheduler.EXTRA_TITLE, title).putExtra(ReminderScheduler.EXTRA_TEXT, text).putExtra(EXTRA_SOUND, sound)
            ContextCompat.startForegroundService(context, i)
            true
        }.getOrDefault(false)

        fun stop(context: Context) {
            runCatching { context.startService(Intent(context, AlarmService::class.java).setAction(ACTION_STOP)) }
        }

        /** The ringing alarm's notification: the card full screen, and Done / Later / Stop buttons. */
        fun notification(context: Context, id: Int, key: String, title: String, text: String): Notification {
            val card = PendingIntent.getActivity(context, id * 4 + 3, ReminderScheduler.popupIntent(context, id, key, title, text), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            fun action(act: String, label: Int, req: Int) = NotificationCompat.Action(
                0, context.getString(label),
                PendingIntent.getBroadcast(
                    context, id * 4 + req,
                    Intent(context, ReminderReceiver::class.java).setAction(act).putExtra(ReminderScheduler.EXTRA_KEY, key).putExtra(ReminderScheduler.EXTRA_ID, id)
                        .putExtra(ReminderScheduler.EXTRA_TITLE, title).putExtra(ReminderScheduler.EXTRA_TEXT, text),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                ),
            )
            val base = key.removePrefix("snooze:")
            val b = NotificationCompat.Builder(context, NotificationCenter.ALARM_CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_lifora).setContentTitle(title).setContentText(text.ifBlank { context.getString(R.string.nt_alarm_ringing) })
                .setCategory(NotificationCompat.CATEGORY_ALARM).setPriority(NotificationCompat.PRIORITY_MAX).setOngoing(true)
                .setFullScreenIntent(card, true).setContentIntent(card).setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            when {
                base.startsWith("med:") -> b.addAction(action(ReminderScheduler.ACTION_DONE, R.string.nt_taken, 1))
                base.startsWith("task:") || base.startsWith("habit:") || base.startsWith("call:") -> b.addAction(action(ReminderScheduler.ACTION_DONE, R.string.nt_done, 1))
                base.startsWith("prayer:") || base.startsWith("jamaat:") -> b.addAction(action(ReminderScheduler.ACTION_DONE, R.string.nt_prayed, 1))
            }
            b.addAction(action(ReminderScheduler.ACTION_SNOOZE, R.string.nt_snooze, 2))
            b.addAction(action(ReminderScheduler.ACTION_STOP_SOUND, R.string.nt_stop_sound, 0))
            return b.build()
        }
    }
}
