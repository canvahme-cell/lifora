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
data class Reminder(
    val key: String, val at: Long, val title: String, val text: String, val action: String = ReminderScheduler.ACTION, val mode: String? = null,
    /** Keeps reminding until answered (important tasks, medicines). */
    val insist: Boolean = false,
    /** AlertStyle name, or "" for the kind's default. */
    val alert: String = "",
)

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
            val data = runCatching { t.typed<TaskData>() }.getOrDefault(TaskData())
            if (data.remindAtTime && t.doneAt == null && due in now..horizon) {
                val call = data.phone.isNotBlank()
                out += Reminder(
                    (if (call) "call:" else "task:") + t.id, due, (if (call) "📞 " else "✓ ") + t.title,
                    if (call) context.getString(R.string.rem_call, data.phone) else context.getString(R.string.rem_task),
                    insist = data.insist, alert = data.alert?.name.orEmpty(),
                )
            }
        }
        records.observeKind(RecordKind.HEALTH).first().forEach { h ->
            val data = runCatching { h.typed<HealthData>() }.getOrNull() ?: return@forEach
            data.medicines.filter { it.remind && it.name.isNotBlank() }.forEach { m ->
                // With the dose buttons, the n-th time belongs to the n-th time of day that has a dose.
                val slots = m.amounts.withIndex().filter { it.value > 0 }.map { it.value }
                m.times.forEachIndexed { ti, time ->
                    val howMuch = slots.getOrNull(ti)?.takeIf { m.times.size == slots.size }?.let { v ->
                        com.lifora.core.model.records.Dose.amount(v) + (unitName(m.unit)?.let { " $it" } ?: "")
                    }
                    val meal = when (m.meal) { "before" -> context.getString(R.string.med_before); "after" -> context.getString(R.string.med_after); "empty" -> context.getString(R.string.med_empty); else -> null }
                    nextTimes(time, now, horizon, zone).forEach { at ->
                        if (at <= (m.until ?: Long.MAX_VALUE - 86_400_000L) + 86_400_000L) {
                            out += Reminder("med:${h.id}:${m.name}:$time:$at", at, "💊 " + m.name + (howMuch?.let { " — $it" } ?: ""), listOfNotNull(meal, m.dose, h.title).filter { it.isNotBlank() }.joinToString(" · "), insist = m.insist, alert = m.alert?.name.orEmpty())
                        }
                    }
                }
            }
        }
        records.observeKind(RecordKind.HABIT).first().forEach { hb ->
            val data = runCatching { hb.typed<HabitData>() }.getOrNull() ?: return@forEach
            data.times().forEach { time ->
                nextTimes(time, now, horizon, zone).forEach { at ->
                    val day = Instant.ofEpochMilli(at).atZone(zone).toLocalDate().toEpochDay()
                    if (data.dueOn(day) && !data.dayLog(day).skipped && !habits.isDone(hb.id, day)) {
                        // A dua habit says which dua; each habit rings the way it was set (alarm, card, notification…).
                        val text = data.duaId.takeIf { it.isNotBlank() }?.let { com.lifora.core.model.records.DuaLibrary.byId(it) }
                            ?.let { d -> d.steps.first().say.take(80) } ?: context.getString(R.string.rem_habit)
                        out += Reminder("habit:${hb.id}:$day:$time", at, (data.icon.ifBlank { "🔥" }) + " " + hb.title, text, alert = data.alert)
                    }
                }
            }
        }
        // Nothing rings during a jamaat: alarms from 5 minutes before to 15 after it move to just after.
        val held = out.map { r -> prayers.heldUntil(r.at, zone).let { h -> if (h == r.at) r else r.copy(at = h) } }
        out.clear(); out += held
        out += prayerReminders(now, horizon, zone)
        // The lock-screen card changes at midnight and as each prayer passes.
        if (com.lifora.core.data.notify.TodayCard.enabled(context)) {
            val today = LocalDate.now(zone)
            out += Reminder("today:${today.plusDays(1)}", today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() + 60_000, "", "", ACTION_REPLAN)
            prayers.times(today, prayers.config.value, zone).forEach { (p, t) ->
                val ms = t.atZone(zone).toInstant().toEpochMilli() + 60_000
                if (ms in (now + 1)..horizon) out += Reminder("today:$p:$today", ms, "", "", ACTION_REPLAN)
            }
        }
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
                val name = context.getString(prayerName(p))
                if (p in c.notify) {
                    // Three moments, each with its own way to ring: the time starts, the azan, and before the jamaat.
                    if (c.atStart.isNotBlank() && at in (now + 1)..horizon) {
                        out += Reminder("prayer:$p:$date", at, "🕌 $name", context.getString(R.string.rem_prayer_time, t.toLocalTime().toString()), alert = c.atStart)
                    }
                    com.lifora.core.model.prayer.PrayerEvents.at(t, c.azan[p].orEmpty())?.let { az ->
                        val ms = az.atZone(zone).toInstant().toEpochMilli()
                        if (c.atAzan.isNotBlank() && ms in (now + 1)..horizon) {
                            out += Reminder("azan:$p:$date", ms, "🕌 " + context.getString(R.string.rem_azan, name), az.toLocalTime().toString(), alert = c.atAzan)
                        }
                    }
                    com.lifora.core.model.prayer.PrayerEvents.at(t, c.jamaatSlot(p, date))?.let { j ->
                        val ms = j.minusMinutes(c.jamaatBefore.toLong()).atZone(zone).toInstant().toEpochMilli()
                        val friday = p == com.lifora.core.model.prayer.Prayer.DHUHR && date.dayOfWeek == java.time.DayOfWeek.FRIDAY
                        val jName = if (friday) context.getString(R.string.rem_jumuah) else name
                        val where = c.activeMosque?.name?.let { " · $it" }.orEmpty()
                        if (c.beforeJamaat.isNotBlank() && ms in (now + 1)..horizon) {
                            out += Reminder("jamaat:$p:$date", ms, "🕌 " + context.getString(R.string.rem_jamaat, jName, c.jamaatBefore), j.toLocalTime().toString() + where, alert = c.beforeJamaat)
                        }
                        // Time to leave: the walk to the mosque plus five minutes to settle in.
                        if (c.atLeave.isNotBlank() && c.walk > 0) {
                            val leave = j.minusMinutes(c.walk + 5L).atZone(zone).toInstant().toEpochMilli()
                            if (leave in (now + 1)..horizon) {
                                out += Reminder("leave:$p:$date", leave, "🚶 " + context.getString(R.string.rem_leave, jName), context.getString(R.string.rem_leave_text, j.toLocalTime().toString(), c.walk) + where, alert = c.atLeave)
                            }
                        }
                    }
                }
                // Ramadan: before Sehri ends (Fajr starts) and at Iftar (Maghrib).
                if (c.isRamadan(date)) {
                    if (p == com.lifora.core.model.prayer.Prayer.FAJR && c.atSehri.isNotBlank()) {
                        val ms = at - c.sehriBefore * 60_000L
                        if (ms in (now + 1)..horizon) out += Reminder("sehri:$date", ms, "🌙 " + context.getString(R.string.rem_sehri, c.sehriBefore), t.toLocalTime().toString(), alert = c.atSehri)
                    }
                    if (p == com.lifora.core.model.prayer.Prayer.MAGHRIB && c.atIftar.isNotBlank() && at in (now + 1)..horizon) {
                        out += Reminder("iftar:$date", at, "🌙 " + context.getString(R.string.rem_iftar), t.toLocalTime().toString(), alert = c.atIftar)
                    }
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

    suspend fun reschedule() {
        // Automatic prayer location: a fresh GPS reading every few hours, so times follow you when you travel.
        runCatching { prayers.refreshLocation() }
        reschedulePlan()
    }

    private suspend fun reschedulePlan() = lock.withLock {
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
        runCatching { todayCard() }
    }

    /** The lock-screen card: prayer times (next jamaat) and today's open tasks. */
    private suspend fun todayCard() {
        if (!com.lifora.core.data.notify.TodayCard.enabled(context)) return
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val now = java.time.LocalDateTime.now(zone)
        val c = prayers.config.value
        val fmt = java.time.format.DateTimeFormatter.ofPattern("h:mm")
        val times = prayers.times(today, c, zone).filterKeys { it != com.lifora.core.model.prayer.Prayer.SUNRISE }
        // The next jamaat still to come today is shown beside its prayer.
        val nextJamaat = times.entries.mapNotNull { (p, t) -> com.lifora.core.model.prayer.PrayerEvents.at(t, c.jamaatSlot(p, today))?.let { p to it } }
            .firstOrNull { it.second.isAfter(now) }
        val line = times.entries.joinToString(" · ") { (p, t) ->
            context.getString(prayerName(p)) + " " + t.format(fmt) +
                (nextJamaat?.takeIf { it.first == p }?.let { " (" + context.getString(R.string.today_jamaat, it.second.format(fmt)) + ")" } ?: "")
        }
        val end = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val tasks = records.observeKind(RecordKind.TASK).first().filter { it.doneAt == null && it.parentId == null && (it.dueAt ?: Long.MAX_VALUE) < end }
            .sortedBy { it.dueAt }.map { t ->
                val d = runCatching { t.typed<TaskData>() }.getOrNull()
                (if (d?.remindAtTime == true) Instant.ofEpochMilli(t.dueAt!!).atZone(zone).toLocalTime().format(fmt) + " " else "") + t.title
            }
        com.lifora.core.data.notify.TodayCard.show(context, "🗓 " + context.getString(R.string.today_title), "🕌 $line", tasks)
    }

    /** On time even when the phone sleeps when exact alarms are allowed; otherwise as close as Android permits. */
    private fun setAlarm(am: AlarmManager, at: Long, pi: PendingIntent) {
        if (com.lifora.core.data.notify.NotificationCenter.canExact(context)) {
            runCatching { am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi) }.onFailure { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi) }
        } else {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        }
    }

    /**
     * "Later": the same reminder again in [minutes]. Kept outside the regular plan so a re-plan does not drop it. An
     * insisting reminder stops repeating until then, and starts again after it.
     */
    fun snooze(key: String, title: String, text: String, minutes: Int = 10, alert: String = "") {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val base = key.removePrefix("snooze:")
        val at = System.currentTimeMillis() + minutes.coerceIn(1, 24 * 60) * 60_000L
        val active = insist.get(base)
        cancelNag(base)
        if (active != null) insist.put(com.lifora.core.model.records.Insist.snoozed(active, at))
        val code = ("snooze:$base").hashCode()
        val i = Intent(context, ReminderReceiver::class.java).setAction(ACTION)
            .putExtra(EXTRA_TITLE, title).putExtra(EXTRA_TEXT, text).putExtra(EXTRA_ID, code).putExtra(EXTRA_KEY, "snooze:$base")
            .putExtra(EXTRA_INSIST, active != null).putExtra(EXTRA_ALERT, alert)
        setAlarm(am, at, PendingIntent.getBroadcast(context, code, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
    }

    private val insist = InsistStore(context)

    /** A one-off notification at [at] (e.g. "focus time is over"), outside the regular plan. */
    fun notifyAt(key: String, title: String, text: String, at: Long) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val code = key.hashCode()
        val i = Intent(context, ReminderReceiver::class.java).setAction(ACTION)
            .putExtra(EXTRA_TITLE, title).putExtra(EXTRA_TEXT, text).putExtra(EXTRA_ID, code).putExtra(EXTRA_KEY, key)
        setAlarm(am, at, PendingIntent.getBroadcast(context, code, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
    }

    fun cancelNotifyAt(key: String) {
        val i = Intent(context, ReminderReceiver::class.java).setAction(ACTION)
        context.getSystemService(AlarmManager::class.java)?.cancel(PendingIntent.getBroadcast(context, key.hashCode(), i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
    }

    /** An important reminder was shown: remind again every few minutes until it is answered. */
    fun startInsist(key: String, title: String, text: String, alert: String = "") {
        val base = key.removePrefix("snooze:")
        val s = com.lifora.core.model.records.InsistState(base, title, text, System.currentTimeMillis(), alert = alert)
        insist.put(s)
        nagNext(s)
    }

    /** A repeat came: show it again and plan the next, or stop and say it was missed. Returns false when nothing is waiting. */
    fun nag(key: String): Boolean {
        val s = insist.get(key) ?: return false
        val next = s.copy(count = s.count + 1)
        insist.put(next)
        // A ringing alarm rings again by itself until answered; only a plain reminder is shown again.
        if (!RingingStore.hasKey(context, key)) show(context, key.hashCode(), s.title, s.text, key, insisting = true, repeat = next.count, alert = s.alert)
        nagNext(next)
        return true
    }

    private fun nagNext(s: com.lifora.core.model.records.InsistState) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val p = com.lifora.core.data.notify.NotificationCenter.prefs(context)
        when (val n = com.lifora.core.model.records.Insist.next(s, System.currentTimeMillis(), p.insistEvery, p.insistFor)) {
            is com.lifora.core.model.records.Insist.Next.RemindAt -> setAlarm(am, n.at, nagIntent(s.key))
            com.lifora.core.model.records.Insist.Next.Missed -> {
                insist.remove(s.key)
                // An alarm still waiting for an answer is not missed: it keeps ringing in rounds.
                if (RingingStore.hasKey(context, s.key)) return
                val type = typeOf(s.key) ?: com.lifora.core.data.notify.NotifyType.TASKS
                com.lifora.core.data.notify.NotificationCenter.post(
                    context, type, s.key.hashCode(),
                    com.lifora.core.data.notify.NotificationCenter.builder(context, type).setContentTitle(context.getString(R.string.nt_missed, s.title)).setContentText(s.text),
                )
            }
        }
    }

    /** Done / taken: no more repeats. */
    fun stopInsist(key: String) {
        val base = key.removePrefix("snooze:")
        insist.remove(base)
        cancelNag(base)
    }

    private fun nagIntent(base: String): PendingIntent = PendingIntent.getBroadcast(
        context, ("nag:$base").hashCode(),
        Intent(context, ReminderReceiver::class.java).setAction(ACTION_NAG).putExtra(EXTRA_KEY, base),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun cancelNag(base: String) {
        context.getSystemService(AlarmManager::class.java)?.cancel(nagIntent(base))
    }

    private fun pending(code: Int, r: Reminder?): PendingIntent {
        val i = Intent(context, ReminderReceiver::class.java).setAction(r?.action ?: ACTION)
        if (r != null) {
            i.putExtra(EXTRA_TITLE, r.title).putExtra(EXTRA_TEXT, r.text).putExtra(EXTRA_ID, code).putExtra(EXTRA_MODE, r.mode).putExtra(EXTRA_KEY, r.key)
                .putExtra(EXTRA_INSIST, r.insist).putExtra(EXTRA_ALERT, r.alert)
        }
        return PendingIntent.getBroadcast(context, code, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    private fun unitName(u: String): String? = when (u) {
        "tablet" -> context.getString(R.string.med_u_tablet)
        "capsule" -> context.getString(R.string.med_u_capsule)
        "spoon" -> context.getString(R.string.med_u_spoon)
        "ml" -> "ml"
        "drop" -> context.getString(R.string.med_u_drop)
        "puff" -> context.getString(R.string.med_u_puff)
        "injection" -> context.getString(R.string.med_u_injection)
        else -> null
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
        const val ACTION_NAG = "com.lifora.REMINDER_NAG"
        const val EXTRA_INSIST = "insist"
        const val EXTRA_MINUTES = "minutes"
        const val EXTRA_REPEAT = "repeat"
        const val EXTRA_ALERT = "alert"
        const val ACTION_STOP_SOUND = "com.lifora.REMINDER_STOP_SOUND"

        /** Which alarm sound a reminder uses. */
        fun soundKind(key: String): String = when (key.removePrefix("snooze:").substringBefore(':')) {
            "med" -> "MEDICINE"
            "call" -> "CALL"
            "azan", "sehri", "iftar" -> "AZAN"
            "jamaat", "leave" -> "JAMAAT"
            else -> "TASKS"
        }

        /** The style a reminder rings with: its own, else the kind's default. */
        fun styleOf(context: Context, key: String, alert: String): com.lifora.core.model.records.AlertStyle =
            com.lifora.core.model.records.AlertStyle.entries.firstOrNull { it.name == alert }
                ?: (typeOf(key)?.let { com.lifora.core.data.notify.NotificationCenter.defaultAlert(context, it) } ?: com.lifora.core.model.records.AlertStyle.SOUND)

        /** The reminder card shown over the screen (lives in the app module). */
        const val POPUP_CLASS = "com.lifora.app.ReminderPopupActivity"

        fun popupIntent(context: Context, id: Int, key: String, title: String, text: String): Intent =
            Intent().setClassName(context.packageName, POPUP_CLASS)
                .putExtra(EXTRA_ID, id).putExtra(EXTRA_KEY, key).putExtra(EXTRA_TITLE, title).putExtra(EXTRA_TEXT, text)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS)

        /** "task:<id>", "med:…", "habit:<id>:<day>", "prayer:…", "snooze:<key>" → the kind of notification. */
        fun typeOf(key: String): com.lifora.core.data.notify.NotifyType? = when (key.removePrefix("snooze:").substringBefore(':')) {
            "task", "call" -> com.lifora.core.data.notify.NotifyType.TASKS
            "azan", "jamaat", "leave", "sehri", "iftar" -> com.lifora.core.data.notify.NotifyType.PRAYER
            "med" -> com.lifora.core.data.notify.NotifyType.MEDICINE
            "habit" -> com.lifora.core.data.notify.NotifyType.HABITS
            "prayer" -> com.lifora.core.data.notify.NotifyType.PRAYER
            else -> null
        }
        /** Only plans again (and refreshes the lock-screen card). */
        const val ACTION_REPLAN = "com.lifora.REPLAN"

        fun requestReschedule(context: Context) {
            context.sendBroadcast(Intent(context, ReminderReceiver::class.java).setAction(ACTION_REPLAN))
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
        fun show(context: Context, id: Int, title: String, text: String, key: String = "", insisting: Boolean = false, repeat: Int = 1, alert: String = "") {
            val type = typeOf(key) ?: com.lifora.core.data.notify.NotifyType.TASKS
            val shownText = if (repeat > 1) context.getString(R.string.nt_repeat, repeat) + (if (text.isNotBlank()) " · $text" else "") else text
            val style = styleOf(context, key, alert)
            val center = com.lifora.core.data.notify.NotificationCenter
            val p = center.prefs(context)
            if (!p.enabled(type) || !center.canPost(context)) return
            val quiet = p.inQuiet(java.time.LocalTime.now()) && !(type.bypassesQuiet && p.prayerMedicineInQuiet)
            // A full alarm: rings with its own sound until answered (not during quiet hours or a focus session).
            if (style == com.lifora.core.model.records.AlertStyle.ALARM && !quiet && center.focusUntil(context) < System.currentTimeMillis()) {
                if (AlarmService.start(context, id, key, title, shownText, center.sound(context, soundKind(key)))) return
            }
            val b = com.lifora.core.data.notify.NotificationCenter.builder(context, type).setContentTitle(title).setContentText(shownText)
                .setStyle(androidx.core.app.NotificationCompat.BigTextStyle().bigText(shownText))
                .setCategory(
                    if (type == com.lifora.core.data.notify.NotifyType.PRAYER || insisting) androidx.core.app.NotificationCompat.CATEGORY_ALARM
                    else androidx.core.app.NotificationCompat.CATEGORY_REMINDER,
                )
            fun action(act: String, label: Int, req: Int) = PendingIntent.getBroadcast(
                context, id * 4 + req,
                Intent(context, ReminderReceiver::class.java).setAction(act).putExtra(EXTRA_KEY, key).putExtra(EXTRA_ID, id).putExtra(EXTRA_TITLE, title).putExtra(EXTRA_TEXT, text)
                    .putExtra(EXTRA_ALERT, alert),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            ).let { androidx.core.app.NotificationCompat.Action(0, context.getString(label), it) }
            val base = key.removePrefix("snooze:")
            if (base.startsWith("task:") || base.startsWith("habit:")) b.addAction(action(ACTION_DONE, R.string.nt_done, 1))
            if (base.startsWith("med:")) b.addAction(action(ACTION_DONE, R.string.nt_taken, 1))
            if (base.startsWith("prayer:") || base.startsWith("jamaat:")) b.addAction(action(ACTION_DONE, R.string.nt_prayed, 1))
            if (type != com.lifora.core.data.notify.NotifyType.PRAYER && key.isNotEmpty()) {
                b.addAction(action(ACTION_SNOOZE, R.string.nt_snooze, 2))
                // "Other time": the card with 5 / 10 / 20 / 30 minutes or a time of your own.
                val card = PendingIntent.getActivity(context, id * 4 + 3, popupIntent(context, id, key, title, text), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
                b.addAction(androidx.core.app.NotificationCompat.Action(0, context.getString(R.string.nt_other_time), card))
                if (insisting && com.lifora.core.data.notify.NotificationCenter.canFullScreen(context)) b.setFullScreenIntent(card, true)
            }
            // The reminder card over the screen: always for POPUP, for SOUND when the user turned the card on.
            val canCard = key.isNotEmpty() && type != com.lifora.core.data.notify.NotifyType.PRAYER
            val overlay = com.lifora.core.data.notify.NotificationCenter.canOverlay(context)
            val card = canCard && (style == com.lifora.core.model.records.AlertStyle.POPUP || (style == com.lifora.core.model.records.AlertStyle.SOUND && p.popupOverApps)) &&
                (overlay || style == com.lifora.core.model.records.AlertStyle.POPUP)
            // With the card, Lifora's own chime replaces the notification sound (not in quiet hours).
            if (style == com.lifora.core.model.records.AlertStyle.SILENT || card) b.setSilent(true)
            if (card && !overlay && com.lifora.core.data.notify.NotificationCenter.canFullScreen(context)) {
                // No "display over other apps": Android shows the card itself as a full-screen notification.
                b.setFullScreenIntent(PendingIntent.getActivity(context, id * 4 + 3, popupIntent(context, id, key, title, shownText), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT), true)
            }
            val shown = com.lifora.core.data.notify.NotificationCenter.post(context, type, id, b)
            if (shown && card) {
                if (!quiet) com.lifora.core.data.notify.ReminderChime.play(context)
                if (overlay) runCatching { context.startActivity(popupIntent(context, id, key, title, shownText)) }
            }
        }

        /** Briefings and summaries (no buttons). */
        fun showInfo(context: Context, type: com.lifora.core.data.notify.NotifyType, id: Int, title: String, text: String, quick: String? = null) {
            val b = com.lifora.core.data.notify.NotificationCenter.builder(context, type).setContentTitle(title).setContentText(text.lineSequence().first())
                .setStyle(androidx.core.app.NotificationCompat.BigTextStyle().bigText(text))
            // Opens one screen of the app ("lifora://quick/<quick>"), e.g. the weekly review.
            quick?.let { q ->
                context.packageManager.getLaunchIntentForPackage(context.packageName)?.let { launch ->
                    val i = launch.setAction("com.lifora.app.QUICK").setData(android.net.Uri.parse("lifora://quick/$q"))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    b.setContentIntent(PendingIntent.getActivity(context, id, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
                }
            }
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
    @Inject lateinit var log: com.lifora.core.data.records.DailyLogRepository
    @Inject lateinit var prayerSettings: PrayerSettings

    @Inject
    @ApplicationScope
    lateinit var scope: CoroutineScope

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            runCatching { com.lifora.core.data.notify.EmergencyCard.refresh(context) }
            // Alarms nobody answered before the restart ring again soon.
            runCatching { AlarmService.resume(context) }
        }
        when (intent.action) {
            AlarmService.ACTION_REPOST -> { AlarmService.repost(context, intent.getIntExtra(ReminderScheduler.EXTRA_ID, 0)); return }
            AlarmService.ACTION_RERING -> { AlarmService.rering(context, intent.getIntExtra(ReminderScheduler.EXTRA_ID, 0)); return }
        }
        when (intent.action) {
            ReminderScheduler.ACTION_MODE_ON -> ReminderScheduler.applyMode(context, intent.getStringExtra(ReminderScheduler.EXTRA_MODE))
            ReminderScheduler.ACTION_MODE_OFF -> ReminderScheduler.restore(context)
        }
        val id = intent.getIntExtra(ReminderScheduler.EXTRA_ID, 0)
        val key = intent.getStringExtra(ReminderScheduler.EXTRA_KEY).orEmpty()
        val title = intent.getStringExtra(ReminderScheduler.EXTRA_TITLE).orEmpty()
        val text = intent.getStringExtra(ReminderScheduler.EXTRA_TEXT).orEmpty()
        val insisting = intent.getBooleanExtra(ReminderScheduler.EXTRA_INSIST, false)
        val alert = intent.getStringExtra(ReminderScheduler.EXTRA_ALERT).orEmpty()
        val prayerKey = key.substringAfter("snooze:").let { k -> k.startsWith("prayer:") || k.startsWith("azan:") || k.startsWith("jamaat:") || k.startsWith("leave:") || k.startsWith("sehri:") || k.startsWith("iftar:") || k.startsWith("mode_") }
        if ((intent.action == ReminderScheduler.ACTION || intent.action == ReminderScheduler.ACTION_NAG) && !prayerKey) {
            val now = System.currentTimeMillis()
            val until = prayerSettings.heldUntil(now)
            if (until > now) {
                // During the jamaat: the same alarm again right after it.
                val am = context.getSystemService(android.app.AlarmManager::class.java)
                val pi = PendingIntent.getBroadcast(context, (key + ":held").hashCode(), Intent(intent).setClass(context, ReminderReceiver::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
                runCatching { am?.setExactAndAllowWhileIdle(android.app.AlarmManager.RTC_WAKEUP, until, pi) }.onFailure { am?.setAndAllowWhileIdle(android.app.AlarmManager.RTC_WAKEUP, until, pi) }
                return
            }
        }
        if (intent.action == ReminderScheduler.ACTION) {
            ReminderScheduler.show(context, id, title, text, key, insisting = insisting, alert = alert)
            if (insisting) scheduler.startInsist(key, title, text, alert)
        }
        // An answer stops that alarm only; others keep ringing.
        if (intent.action in setOf(ReminderScheduler.ACTION_DONE, ReminderScheduler.ACTION_SNOOZE, ReminderScheduler.ACTION_STOP_SOUND)) {
            AlarmService.stop(context, id)
            androidx.core.app.NotificationManagerCompat.from(context).cancel(id)
        }
        if (intent.action == ReminderScheduler.ACTION_STOP_SOUND) return
        if (intent.action == ReminderScheduler.ACTION_NAG) {
            scheduler.nag(key)
            return
        }
        val done = goAsync()
        scope.launch {
            try {
                when (intent.action) {
                    ReminderScheduler.ACTION_DONE -> {
                        androidx.core.app.NotificationManagerCompat.from(context).cancel(id)
                        scheduler.stopInsist(key)
                        val base = key.removePrefix("snooze:")
                        val parts = base.split(':')
                        when (parts.firstOrNull()) {
                            "task", "call" -> parts.getOrNull(1)?.let { records.setTaskDone(it, true) }.also { refreshTodayWidget(context) }
                            "habit" -> parts.getOrNull(1)?.let { h -> if (!habits.isDone(h)) habits.toggle(h) }
                            // "med:<record>:<name>:<time>:<at>" and "prayer:<PRAYER>:<date>": kept in the daily log.
                            "med" -> parts.getOrNull(2)?.let { name ->
                                val slot = parts.getOrNull(3).orEmpty() + ":" + parts.getOrNull(4).orEmpty()
                                val rid = parts.getOrNull(1).orEmpty()
                                val amount = records.get(rid)?.let { r -> runCatching { r.typed<com.lifora.core.model.records.HealthData>() }.getOrNull() }
                                    ?.medicines?.firstOrNull { it.name == name }?.let { com.lifora.core.model.records.MedStock.amountAt(it, slot) } ?: 1.0
                                log.dose(rid, name, slot, amount, scheduledAt = parts.getOrNull(5)?.toLongOrNull())
                                log.useStock(parts.getOrNull(1).orEmpty(), name, parts.getOrNull(3).orEmpty() + ":" + parts.getOrNull(4).orEmpty())?.let { m ->
                                    ReminderScheduler.showInfo(
                                        context, com.lifora.core.data.notify.NotifyType.MEDICINE, ("low:" + m.name).hashCode(),
                                        context.getString(R.string.med_low_title, m.name),
                                        context.getString(R.string.med_low_text, com.lifora.core.model.records.Dose.amount(m.stock ?: 0.0), m.daysLeft() ?: 0),
                                    )
                                }
                            }
                            "prayer", "jamaat" -> parts.getOrNull(1)?.let { log.prayed(it, title.ifBlank { "🕌 $it" }) }
                        }
                    }
                    ReminderScheduler.ACTION_SNOOZE -> {
                        androidx.core.app.NotificationManagerCompat.from(context).cancel(id)
                        scheduler.snooze(key.removePrefix("snooze:"), title, text, intent.getIntExtra(ReminderScheduler.EXTRA_MINUTES, 10), alert)
                    }
                }
                scheduler.reschedule()
            } finally {
                done.finish()
            }
        }
    }
}

/** Asks the home-screen Today widget (in the app module) to redraw, e.g. after a task was ticked. */
internal fun refreshTodayWidget(context: Context) {
    listOf("com.lifora.app.widget.TodayWidget", "com.lifora.app.widget.AgendaWidget", "com.lifora.app.widget.BazarWidget", "com.lifora.app.widget.PrayerWidget").forEach { name ->
        runCatching {
            val component = android.content.ComponentName(context.packageName, name)
            val ids = android.appwidget.AppWidgetManager.getInstance(context).getAppWidgetIds(component)
            if (ids.isNotEmpty()) {
                context.sendBroadcast(
                    Intent(android.appwidget.AppWidgetManager.ACTION_APPWIDGET_UPDATE).setComponent(component)
                        .putExtra(android.appwidget.AppWidgetManager.EXTRA_APPWIDGET_IDS, ids),
                )
            }
        }
    }
}
