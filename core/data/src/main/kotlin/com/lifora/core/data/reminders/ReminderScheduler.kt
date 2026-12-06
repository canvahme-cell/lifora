package com.lifora.core.data.reminders

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.lifora.core.common.ApplicationScope
import com.lifora.core.data.R
import com.lifora.core.data.records.HabitRepository
import com.lifora.core.data.records.RecordRepository
import com.lifora.core.model.records.HabitData
import com.lifora.core.model.records.HealthData
import com.lifora.core.model.records.RecordKind
import com.lifora.core.model.records.TaskData
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/** A notification to show at [at]. */
data class Reminder(val key: String, val at: Long, val title: String, val text: String, val action: String = ReminderScheduler.ACTION, val mode: String? = null)

/**
 * Timed reminders for tasks (with a time), medicines and habits. Everything due in the next 36 hours gets its own
 * alarm; the list is rebuilt when those records change, after each alarm, after a restart and once a day.
 */
@Singleton
class ReminderScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
    private val records: RecordRepository,
    private val habits: HabitRepository,
    private val prayers: PrayerSettings,
) {
    private val lock = Mutex()
    private val prefs = context.getSharedPreferences("reminders", Context.MODE_PRIVATE)

    /** Pure planning, unit tested. */
    suspend fun plan(now: Long, zone: ZoneId = ZoneId.systemDefault()): List<Reminder> {
        val horizon = now + 36L * 3_600_000
        val out = ArrayList<Reminder>()
        records.observeKind(RecordKind.TASK).first().forEach { t ->
            val due = t.dueAt ?: return@forEach
            val timed = runCatching { t.typed<TaskData>().remindAtTime }.getOrDefault(false)
            if (timed && t.doneAt == null && due in now..horizon) out += Reminder("task:${t.id}", due, "✓ " + t.title, context.getString(R.string.rem_task))
        }
        records.observeKind(RecordKind.HEALTH).first().forEach { h ->
            val data = runCatching { h.typed<HealthData>() }.getOrNull() ?: return@forEach
            data.medicines.filter { it.remind && it.name.isNotBlank() }.forEach { m ->
                m.times.forEach { time ->
                    nextTimes(time, now, horizon, zone).forEach { at ->
                        if (at <= (m.until ?: Long.MAX_VALUE - 86_400_000L) + 86_400_000L) {
                            out += Reminder("med:${h.id}:${m.name}:$time:$at", at, "💊 " + m.name, listOf(m.dose, h.title).filter { it.isNotBlank() }.joinToString(" · "))
                        }
                    }
                }
            }
        }
        records.observeKind(RecordKind.HABIT).first().forEach { hb ->
            val data = runCatching { hb.typed<HabitData>() }.getOrNull() ?: return@forEach
            if (data.remindTime.isBlank()) return@forEach
            nextTimes(data.remindTime, now, horizon, zone).forEach { at ->
                val day = Instant.ofEpochMilli(at).atZone(zone).toLocalDate().toEpochDay()
                if (!habits.isDone(hb.id, day)) out += Reminder("habit:${hb.id}:$day", at, "🔥 " + hb.title, context.getString(R.string.rem_habit))
            }
        }
        out += prayerReminders(now, horizon, zone)
        // Kinds switched off in Settings → Notifications are not scheduled (phone-mode alarms are not notifications).
        val prefs = com.lifora.core.data.notify.NotificationCenter.prefs(context)
        return out.filter { r -> typeOf(r.key)?.let { prefs.enabled(it) } ?: true }.sortedBy { it.at }.take(80)
    }

    /** Prayer time notifications, and phone mode on / off around each prayer. */
    private fun prayerReminders(now: Long, horizon: Long, zone: ZoneId): List<Reminder> {
        val c = prayers.config.value
        if (!c.enabled) return emptyList()
        val out = ArrayList<Reminder>()
        val today = LocalDate.now(zone)
        (0..1).forEach { d ->
            val date = today.plusDays(d.toLong())
            prayers.times(date, c, zone).forEach { (p, t) ->
                if (p == com.lifora.core.model.prayer.Prayer.SUNRISE) return@forEach
                val at = t.atZone(zone).toInstant().toEpochMilli()
                if (p in c.notify && at in (now + 1)..horizon) {
                    out += Reminder("prayer:$p:$date", at, "🕌 " + context.getString(prayerName(p)), context.getString(R.string.rem_prayer_time, t.toLocalTime().toString()))
                }
                if (c.mode != PhoneMode.OFF) {
                    val end = at + c.modeMinutes * 60_000L
                    if (at in (now + 1)..horizon) out += Reminder("mode_on:$p:$date", at, "", "", ACTION_MODE_ON, c.mode.name)
                    if (end in (now + 1)..horizon) out += Reminder("mode_off:$p:$date", end, "", "", ACTION_MODE_OFF)
                }
            }
        }
        return out
    }

    private fun prayerName(p: com.lifora.core.model.prayer.Prayer): Int = when (p) {
        com.lifora.core.model.prayer.Prayer.FAJR -> R.string.prayer_fajr
        com.lifora.core.model.prayer.Prayer.SUNRISE -> R.string.prayer_sunrise
        com.lifora.core.model.prayer.Prayer.DHUHR -> R.string.prayer_dhuhr
        com.lifora.core.model.prayer.Prayer.ASR -> R.string.prayer_asr
        com.lifora.core.model.prayer.Prayer.MAGHRIB -> R.string.prayer_maghrib
        com.lifora.core.model.prayer.Prayer.ISHA -> R.string.prayer_isha
    }

    private fun nextTimes(hhmm: String, now: Long, horizon: Long, zone: ZoneId): List<Long> {
        val t = runCatching { LocalTime.parse(hhmm.trim().padStart(5, '0')) }.getOrNull() ?: return emptyList()
        val today = LocalDate.now(zone)
        return (0..2).map { today.plusDays(it.toLong()).atTime(t).atZone(zone).toInstant().toEpochMilli() }.filter { it in (now + 1)..horizon }
    }

    suspend fun reschedule() = lock.withLock {
        val am = context.getSystemService(AlarmManager::class.java) ?: return@withLock
        val old = prefs.getStringSet(KEYS, emptySet()).orEmpty()
        old.forEach { entry ->
            val (code, action) = entry.split('|').let { it[0].toInt() to (it.getOrNull(1) ?: ACTION) }
            am.cancel(PendingIntent.getBroadcast(context, code, Intent(context, ReminderReceiver::class.java).setAction(action), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        }
        val plan = runCatching { plan(System.currentTimeMillis()) }.getOrDefault(emptyList())
        val codes = HashSet<String>()
        plan.forEach { r ->
            val code = r.key.hashCode()
            codes += "$code|${r.action}"
            setAlarm(am, r.at, pending(code, r))
        }
        prefs.edit().putStringSet(KEYS, codes).apply()
    }

    /** On time even when the phone sleeps when exact alarms are allowed; otherwise as close as Android permits. */
    private fun setAlarm(am: AlarmManager, at: Long, pi: PendingIntent) {
        if (com.lifora.core.data.notify.NotificationCenter.canExact(context)) {
            runCatching { am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi) }.onFailure { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi) }
        } else {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        }
    }

    /** Snooze: the same reminder again in [minutes]. Kept outside the regular plan so a re-plan does not drop it. */
    fun snooze(key: String, title: String, text: String, minutes: Int = 10) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val r = Reminder("snooze:$key", System.currentTimeMillis() + minutes * 60_000L, title, text)
        val code = ("snooze:$key").hashCode()
        val i = Intent(context, ReminderReceiver::class.java).setAction(ACTION)
            .putExtra(EXTRA_TITLE, r.title).putExtra(EXTRA_TEXT, r.text).putExtra(EXTRA_ID, code).putExtra(EXTRA_KEY, key)
        setAlarm(am, r.at, PendingIntent.getBroadcast(context, code, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
    }

    private fun pending(code: Int, r: Reminder?): PendingIntent {
        val i = Intent(context, ReminderReceiver::class.java).setAction(r?.action ?: ACTION)
        if (r != null) i.putExtra(EXTRA_TITLE, r.title).putExtra(EXTRA_TEXT, r.text).putExtra(EXTRA_ID, code).putExtra(EXTRA_MODE, r.mode).putExtra(EXTRA_KEY, r.key)
        return PendingIntent.getBroadcast(context, code, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    companion object {
        const val ACTION = "com.lifora.REMINDER"
        const val EXTRA_TITLE = "title"
        const val EXTRA_TEXT = "text"
        const val EXTRA_ID = "id"
        const val EXTRA_MODE = "mode"
        const val EXTRA_KEY = "key"
        const val ACTION_DONE = "com.lifora.REMINDER_DONE"
        const val ACTION_SNOOZE = "com.lifora.REMINDER_SNOOZE"

        /** "task:<id>", "med:…", "habit:<id>:<day>", "prayer:…", "snooze:<key>" → the kind of notification. */
        fun typeOf(key: String): com.lifora.core.data.notify.NotifyType? = when (key.removePrefix("snooze:").substringBefore(':')) {
            "task" -> com.lifora.core.data.notify.NotifyType.TASKS
            "med" -> com.lifora.core.data.notify.NotifyType.MEDICINE
            "habit" -> com.lifora.core.data.notify.NotifyType.HABITS
            "prayer" -> com.lifora.core.data.notify.NotifyType.PRAYER
            else -> null
        }
        const val ACTION_MODE_ON = "com.lifora.MODE_ON"
        const val ACTION_MODE_OFF = "com.lifora.MODE_OFF"

        /** Puts the phone in [mode] and remembers how it was, so [restore] can put it back. */
        fun applyMode(context: Context, mode: String?) {
            val am = context.getSystemService(android.media.AudioManager::class.java) ?: return
            val nm = context.getSystemService(NotificationManager::class.java) ?: return
            val prefs = context.getSharedPreferences("phone_mode", Context.MODE_PRIVATE)
            if (!prefs.contains("ringer")) prefs.edit().putInt("ringer", am.ringerMode).putInt("filter", nm.currentInterruptionFilter).apply()
            val access = nm.isNotificationPolicyAccessGranted
            runCatching {
                when (mode) {
                    PhoneMode.DND.name -> if (access) nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY) else am.ringerMode = android.media.AudioManager.RINGER_MODE_VIBRATE
                    PhoneMode.SILENT.name -> am.ringerMode = if (access) android.media.AudioManager.RINGER_MODE_SILENT else android.media.AudioManager.RINGER_MODE_VIBRATE
                    else -> am.ringerMode = android.media.AudioManager.RINGER_MODE_VIBRATE
                }
            }
        }

        fun restore(context: Context) {
            val prefs = context.getSharedPreferences("phone_mode", Context.MODE_PRIVATE)
            if (!prefs.contains("ringer")) return
            val am = context.getSystemService(android.media.AudioManager::class.java)
            val nm = context.getSystemService(NotificationManager::class.java)
            runCatching {
                if (nm?.isNotificationPolicyAccessGranted == true) nm.setInterruptionFilter(prefs.getInt("filter", NotificationManager.INTERRUPTION_FILTER_ALL))
                am?.ringerMode = prefs.getInt("ringer", android.media.AudioManager.RINGER_MODE_NORMAL)
            }
            prefs.edit().clear().apply()
        }
        private const val KEYS = "codes"
        const val CHANNEL = "reminders"

        /** Shows a reminder through the notification center, with Done (tasks, habits) and Snooze buttons. */
        fun show(context: Context, id: Int, title: String, text: String, key: String = "") {
            val type = typeOf(key) ?: com.lifora.core.data.notify.NotifyType.TASKS
            val b = com.lifora.core.data.notify.NotificationCenter.builder(context, type).setContentTitle(title).setContentText(text)
                .setStyle(androidx.core.app.NotificationCompat.BigTextStyle().bigText(text))
                .setCategory(if (type == com.lifora.core.data.notify.NotifyType.PRAYER) androidx.core.app.NotificationCompat.CATEGORY_ALARM else androidx.core.app.NotificationCompat.CATEGORY_REMINDER)
            fun action(act: String, label: Int, req: Int) = PendingIntent.getBroadcast(
                context, id * 4 + req,
                Intent(context, ReminderReceiver::class.java).setAction(act).putExtra(EXTRA_KEY, key).putExtra(EXTRA_ID, id).putExtra(EXTRA_TITLE, title).putExtra(EXTRA_TEXT, text),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            ).let { androidx.core.app.NotificationCompat.Action(0, context.getString(label), it) }
            val base = key.removePrefix("snooze:")
            if (base.startsWith("task:") || base.startsWith("habit:")) b.addAction(action(ACTION_DONE, R.string.nt_done, 1))
            if (type != com.lifora.core.data.notify.NotifyType.PRAYER && key.isNotEmpty()) b.addAction(action(ACTION_SNOOZE, R.string.nt_snooze, 2))
            com.lifora.core.data.notify.NotificationCenter.post(context, type, id, b)
        }

        /** Briefings and summaries (no buttons). */
        fun showInfo(context: Context, type: com.lifora.core.data.notify.NotifyType, id: Int, title: String, text: String) {
            val b = com.lifora.core.data.notify.NotificationCenter.builder(context, type).setContentTitle(title).setContentText(text.lineSequence().first())
                .setStyle(androidx.core.app.NotificationCompat.BigTextStyle().bigText(text))
            com.lifora.core.data.notify.NotificationCenter.post(context, type, id, b)
        }
    }
}

/** Shows a due reminder, then plans the next ones. */
@AndroidEntryPoint
class ReminderReceiver : BroadcastReceiver() {
    @Inject lateinit var scheduler: ReminderScheduler
    @Inject lateinit var records: RecordRepository
    @Inject lateinit var habits: HabitRepository

    @Inject
    @ApplicationScope
    lateinit var scope: CoroutineScope

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ReminderScheduler.ACTION_MODE_ON -> ReminderScheduler.applyMode(context, intent.getStringExtra(ReminderScheduler.EXTRA_MODE))
            ReminderScheduler.ACTION_MODE_OFF -> ReminderScheduler.restore(context)
        }
        val id = intent.getIntExtra(ReminderScheduler.EXTRA_ID, 0)
        val key = intent.getStringExtra(ReminderScheduler.EXTRA_KEY).orEmpty()
        val title = intent.getStringExtra(ReminderScheduler.EXTRA_TITLE).orEmpty()
        val text = intent.getStringExtra(ReminderScheduler.EXTRA_TEXT).orEmpty()
        if (intent.action == ReminderScheduler.ACTION) ReminderScheduler.show(context, id, title, text, key)
        val done = goAsync()
        scope.launch {
            try {
                when (intent.action) {
                    ReminderScheduler.ACTION_DONE -> {
                        androidx.core.app.NotificationManagerCompat.from(context).cancel(id)
                        val base = key.removePrefix("snooze:")
                        val parts = base.split(':')
                        when (parts.firstOrNull()) {
                            "task" -> parts.getOrNull(1)?.let { records.setTaskDone(it, true) }
                            "habit" -> parts.getOrNull(1)?.let { h -> if (!habits.isDone(h)) habits.toggle(h) }
                        }
                    }
                    ReminderScheduler.ACTION_SNOOZE -> {
                        androidx.core.app.NotificationManagerCompat.from(context).cancel(id)
                        scheduler.snooze(key.removePrefix("snooze:"), title, text)
                    }
                }
                scheduler.reschedule()
            } finally {
                done.finish()
            }
        }
    }
}
