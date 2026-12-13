package com.lifora.core.data.notify

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationChannelGroup
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.lifora.core.data.R
import java.time.LocalTime

/** Every kind of notification Lifora sends; each has its own Android channel and switch. */
enum class NotifyType(val channel: String, val group: String, val important: Boolean, val defaultOn: Boolean = true) {
    TASKS("rem_tasks", "reminders", true),
    MEDICINE("rem_medicine", "reminders", true),
    HABITS("rem_habits", "reminders", false),
    PRAYER("prayer", "prayer", true),
    DUES_BILLS("dues", "money", false),
    BUDGETS("budgets", "money", false),
    AI_BUDGET("ai_budget", "money", false),
    DOCUMENTS("documents", "other", false),
    BRIEFING("briefing", "daily", false),
    WEEKLY("weekly", "daily", false),
    INBOX_TRIAGE("inbox_triage", "daily", false),
    INSIGHTS("insights", "daily", false),
    BACKUP("backup", "other", false),
    ISLAMIC("islamic", "prayer", false),
    EMERGENCY("emergency", "other", false),
    ;

    /** Prayer and medicine come through quiet hours unless the user says otherwise. */
    val bypassesQuiet: Boolean get() = this == PRAYER || this == MEDICINE
}

data class NotifyPrefs(
    val master: Boolean = true,
    val off: Set<NotifyType> = emptySet(),
    val quiet: Boolean = false,
    val quietFrom: LocalTime = LocalTime.of(22, 30),
    val quietTo: LocalTime = LocalTime.of(7, 0),
    val prayerMedicineInQuiet: Boolean = true,
    val briefingAt: LocalTime = LocalTime.of(7, 0),
    val triageAt: LocalTime = LocalTime.of(19, 30),
    /** Important reminders: again every [insistEvery] minutes, for at most [insistFor] minutes. */
    val insistEvery: Int = 5,
    val insistFor: Int = 60,
    /** Show the reminder card over other apps (needs Android's "display over other apps"). */
    val popupOverApps: Boolean = false,
) {
    fun enabled(t: NotifyType) = master && t !in off

    fun inQuiet(now: LocalTime): Boolean = quiet && if (quietFrom <= quietTo) now >= quietFrom && now < quietTo else now >= quietFrom || now < quietTo
}

/**
 * The single place notifications go through: one switch for all, one per kind, quiet hours, and Android's own
 * permission checks. Settings → Notifications controls everything here.
 */
object NotificationCenter {
    private const val PREFS = "notify_center"

    fun prefs(c: Context): NotifyPrefs {
        val p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        fun time(k: String, d: LocalTime) = p.getString(k, null)?.let { runCatching { LocalTime.parse(it) }.getOrNull() } ?: d
        val legacy = c.getSharedPreferences("briefing", Context.MODE_PRIVATE)
        val off = NotifyType.entries.filter { t ->
            p.getBoolean("on_${t.name}", when (t) {
                NotifyType.BRIEFING -> legacy.getBoolean("daily", true)
                NotifyType.WEEKLY -> legacy.getBoolean("weekly", true)
                else -> t.defaultOn
            }) == false
        }.toSet()
        return NotifyPrefs(
            master = p.getBoolean("master", true), off = off, quiet = p.getBoolean("quiet", false),
            quietFrom = time("quiet_from", LocalTime.of(22, 30)), quietTo = time("quiet_to", LocalTime.of(7, 0)),
            prayerMedicineInQuiet = p.getBoolean("pm_in_quiet", true),
            briefingAt = time("briefing_at", LocalTime.of(7, 0)), triageAt = time("triage_at", LocalTime.of(19, 30)),
            insistEvery = p.getInt("insist_every", 5), insistFor = p.getInt("insist_for", 60), popupOverApps = p.getBoolean("popup_over_apps", false),
        )
    }

    fun setMaster(c: Context, on: Boolean) = edit(c) { putBoolean("master", on) }
    fun setEnabled(c: Context, t: NotifyType, on: Boolean) = edit(c) { putBoolean("on_${t.name}", on) }
    fun setQuiet(c: Context, on: Boolean, from: LocalTime, to: LocalTime, prayerMedicine: Boolean) =
        edit(c) { putBoolean("quiet", on).putString("quiet_from", from.toString()).putString("quiet_to", to.toString()).putBoolean("pm_in_quiet", prayerMedicine) }
    fun setBriefingAt(c: Context, t: LocalTime) = edit(c) { putString("briefing_at", t.toString()) }
    fun setTriageAt(c: Context, t: LocalTime) = edit(c) { putString("triage_at", t.toString()) }
    fun setInsist(c: Context, every: Int, forMin: Int) = edit(c) { putInt("insist_every", every.coerceIn(1, 60)).putInt("insist_for", forMin.coerceIn(5, 240)) }
    fun setPopupOverApps(c: Context, on: Boolean) = edit(c) { putBoolean("popup_over_apps", on) }

