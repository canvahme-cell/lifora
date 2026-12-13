package com.lifora.core.data.reminders

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.lifora.core.data.R
import com.lifora.core.model.prayer.ModePhase
import com.lifora.core.model.prayer.ModeRecord
import com.lifora.core.model.prayer.ModeSpan
import com.lifora.core.model.prayer.PhoneModeState
import com.lifora.core.model.prayer.QuietLevel
import org.json.JSONArray
import org.json.JSONObject
import java.time.ZoneId

/** Reads and changes the phone's ringer and Do Not Disturb. */
object PhoneModeController {
    fun current(c: Context): QuietLevel {
        val am = c.getSystemService(AudioManager::class.java)
        val nm = c.getSystemService(NotificationManager::class.java)
        val filter = nm?.currentInterruptionFilter ?: NotificationManager.INTERRUPTION_FILTER_ALL
        if (filter != NotificationManager.INTERRUPTION_FILTER_ALL && filter != NotificationManager.INTERRUPTION_FILTER_UNKNOWN) return QuietLevel.DND
        return when (am?.ringerMode) {
            AudioManager.RINGER_MODE_SILENT -> QuietLevel.SILENT
            AudioManager.RINGER_MODE_VIBRATE -> QuietLevel.VIBRATE
            else -> QuietLevel.NORMAL
        }
    }

    fun hasAccess(c: Context): Boolean = c.getSystemService(NotificationManager::class.java)?.isNotificationPolicyAccessGranted == true

    /** Puts the phone in [level] (silent and Do Not Disturb need access; without it, vibrate). Returns what it is now. */
    fun apply(c: Context, level: QuietLevel): QuietLevel {
        val am = c.getSystemService(AudioManager::class.java)
        val nm = c.getSystemService(NotificationManager::class.java)
        val access = hasAccess(c)
        runCatching {
            when (level) {
                QuietLevel.DND -> if (access) nm?.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY) else am?.ringerMode = AudioManager.RINGER_MODE_VIBRATE
                QuietLevel.SILENT -> am?.ringerMode = if (access) AudioManager.RINGER_MODE_SILENT else AudioManager.RINGER_MODE_VIBRATE
                QuietLevel.VIBRATE -> am?.ringerMode = AudioManager.RINGER_MODE_VIBRATE
                QuietLevel.NORMAL -> Unit
            }
        }
        return current(c)
    }

    /**
     * General: nothing blocked and the ringer on. Also ends Android 15's own Do Not Disturb rule for Lifora. Returns
     * false when Android did not allow it (then the next check tries again and the notification asks for access).
     */
    fun setGeneral(c: Context): Boolean {
        val am = c.getSystemService(AudioManager::class.java)
        val nm = c.getSystemService(NotificationManager::class.java)
        runCatching { if (hasAccess(c)) nm?.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL) }
        runCatching { am?.ringerMode = AudioManager.RINGER_MODE_NORMAL }
        return current(c) == QuietLevel.NORMAL
    }
}

/**
 * Runs the phone-mode rules ([PhoneModeState]) against the phone: on at the start of each prayer window, general at
 * its end, nothing in between. Called by the window's own alarms, a check two minutes after each end, a restart or a
 * time change, opening Lifora, every re-plan and a 15-minute check while a window is on or near; any of them is
 * enough, so a missed alarm cannot leave the phone silent.
 */
object PhoneModeRunner {
    private const val PREFS = "phone_mode_state"
    private const val LEGACY = "phone_mode"
    const val CHANNEL = "phone_mode"
    private const val NOTE_ID = 7_302
    const val ACTION_GENERAL = "com.lifora.MODE_GENERAL"

    @Synchronized
    fun run(c: Context, prayers: PrayerSettings, now: Long = System.currentTimeMillis()) {
        val cfg = prayers.config.value
        val on = cfg.enabled && cfg.mode != PhoneMode.OFF
        val chosen = when (cfg.mode) {
            PhoneMode.VIBRATE -> QuietLevel.VIBRATE
            PhoneMode.SILENT -> QuietLevel.SILENT
            PhoneMode.DND -> QuietLevel.DND
            PhoneMode.OFF -> null
        }
        var stored = migrate(c, load(c), now)
        val windows = if (on) spans(prayers, now) else emptyList()
        // One step at a time (e.g. end the last window, then start the one that is on now); a few steps at most.
        for (step in 0 until 4) {
            val action = PhoneModeState.decide(now, windows, stored, PhoneModeController.current(c), chosen, on)
            if (action == PhoneModeState.Action.None) break
            var ok = true
            when (action) {
                is PhoneModeState.Action.ApplyMode -> PhoneModeController.apply(c, action.level)
                is PhoneModeState.Action.SetGeneral -> ok = PhoneModeController.setGeneral(c)
                else -> Unit
            }
            stored = PhoneModeState.after(stored, action, now, ok, PhoneModeController.current(c))
            save(c, stored)
            if (!ok) break
        }
        notify(c, stored, now)
    }

    /** "Make it general now" from the notification: the window counts as done. */
    fun generalNow(c: Context) {
        val stored = load(c)
        val open = stored.firstOrNull { it.phase != ModePhase.DONE } ?: return
        val ok = PhoneModeController.setGeneral(c)
        val next = PhoneModeState.after(stored, PhoneModeState.Action.SetGeneral(open.windowId), System.currentTimeMillis(), ok, PhoneModeController.current(c))
        save(c, next)
        notify(c, next, System.currentTimeMillis())
    }

    /** The window that is on (or whose end is still to be put back), for planning its end alarm. */
    fun open(c: Context): ModeRecord? = load(c).firstOrNull { it.phase != ModePhase.DONE }

