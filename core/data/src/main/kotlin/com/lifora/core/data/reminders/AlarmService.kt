package com.lifora.core.data.reminders

import android.app.AlarmManager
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
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.lifora.core.data.R
import com.lifora.core.data.notify.NotificationCenter
import com.lifora.core.model.records.AlarmCycle
import com.lifora.core.model.records.Ringing

/**
 * Ringing alarms. Each alarm rings on the alarm volume for the ring time, rests for the gap, and rings again until the
 * user answers it (Done / Taken / Prayed / Later / Stop): an alarm is never lost. Several can ring at once; the newest
 * one makes sound and each keeps its own notification, so answering one leaves the others ringing. A swiped-away
 * notification comes straight back, and the card, the notification and the banner inside Lifora can all stop it.
 */
class AlarmService : Service() {
    private var player: MediaPlayer? = null
    private var playingId = 0
    private var vibrator: Vibrator? = null
    private val handler = Handler(Looper.getMainLooper())
    /** The alarm whose notification keeps this service in the foreground. */
    private var fgId = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        instance = this
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val id = intent?.getIntExtra(ReminderScheduler.EXTRA_ID, 0) ?: 0
        if (intent == null || intent.action == ACTION_STOP || id == 0) {
            // Started with startForegroundService: Android needs a foreground notification first, even to stop.
            val any = RingingStore.all(this).lastOrNull()
            if (any != null) goForeground(any) else foregroundPlaceholder()
            refresh()
            return START_NOT_STICKY
        }
        val now = System.currentTimeMillis()
        val list = RingingStore.ring(
            this, id, intent.getStringExtra(ReminderScheduler.EXTRA_KEY).orEmpty(), intent.getStringExtra(ReminderScheduler.EXTRA_TITLE).orEmpty(),
            intent.getStringExtra(ReminderScheduler.EXTRA_TEXT).orEmpty(), intent.getStringExtra(EXTRA_SOUND).orEmpty(), now, NotificationCenter.ringMinutes(this) * 60_000L,
        )
        cancelRering(this, id)
        val r = list.last()
        goForeground(r)
        refresh()
        // Over other apps when allowed; otherwise the full-screen notification shows it (lock screen) or a banner.
        if (NotificationCenter.canOverlay(this)) runCatching { startActivity(ReminderScheduler.popupIntent(this, r.id, r.key, r.title, r.text)) }
        return START_NOT_STICKY
    }

    private fun goForeground(r: Ringing) {
        val old = fgId
        val n = notification(this, r)
        if (Build.VERSION.SDK_INT >= 29) startForeground(r.id, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK) else startForeground(r.id, n)
        fgId = r.id
        // Android removes the old foreground notification when the id changes: that alarm keeps its own.
        if (old != 0 && old != r.id) RingingStore.get(this, old)?.let { post(this, it) }
    }

    private fun foregroundPlaceholder() {
        val n = NotificationCompat.Builder(this, NotificationCenter.ALARM_CHANNEL).setSmallIcon(R.drawable.ic_stat_lifora)
            .setContentTitle(getString(R.string.nt_alarm_ringing)).setSilent(true).build()
        if (Build.VERSION.SDK_INT >= 29) startForeground(PLACEHOLDER_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK) else startForeground(PLACEHOLDER_ID, n)
        fgId = PLACEHOLDER_ID
    }

    /** Looks at the list again: sound for the newest ringing alarm, rest and plan the next round for the others. */
    internal fun refresh() {
        handler.removeCallbacksAndMessages(null)
        val now = System.currentTimeMillis()
        val list = RingingStore.all(this)
        if (list.isEmpty()) { stopAll(); return }
        val gap = NotificationCenter.repeatGapMinutes(this) * 60_000L
        AlarmCycle.resting(list, now).forEach { r ->
            val at = AlarmCycle.nextRingAt(r, gap, now)
            scheduleRering(this, r.id, at)
            post(this, r, againAt = at)
        }
        val head = AlarmCycle.sounding(list, now)
        if (head == null) {
            // Everything is resting: no sound, no service; the notifications stay and the next round is planned.
            stopSound()
            val kept = RingingStore.get(this, fgId)
            // An answered alarm's (or the placeholder's) notification goes; a resting one's stays.
            stopForeground(if (kept != null) STOP_FOREGROUND_DETACH else STOP_FOREGROUND_REMOVE)
            kept?.let { r -> post(this, r, againAt = AlarmCycle.nextRingAt(r, gap, now)) }
            fgId = 0
            stopSelf()
            return
        }
        if (fgId != head.id) goForeground(head)
        if (playingId != head.id || player == null) {
            play(head.sound)
            playingId = head.id
            if (NotificationCenter.vibrate(this)) vibrate()
        }
        AlarmCycle.nextQuiet(list, now)?.let { at -> handler.postDelayed({ refresh() }, (at - now).coerceAtLeast(500)) }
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
        playingId = 0
        runCatching { vibrator?.cancel() }
    }

    private fun stopAll() {
        handler.removeCallbacksAndMessages(null)
        stopSound()
        stopForeground(STOP_FOREGROUND_REMOVE)
        fgId = 0
        stopSelf()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        stopSound()
        if (instance === this) instance = null
        super.onDestroy()
    }

    companion object {
        const val ACTION_STOP = "com.lifora.ALARM_STOP"
        /** A swiped-away alarm notification: put it back while the alarm waits for an answer. */
        const val ACTION_REPOST = "com.lifora.ALARM_REPOST"
        /** A resting alarm's next round. */
        const val ACTION_RERING = "com.lifora.ALARM_RERING"
        const val EXTRA_SOUND = "sound"
        private const val PLACEHOLDER_ID = 7_301

        @Volatile private var instance: AlarmService? = null

        /** Starts ringing. Returns false when Android does not allow it right now (then a normal notification is shown). */
        fun start(context: Context, id: Int, key: String, title: String, text: String, sound: String): Boolean = runCatching {
            NotificationCenter.ensureChannels(context)
            val i = Intent(context, AlarmService::class.java).putExtra(ReminderScheduler.EXTRA_ID, id).putExtra(ReminderScheduler.EXTRA_KEY, key)
                .putExtra(ReminderScheduler.EXTRA_TITLE, title).putExtra(ReminderScheduler.EXTRA_TEXT, text).putExtra(EXTRA_SOUND, sound)
            ContextCompat.startForegroundService(context, i)
            true
        }.getOrDefault(false)

        /** The user answered alarm [id]: only that one stops; the others keep ringing. */
        fun stop(context: Context, id: Int) {
            if (RingingStore.get(context, id) == null) return
            RingingStore.answer(context, id)
            cancelRering(context, id)
            NotificationManagerCompat.from(context).cancel(id)
            instance?.let { s -> s.handler.post { s.refresh() } }
        }

        /** Whether alarm [id] is ringing or resting (waiting for an answer). */
        fun isRinging(context: Context, id: Int): Boolean = RingingStore.get(context, id) != null

        /** The notification was swiped away while the alarm still waits: it comes back. */
        fun repost(context: Context, id: Int) {
            val r = RingingStore.get(context, id) ?: return
            val now = System.currentTimeMillis()
            val again = if (now >= r.quietAt) AlarmCycle.nextRingAt(r, NotificationCenter.repeatGapMinutes(context) * 60_000L, now) else 0L
            post(context, r, again)
        }

        /** A resting alarm's next round: ring again (or, when Android does not allow it, the notification again). */
        fun rering(context: Context, id: Int) {
            val r = RingingStore.get(context, id) ?: return
            if (start(context, r.id, r.key, r.title, r.text, r.sound)) return
            val now = System.currentTimeMillis()
            val ring = NotificationCenter.ringMinutes(context) * 60_000L
            val next = RingingStore.ring(context, r.id, r.key, r.title, r.text, r.sound, now, ring).last()
            val at = AlarmCycle.nextRingAt(next, NotificationCenter.repeatGapMinutes(context) * 60_000L, now)
            NotificationManagerCompat.from(context).cancel(id)
            post(context, next)
            scheduleRering(context, id, at)
        }

        /** After a restart or an update: every alarm still waiting rings again soon. */
        fun resume(context: Context) {
            val gap = NotificationCenter.repeatGapMinutes(context) * 60_000L
            AlarmCycle.afterRestart(RingingStore.all(context), System.currentTimeMillis(), gap).forEach { (r, at) ->
                post(context, r, againAt = at)
                scheduleRering(context, r.id, at)
            }
        }

        private fun rerIntent(context: Context, id: Int): PendingIntent = PendingIntent.getBroadcast(
            context, ("rering:$id").hashCode(),
            Intent(context, ReminderReceiver::class.java).setAction(ACTION_RERING).putExtra(ReminderScheduler.EXTRA_ID, id),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        private fun scheduleRering(context: Context, id: Int, at: Long) {
            val am = context.getSystemService(AlarmManager::class.java) ?: return
            val pi = rerIntent(context, id)
            if (NotificationCenter.canExact(context)) {
                runCatching { am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi) }.onFailure { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi) }
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
            }
        }

        private fun cancelRering(context: Context, id: Int) {
            context.getSystemService(AlarmManager::class.java)?.cancel(rerIntent(context, id))
        }

        private fun post(context: Context, r: Ringing, againAt: Long = 0) {
            runCatching { NotificationManagerCompat.from(context).notify(r.id, notification(context, r, againAt)) }
        }

        /**
         * A ringing alarm's notification: the card full screen, Done / Taken / Prayed where it fits, Later and Stop on
         * every alarm. It cannot be cleared by a swipe (it comes back) until the alarm is answered.
         */
        fun notification(context: Context, r: Ringing, againAt: Long = 0): Notification {
            val id = r.id
            val key = r.key
            val card = PendingIntent.getActivity(context, id * 4 + 3, ReminderScheduler.popupIntent(context, id, key, r.title, r.text), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            fun intent(act: String) = Intent(context, ReminderReceiver::class.java).setAction(act).putExtra(ReminderScheduler.EXTRA_KEY, key).putExtra(ReminderScheduler.EXTRA_ID, id)
                .putExtra(ReminderScheduler.EXTRA_TITLE, r.title).putExtra(ReminderScheduler.EXTRA_TEXT, r.text)
            fun action(act: String, label: Int, req: Int) = NotificationCompat.Action(
                0, context.getString(label),
                PendingIntent.getBroadcast(context, id * 4 + req, intent(act), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT),
            )
            val delete = PendingIntent.getBroadcast(context, ("repost:$id").hashCode(), intent(ACTION_REPOST), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val base = key.removePrefix("snooze:")
            val text = if (againAt > 0) {
                context.getString(R.string.nt_alarm_again, android.text.format.DateFormat.getTimeFormat(context).format(java.util.Date(againAt))) +
                    (if (r.text.isNotBlank()) " · ${r.text}" else "")
            } else {
                r.text.ifBlank { context.getString(R.string.nt_alarm_ringing) }
            }
            val b = NotificationCompat.Builder(context, NotificationCenter.ALARM_CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_lifora).setContentTitle(r.title).setContentText(text)
                .setCategory(NotificationCompat.CATEGORY_ALARM).setPriority(NotificationCompat.PRIORITY_MAX).setOngoing(true).setAutoCancel(false)
                .setContentIntent(card).setDeleteIntent(delete).setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setOnlyAlertOnce(againAt > 0)
            if (againAt == 0L) b.setFullScreenIntent(card, true)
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