    // ---------------------------------------------------------------- Alarms

    /** How reminders of [t] ring unless a reminder says otherwise. Tasks and medicines ring as alarms by default. */
    fun defaultAlert(c: Context, t: NotifyType): com.lifora.core.model.records.AlertStyle {
        val d = when (t) {
            NotifyType.TASKS, NotifyType.MEDICINE -> com.lifora.core.model.records.AlertStyle.ALARM
            else -> com.lifora.core.model.records.AlertStyle.SOUND
        }
        val v = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("alert_${t.name}", null)
        return com.lifora.core.model.records.AlertStyle.entries.firstOrNull { it.name == v } ?: d
    }
    fun setDefaultAlert(c: Context, t: NotifyType, s: com.lifora.core.model.records.AlertStyle) = edit(c) { putString("alert_${t.name}", s.name) }

    /** Alarm sound for a kind ("TASKS", "MEDICINE", "CALL", "AZAN", "JAMAAT"): a ringtone URI or our own file; "" = phone's alarm. */
    fun sound(c: Context, kind: String): String = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("sound_$kind", "").orEmpty()
    fun setSound(c: Context, kind: String, uri: String) = edit(c) { putString("sound_$kind", uri) }

    /** How long an alarm rings before it stops by itself (minutes), and whether it vibrates. */
    fun ringMinutes(c: Context): Int = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt("ring_minutes", 3)
    fun setRingMinutes(c: Context, m: Int) = edit(c) { putInt("ring_minutes", m.coerceIn(1, 15)) }
    /** An alarm nobody answered rings again after this many minutes (and again, until it is answered). */
    fun repeatGapMinutes(c: Context): Int = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt("repeat_gap", 5)
    fun setRepeatGapMinutes(c: Context, m: Int) = edit(c) { putInt("repeat_gap", m.coerceIn(1, 60)) }
    fun vibrate(c: Context): Boolean =c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("vibrate", true)
    fun setVibrate(c: Context, on: Boolean) = edit(c) { putBoolean("vibrate", on) }

    /** Until when a focus session keeps Lifora's notifications silent (0 = none). */
    fun focusUntil(c: Context): Long = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong("focus_until", 0)
    fun setFocusUntil(c: Context, until: Long) = edit(c) { putLong("focus_until", until) }

    /** Android 14+: allowed to show a reminder full screen on the lock screen. */
    fun canFullScreen(c: Context): Boolean =
        Build.VERSION.SDK_INT < 34 || c.getSystemService(NotificationManager::class.java)?.canUseFullScreenIntent() == true

    /** Allowed to show the reminder card over other apps. */
    fun canOverlay(c: Context): Boolean = android.provider.Settings.canDrawOverlays(c)

    private fun edit(c: Context, block: android.content.SharedPreferences.Editor.() -> android.content.SharedPreferences.Editor) =
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().block().apply()

    // ---------------------------------------------------------------- Android permissions

