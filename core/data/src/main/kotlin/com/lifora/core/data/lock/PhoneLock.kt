package com.lifora.core.data.lock

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.lifora.core.data.R
import com.lifora.core.data.accessibility.A11ySettings
import com.lifora.core.data.notify.NotificationCenter
import com.lifora.core.data.reminders.RingingStore
import com.lifora.core.model.smart.PhoneLockPlan
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.ZoneId

/**
 * Turns the screen off and locks the phone at the end of a timer or at set times, through Lifora's Accessibility
 * service (Android 9+), so fingerprint and face still unlock it. A notification comes a minute before, with "10 more
 * minutes" and "Not now". Never during a call or while a Lifora alarm rings: then two minutes later.
 */
object PhoneLock {
    private const val PREFS = "phone_lock"
    private const val KEY = "plan"
    private const val CHANNEL = "phone_lock"
    private const val CHANNEL_SOON = "phone_lock_soon"
    private const val NOTE = 7_401
    private const val WARN_BEFORE = PhoneLockPlan.MINUTE
    const val ACTION_CHECK = "com.lifora.LOCK_CHECK"
    const val ACTION_LATER = "com.lifora.LOCK_LATER"
    const val ACTION_CANCEL = "com.lifora.LOCK_CANCEL"
    private const val EXTRA_AT = "at"

    /** Locks the phone; set by the Accessibility service while it runs. */
    @Volatile var locker: (() -> Boolean)? = null

    private val json = Json { ignoreUnknownKeys = true }
    private val state = MutableStateFlow<PhoneLockPlan?>(null)

    val supported: Boolean get() = Build.VERSION.SDK_INT >= 28

    /** Everything needed is there: the Android version and the helper switched on. */
    fun ready(c: Context): Boolean = supported && A11ySettings.serviceOn(c)

    fun flow(c: Context): StateFlow<PhoneLockPlan?> { load(c); return state.asStateFlow() }

    @Synchronized
    fun load(c: Context): PhoneLockPlan = state.value ?: (
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
            ?.let { runCatching { json.decodeFromString<PhoneLockPlan>(it) }.getOrNull() } ?: PhoneLockPlan()
        ).also { state.value = it }