    /** Whether a window is on now or starts within [withinMs]: the 15-minute check only works then. */
    fun busy(c: Context, prayers: PrayerSettings, now: Long = System.currentTimeMillis(), withinMs: Long = 2 * 3_600_000L): Boolean =
        open(c) != null || legacyActive(c) || (prayers.config.value.let { it.enabled && it.mode != PhoneMode.OFF } &&
            spans(prayers, now).any { it.end > now && it.start <= now + withinMs })

    /** Windows from yesterday to tomorrow, in milliseconds. */
    fun spans(prayers: PrayerSettings, now: Long, zone: ZoneId = ZoneId.systemDefault()): List<ModeSpan> {
        val today = java.time.Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        return prayers.modeWindows(today.minusDays(1), today.plusDays(1), zone = zone).map {
            ModeSpan(it.id, it.start.atZone(zone).toInstant().toEpochMilli(), it.end.atZone(zone).toInstant().toEpochMilli())
        }
    }

    private fun legacyActive(c: Context) = c.getSharedPreferences(LEGACY, Context.MODE_PRIVATE).contains("ringer")

    /** Before this version the mode was put back from a saved ringer state: such a window counts as on, ending now. */
    private fun migrate(c: Context, stored: List<ModeRecord>, now: Long): List<ModeRecord> {
        val old = c.getSharedPreferences(LEGACY, Context.MODE_PRIVATE)
        if (!old.contains("ringer")) return stored
        old.edit().clear().apply()
        val next = stored + ModeRecord("legacy:$now", ModePhase.ACTIVE, PhoneModeController.current(c), now, now)
        save(c, next)
        return next
    }

    private fun load(c: Context): List<ModeRecord> = runCatching {
        val a = JSONArray(c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("records", "[]"))
        (0 until a.length()).map { i ->
            val o = a.getJSONObject(i)
            ModeRecord(
                o.getString("w"), ModePhase.valueOf(o.getString("p")), QuietLevel.valueOf(o.getString("l")), o.getLong("a"), o.getLong("e"),
            )
        }
    }.getOrDefault(emptyList())

    private fun save(c: Context, l: List<ModeRecord>) {
        val a = JSONArray()
        l.forEach { r -> a.put(JSONObject().put("w", r.windowId).put("p", r.phase.name).put("l", r.applied.name).put("a", r.appliedAt).put("e", r.end)) }
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("records", a.toString()).apply()
    }

    /**
     * While a window is on: a quiet notification "🕌 Isha jamaat — silent until 8:20" with "Make it general now".
     * When putting the phone back failed: a notification asking for Do Not Disturb access.
     */
    @Suppress("UNUSED_PARAMETER")
    private fun notify(c: Context, stored: List<ModeRecord>, now: Long) {
        val nmc = NotificationManagerCompat.from(c)
        val open = stored.firstOrNull { it.phase != ModePhase.DONE }
        if (open == null) { nmc.cancel(NOTE_ID); return }
        if (!com.lifora.core.data.notify.NotificationCenter.canPost(c)) return
        val nm = c.getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, c.getString(R.string.pm_channel), NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) })
        }
        val prayer = open.windowId.substringBefore(':').let { n -> com.lifora.core.model.prayer.Prayer.entries.firstOrNull { it.name == n } }
        val name = prayer?.let { c.getString(prayerName(it)) } ?: c.getString(R.string.pm_prayer)
        val until = android.text.format.DateFormat.getTimeFormat(c).format(java.util.Date(open.end))
        val level = c.getString(
            when (open.applied) {
                QuietLevel.DND -> R.string.pm_dnd
                QuietLevel.SILENT -> R.string.pm_silent
                QuietLevel.VIBRATE -> R.string.pm_vibrate
                QuietLevel.NORMAL -> R.string.pm_normal
            },
        )
        val general = PendingIntent.getBroadcast(
            c, NOTE_ID, Intent(c, ReminderReceiver::class.java).setAction(ACTION_GENERAL), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val b = NotificationCompat.Builder(c, CHANNEL).setSmallIcon(R.drawable.ic_stat_lifora).setSilent(true).setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW).setCategory(NotificationCompat.CATEGORY_STATUS)
        if (open.phase == ModePhase.FAILED) {
            val access = PendingIntent.getActivity(
                c, NOTE_ID + 1, Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            b.setContentTitle(c.getString(R.string.pm_failed_title)).setContentText(c.getString(R.string.pm_failed_text))
                .setStyle(NotificationCompat.BigTextStyle().bigText(c.getString(R.string.pm_failed_text)))
                .setContentIntent(access).addAction(0, c.getString(R.string.pm_allow), access).addAction(0, c.getString(R.string.pm_general_now), general)
        } else {
            b.setContentTitle("🕌 " + c.getString(R.string.pm_on_title, name, level, until)).setContentText(c.getString(R.string.pm_on_text))
                .addAction(0, c.getString(R.string.pm_general_now), general)
        }
        runCatching { nmc.notify(NOTE_ID, b.build()) }
    }

    private fun prayerName(p: com.lifora.core.model.prayer.Prayer): Int = when (p) {
        com.lifora.core.model.prayer.Prayer.FAJR -> R.string.prayer_fajr
        com.lifora.core.model.prayer.Prayer.SUNRISE -> R.string.prayer_sunrise
        com.lifora.core.model.prayer.Prayer.DHUHR -> R.string.prayer_dhuhr
        com.lifora.core.model.prayer.Prayer.ASR -> R.string.prayer_asr
        com.lifora.core.model.prayer.Prayer.MAGHRIB -> R.string.prayer_maghrib
        com.lifora.core.model.prayer.Prayer.ISHA -> R.string.prayer_isha
    }
}
