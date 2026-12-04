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
data class Reminder(val key: String, val at: Long, val title: String, val text: String)

/**
 * Timed reminders for tasks (with a time), medicines and habits. Everything due in the next 36 hours gets its own
 * alarm; the list is rebuilt when those records change, after each alarm, after a restart and once a day.
 */
@Singleton
class ReminderScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
    private val records: RecordRepository,
    private val habits: HabitRepository,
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
        return out.sortedBy { it.at }.take(60)
    }

    private fun nextTimes(hhmm: String, now: Long, horizon: Long, zone: ZoneId): List<Long> {
        val t = runCatching { LocalTime.parse(hhmm.trim().padStart(5, '0')) }.getOrNull() ?: return emptyList()
        val today = LocalDate.now(zone)
        return (0..2).map { today.plusDays(it.toLong()).atTime(t).atZone(zone).toInstant().toEpochMilli() }.filter { it in (now + 1)..horizon }
    }

    suspend fun reschedule() = lock.withLock {
        val am = context.getSystemService(AlarmManager::class.java) ?: return@withLock
        val old = prefs.getStringSet(KEYS, emptySet()).orEmpty()
        old.forEach { code -> am.cancel(pending(code.toInt(), null)) }
        val plan = runCatching { plan(System.currentTimeMillis()) }.getOrDefault(emptyList())
        val codes = HashSet<String>()
        plan.forEach { r ->
            val code = r.key.hashCode()
            codes += code.toString()
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, r.at, pending(code, r))
        }
        prefs.edit().putStringSet(KEYS, codes).apply()
    }

    private fun pending(code: Int, r: Reminder?): PendingIntent {
        val i = Intent(context, ReminderReceiver::class.java).setAction(ACTION)
        if (r != null) i.putExtra(EXTRA_TITLE, r.title).putExtra(EXTRA_TEXT, r.text).putExtra(EXTRA_ID, code)
        return PendingIntent.getBroadcast(context, code, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    companion object {
        const val ACTION = "com.lifora.REMINDER"
        const val EXTRA_TITLE = "title"
        const val EXTRA_TEXT = "text"
        const val EXTRA_ID = "id"
        private const val KEYS = "codes"
        const val CHANNEL = "reminders"

        fun show(context: Context, id: Int, title: String, text: String) {
            if (Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) return
            if (Build.VERSION.SDK_INT >= 26) {
                context.getSystemService(NotificationManager::class.java)
                    .createNotificationChannel(NotificationChannel(CHANNEL, context.getString(R.string.rem_channel), NotificationManager.IMPORTANCE_HIGH))
            }
            val launch = context.packageManager.getLaunchIntentForPackage(context.packageName)
            val pi = launch?.let { PendingIntent.getActivity(context, 3, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT) }
            val n = NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_popup_reminder)
                .setContentTitle(title)
                .setContentText(text)
                .setContentIntent(pi)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .build()
            runCatching { NotificationManagerCompat.from(context).notify(id, n) }
        }
    }
}

/** Shows a due reminder, then plans the next ones. */
@AndroidEntryPoint
class ReminderReceiver : BroadcastReceiver() {
    @Inject lateinit var scheduler: ReminderScheduler

    @Inject
    @ApplicationScope
    lateinit var scope: CoroutineScope

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ReminderScheduler.ACTION) {
            ReminderScheduler.show(
                context, intent.getIntExtra(ReminderScheduler.EXTRA_ID, 0),
                intent.getStringExtra(ReminderScheduler.EXTRA_TITLE).orEmpty(), intent.getStringExtra(ReminderScheduler.EXTRA_TEXT).orEmpty(),
            )
        }
        val done = goAsync()
        scope.launch {
            try {
                scheduler.reschedule()
            } finally {
                done.finish()
            }
        }
    }
}