    /** Changes the plan, then sets its alarm and notification anew. */
    @Synchronized
    fun change(c: Context, now: Long = System.currentTimeMillis(), block: (PhoneLockPlan) -> PhoneLockPlan) {
        val p = block(load(c))
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, json.encodeToString(p)).commit()
        state.value = p
        plan(c, now)
    }

    private fun intent(c: Context, action: String, at: Long = 0) = PendingIntent.getBroadcast(
        c, action.hashCode(), Intent(c, PhoneLockReceiver::class.java).setAction(action).putExtra(EXTRA_AT, at), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** One alarm at a time: the warning a minute before, then the lock itself. Called after every change, restart or clock change. */
    fun plan(c: Context, now: Long = System.currentTimeMillis()) {
        val am = c.getSystemService(AlarmManager::class.java) ?: return
        val check = intent(c, ACTION_CHECK)
        // A timer that ran out long ago, with the phone off, is over.
        if ((load(c).timerAt ?: Long.MAX_VALUE) <= now - PhoneLockPlan.LATE) { change(c, now) { it.copy(timerAt = null) }; return }
        val n = load(c).next(now, ZoneId.systemDefault())
        note(c, n, now)
        if (n == null) { am.cancel(check); return }
        val at = if (n.at - WARN_BEFORE > now) n.at - WARN_BEFORE else maxOf(n.at, now)
        if (NotificationCenter.canExact(c)) runCatching { am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, check) }.onFailure { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, check) }
        else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, check)
    }

    private fun busy(c: Context): Boolean {
        val mode = c.getSystemService(AudioManager::class.java)?.mode
        return mode == AudioManager.MODE_IN_CALL || mode == AudioManager.MODE_IN_COMMUNICATION || mode == AudioManager.MODE_RINGTONE || RingingStore.all(c).isNotEmpty()
    }

    /** The alarm went off: lock when it is time, otherwise only the warning is shown. [finished] is called when all is done. */
    fun check(c: Context, now: Long = System.currentTimeMillis(), finished: () -> Unit = {}) {
        val n = load(c).next(now, ZoneId.systemDefault())
        if (n == null || n.at > now + 500) { plan(c, now); finished(); return }
        if (busy(c)) { change(c, now) { it.later(n, now, 2) }; finished(); return }
        lock(c) { ok ->
            change(c, now) { it.done(n) }
            if (!ok) failed(c)
            finished()
        }
    }

    /** Locks now. When the app was only just started, the service gets a few seconds to join. */
    fun lock(c: Context, result: (Boolean) -> Unit) {
        val main = Handler(Looper.getMainLooper())
        var tries = 0
        val step = object : Runnable {
            override fun run() {
                val l = locker
                when {
                    l != null -> result(runCatching { l() }.getOrDefault(false))
                    !ready(c) || ++tries > 12 -> result(false)
                    else -> main.postDelayed(this, 500)
                }
            }
        }
        step.run()
    }

    /** From the notification. [at] is the lock the button belongs to; an old button does nothing to a newer one. */
    internal fun answer(c: Context, later: Boolean, at: Long, now: Long = System.currentTimeMillis()) {
        val n = load(c).next(now, ZoneId.systemDefault())
        if (n == null || n.at != at) { plan(c, now); return }
        change(c, now) { if (later) it.later(n, now, 10) else it.done(n) }
    }

    private fun channels(c: Context) {
        val nm = c.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(NotificationChannel(CHANNEL, c.getString(R.string.pl_channel), NotificationManager.IMPORTANCE_LOW))
        nm.createNotificationChannel(NotificationChannel(CHANNEL_SOON, c.getString(R.string.pl_channel_soon), NotificationManager.IMPORTANCE_HIGH).apply { setSound(null, null) })
    }

    private fun open(c: Context): PendingIntent? = c.packageManager.getLaunchIntentForPackage(c.packageName)?.let {
        PendingIntent.getActivity(c, NOTE, it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    /** A running timer counts down in a quiet notification; the last minute of any lock comes up on the screen. */
    private fun note(c: Context, n: PhoneLockPlan.Next?, now: Long) {
        val nm = NotificationManagerCompat.from(c)
        val soon = n != null && n.at - now <= WARN_BEFORE + 500
        if (n == null || (!n.timer && !soon)) { nm.cancel(NOTE); return }
        channels(c)
        val b = NotificationCompat.Builder(c, if (soon) CHANNEL_SOON else CHANNEL).setSmallIcon(R.drawable.ic_stat_lifora)
            .setContentTitle(c.getString(if (soon) R.string.pl_soon else R.string.pl_running)).setContentText(c.getString(R.string.pl_note_text))
            .setOngoing(true).setOnlyAlertOnce(true).setWhen(n.at).setShowWhen(true).setUsesChronometer(true).setChronometerCountDown(true)
            .setPriority(if (soon) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_LOW).setContentIntent(open(c))
            .addAction(0, c.getString(R.string.pl_later), intent(c, ACTION_LATER, n.at)).addAction(0, c.getString(R.string.pl_cancel), intent(c, ACTION_CANCEL, n.at))
        runCatching { nm.notify(NOTE, b.build()) }
    }

    private fun failed(c: Context) {
        channels(c)
        val text = c.getString(if (supported) R.string.pl_failed_text else R.string.pl_old_android)
        val b = NotificationCompat.Builder(c, CHANNEL_SOON).setSmallIcon(R.drawable.ic_stat_lifora).setContentTitle(c.getString(R.string.pl_failed)).setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text)).setAutoCancel(true).setContentIntent(open(c))
        runCatching { NotificationManagerCompat.from(c).notify(NOTE + 1, b.build()) }
    }

    internal fun buttonAt(i: Intent) = i.getLongExtra(EXTRA_AT, 0)
}

class PhoneLockReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            PhoneLock.ACTION_LATER -> PhoneLock.answer(context, later = true, at = PhoneLock.buttonAt(intent))
            PhoneLock.ACTION_CANCEL -> PhoneLock.answer(context, later = false, at = PhoneLock.buttonAt(intent))
            PhoneLock.ACTION_CHECK -> {
                val pending = goAsync()
                PhoneLock.check(context.applicationContext) { runCatching { pending?.finish() } }
            }
        }
    }
}