    fun canPost(c: Context): Boolean = (Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(c, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) &&
        NotificationManagerCompat.from(c).areNotificationsEnabled()

    /** Exact alarms (on time even when the phone sleeps). Android 12+ asks the user; earlier versions always allow. */
    fun canExact(c: Context): Boolean = Build.VERSION.SDK_INT < 31 || c.getSystemService(AlarmManager::class.java)?.canScheduleExactAlarms() == true

    /** Allowed to change Do Not Disturb (for silent mode around prayers). */
    fun canDnd(c: Context): Boolean = c.getSystemService(NotificationManager::class.java)?.isNotificationPolicyAccessGranted == true

    /** Not held back by battery saving (vivo and others otherwise delay background work). */
    fun unrestricted(c: Context): Boolean = c.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(c.packageName) == true

    // ---------------------------------------------------------------- Channels and posting

    private fun channelName(c: Context, t: NotifyType): String = c.getString(
        when (t) {
            NotifyType.TASKS -> R.string.nt_tasks
            NotifyType.MEDICINE -> R.string.nt_medicine
            NotifyType.HABITS -> R.string.nt_habits
            NotifyType.PRAYER -> R.string.nt_prayer
            NotifyType.DUES_BILLS -> R.string.nt_dues
            NotifyType.BUDGETS -> R.string.nt_budgets
            NotifyType.AI_BUDGET -> R.string.nt_ai_budget
            NotifyType.DOCUMENTS -> R.string.nt_documents
            NotifyType.BRIEFING -> R.string.nt_briefing
            NotifyType.WEEKLY -> R.string.nt_weekly
            NotifyType.INBOX_TRIAGE -> R.string.nt_triage
            NotifyType.INSIGHTS -> R.string.nt_insights
            NotifyType.BACKUP -> R.string.nt_backup
            NotifyType.ISLAMIC -> R.string.nt_islamic
            NotifyType.EMERGENCY -> R.string.nt_emergency
        },
    )

    /** The channel of a ringing alarm: high importance, no sound of its own (the alarm service plays it). */
    const val ALARM_CHANNEL = "alarm_ringing"

    fun ensureChannels(c: Context) {
        c.getSystemService(NotificationManager::class.java)?.let { nm ->
            if (nm.getNotificationChannel(ALARM_CHANNEL) == null) {
                nm.createNotificationChannel(
                    android.app.NotificationChannel(ALARM_CHANNEL, c.getString(R.string.nt_alarm_channel), NotificationManager.IMPORTANCE_HIGH).apply {
                        setSound(null, null); enableVibration(false); lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
                    },
                )
            }
        }
        if (Build.VERSION.SDK_INT < 26) return
        val nm = c.getSystemService(NotificationManager::class.java) ?: return
        mapOf("reminders" to R.string.ng_reminders, "prayer" to R.string.ng_prayer, "money" to R.string.ng_money, "daily" to R.string.ng_daily, "other" to R.string.ng_other)
            .forEach { (id, name) -> nm.createNotificationChannelGroup(NotificationChannelGroup(id, c.getString(name))) }
        NotifyType.entries.forEach { t ->
            nm.createNotificationChannel(
                NotificationChannel(t.channel, channelName(c, t), if (t.important) NotificationManager.IMPORTANCE_HIGH else NotificationManager.IMPORTANCE_DEFAULT).apply { group = t.group },
            )
        }
        // Channels of earlier versions, replaced by the ones above.
        listOf("reminders").forEach { runCatching { nm.deleteNotificationChannel(it) } }
    }

    /** A builder with Lifora's icon, colour, privacy and tap-to-open already set. */
    fun builder(c: Context, t: NotifyType): NotificationCompat.Builder {
        val launch = c.packageManager.getLaunchIntentForPackage(c.packageName)
        val pi = launch?.let { PendingIntent.getActivity(c, t.ordinal + 100, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT) }
        return NotificationCompat.Builder(c, t.channel)
            .setSmallIcon(R.drawable.ic_stat_lifora)
            .setColor(0xFF6366F1.toInt())
            .setContentIntent(pi)
            .setAutoCancel(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPriority(if (t.important) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
    }

    /**
     * Shows [n] if notifications are allowed, this kind is on and it is not quiet time (prayer and medicine may pass).
     * During quiet hours other kinds are shown silently. Returns false when nothing was shown.
     */
    fun post(c: Context, t: NotifyType, id: Int, n: NotificationCompat.Builder): Boolean {
        val p = prefs(c)
        if (!p.enabled(t) || !canPost(c)) return false
        ensureChannels(c)
        // A focus session also keeps notifications silent (prayer and medicine still sound).
        val focusing = focusUntil(c) > System.currentTimeMillis() && !t.bypassesQuiet
        val quiet = focusing || (p.inQuiet(LocalTime.now()) && !(t.bypassesQuiet && p.prayerMedicineInQuiet))
        if (quiet) n.setSilent(true)
        return send(c, id, n)
    }

    /** The one place that posts; Android 13+ needs the permission checked right here. */
    private fun send(c: Context, id: Int, n: NotificationCompat.Builder): Boolean {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(c, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return false
        return try {
            NotificationManagerCompat.from(c).notify(id, n.build())
            true
        } catch (_: SecurityException) {
            false
        }
    }

    /** Settings → Notifications → "Send a test". */
    fun test(c: Context): Boolean {
        val b = builder(c, NotifyType.TASKS).setContentTitle(c.getString(R.string.nt_test_title)).setContentText(c.getString(R.string.nt_test_text))
        if (!canPost(c)) return false
        ensureChannels(c)
        return send(c, 7999, b)
    }
}
