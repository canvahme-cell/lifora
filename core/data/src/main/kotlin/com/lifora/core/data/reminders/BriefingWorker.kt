package com.lifora.core.data.reminders

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.lifora.core.data.R
import com.lifora.core.data.finance.FinanceRepository
import com.lifora.core.data.finance.LedgerRepository
import com.lifora.core.data.finance.PlanningRepository
import com.lifora.core.data.finance.TransactionRepository
import com.lifora.core.data.records.HabitRepository
import com.lifora.core.data.records.RecordRepository
import com.lifora.core.model.finance.DueDirection
import com.lifora.core.model.finance.Reports
import com.lifora.core.model.finance.TxnType
import com.lifora.core.model.records.RecordKind
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.flow.first
import java.math.BigDecimal
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import java.util.concurrent.TimeUnit

/** Morning briefing (today) and Friday-evening weekly review, built from the user's own data on the phone. */
@HiltWorker
class BriefingWorker @AssistedInject constructor(
    @Assisted private val context: Context,
    @Assisted params: WorkerParameters,
    private val records: RecordRepository,
    private val ledger: LedgerRepository,
    private val planning: PlanningRepository,
    private val finance: FinanceRepository,
    private val txns: TransactionRepository,
    private val habits: HabitRepository,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        if (inputData.getBoolean(KEY_NIGHT, false)) {
            if (!nightOn(context) || !com.lifora.core.data.notify.NotificationCenter.prefs(context).enabled(com.lifora.core.data.notify.NotifyType.BRIEFING)) return Result.success()
            val (t, l) = night()
            ReminderScheduler.showInfo(context, com.lifora.core.data.notify.NotifyType.BRIEFING, 7703, t, l.joinToString("\n"), "journal")
            return Result.success()
        }
        val weekly = inputData.getBoolean(KEY_WEEKLY, false)
        val type = if (weekly) com.lifora.core.data.notify.NotifyType.WEEKLY else com.lifora.core.data.notify.NotifyType.BRIEFING
        if (!com.lifora.core.data.notify.NotificationCenter.prefs(context).enabled(type)) return Result.success()
        val (title, lines) = if (weekly) weekly() else daily()
        if (lines.isNotEmpty()) ReminderScheduler.showInfo(
            context, type, if (weekly) 7702 else 7701, title,
            lines.joinToString("\n") + if (weekly) "\n" + context.getString(R.string.brief_week_review) else "", if (weekly) "review" else null,
        )
        return Result.success()
    }

    private fun money(minor: Long) = "৳" + BigDecimal.valueOf(minor).movePointLeft(2).setScale(0, java.math.RoundingMode.HALF_UP).toPlainString()

    private suspend fun daily(): Pair<String, List<String>> {
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val end = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val start = today.atStartOfDay(zone).toInstant().toEpochMilli()
        val out = ArrayList<String>()
        val tasks = records.observeKind(RecordKind.TASK).first().filter { it.doneAt == null && (it.dueAt ?: Long.MAX_VALUE) < end }
        if (tasks.isNotEmpty()) out += context.getString(R.string.brief_tasks, tasks.size, tasks.take(3).joinToString(", ") { it.title })
        val dues = ledger.dues.first().filter { !it.settled && (it.due.dueAt ?: Long.MAX_VALUE) < end }
        val cat = finance.catalog.first()
        dues.filter { it.due.direction == DueDirection.RECEIVABLE }.takeIf { it.isNotEmpty() }?.let { l ->
            out += context.getString(R.string.brief_receive, l.joinToString(", ") { (cat.personById[it.due.personId]?.name ?: "?") + " " + money(it.remainingMinor) })
        }
        dues.filter { it.due.direction == DueDirection.PAYABLE }.takeIf { it.isNotEmpty() }?.let { l ->
            out += context.getString(R.string.brief_pay, l.joinToString(", ") { (cat.personById[it.due.personId]?.name ?: "?") + " " + money(it.remainingMinor) })
        }
        planning.activeRecurring().filter { it.nextDueAt < end }.takeIf { it.isNotEmpty() }?.let { l ->
            out += context.getString(R.string.brief_bills, l.joinToString(", ") { it.name + " " + money(it.amountMinor) })
        }
        val habitList = records.observeKind(RecordKind.HABIT).first()
        if (habitList.isNotEmpty()) out += context.getString(R.string.brief_habits, habitList.joinToString(", ") { it.title })
        val yStart = today.minusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val spent = txns.observeRange(yStart, start).first().filter { it.type == TxnType.EXPENSE }.sumOf { cat.toBase(it.amountMinor, it.currency) ?: 0 }
        if (spent > 0) out += context.getString(R.string.brief_yesterday, money(spent))
        if (out.isEmpty()) out += context.getString(R.string.brief_free)
        return context.getString(R.string.brief_daily_title) to out
    }

    /** Before sleep: how today went, and what tomorrow starts with. Tapping it opens a journal entry. */
    private suspend fun night(): Pair<String, List<String>> {
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val start = today.atStartOfDay(zone).toInstant().toEpochMilli()
        val end = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val cat = finance.catalog.first()
        val out = ArrayList<String>()
        val rows = txns.observeRange(start, end).first()
        val spent = rows.filter { it.type == TxnType.EXPENSE }.sumOf { cat.toBase(it.amountMinor, it.currency) ?: 0 }
        val earned = rows.filter { it.type == TxnType.INCOME }.sumOf { cat.toBase(it.amountMinor, it.currency) ?: 0 }
        out += context.getString(R.string.night_money, money(spent), money(earned))
        val tasks = records.observeKind(RecordKind.TASK).first()
        val done = tasks.count { (it.doneAt ?: 0) in start until end }
        val left = tasks.filter { it.doneAt == null && it.parentId == null && (it.dueAt ?: Long.MAX_VALUE) < end }
        out += context.getString(R.string.night_tasks, done, left.size)
        val acts = records.observeKind(RecordKind.ACTIVITY).first().filter { (it.startAt ?: it.createdAt) in start until end }
        val prayed = acts.filter { com.lifora.core.model.records.DailyLog.PRAYER in it.tags }.flatMap { it.tags }.filter { it != com.lifora.core.model.records.DailyLog.PRAYER }.distinct().size
        if (prayed > 0) out += context.getString(R.string.night_prayers, prayed)
        records.observeKind(RecordKind.KIT).first().firstOrNull { it.status == com.lifora.core.model.records.KitTool.SLEEP_WATER.name }?.let { r ->
            runCatching { r.typed<com.lifora.core.model.records.SleepWaterData>() }.getOrNull()?.let { d ->
                out += context.getString(R.string.night_water, d.day(today).glasses, d.glassGoal)
            }
        }
        val tomorrowEnd = today.plusDays(2).atStartOfDay(zone).toInstant().toEpochMilli()
        val tomorrow = tasks.filter { it.doneAt == null && (it.dueAt ?: -1) in end until tomorrowEnd }.sortedBy { it.dueAt }.take(3)
        if (tomorrow.isNotEmpty()) out += context.getString(R.string.night_tomorrow, tomorrow.joinToString(", ") { it.title })
        out += context.getString(R.string.night_write)
        return context.getString(R.string.night_title) to out
    }

    private suspend fun weekly(): Pair<String, List<String>> {
        val zone = ZoneId.systemDefault()
        val now = System.currentTimeMillis()
        val weekAgo = now - 7L * 86_400_000
        val twoWeeks = now - 14L * 86_400_000
        val cat = finance.catalog.first()
        val rows = txns.observeRange(twoWeeks, now + 1).first()
        val thisWeek = rows.filter { it.occurredAt >= weekAgo }
        val lastWeek = rows.filter { it.occurredAt < weekAgo }
        val s = Reports.summary(thisWeek) { cat.toBase(it.amountMinor, it.currency) ?: 0 }
        val prev = Reports.summary(lastWeek) { cat.toBase(it.amountMinor, it.currency) ?: 0 }
        val out = ArrayList<String>()
        val change = if (prev.expenseMinor > 0) ((s.expenseMinor - prev.expenseMinor) * 100 / prev.expenseMinor) else null
        out += context.getString(R.string.brief_week_money, money(s.expenseMinor), money(s.incomeMinor)) +
            (change?.let { " (" + (if (it >= 0) "+" else "") + it + "%)" } ?: "")
        Reports.byCategory(thisWeek, TxnType.EXPENSE, { cat.topCategoryOf(it) }) { cat.toBase(it.amountMinor, it.currency) ?: 0 }.firstOrNull()?.let { c ->
            val name = c.categoryId?.let { cat.categoryById[it] }?.let { it.name ?: it.systemKey }
            if (name != null) out += context.getString(R.string.brief_week_top, name, money(c.totalMinor))
        }
        val done = records.observeKind(RecordKind.TASK).first().count { (it.doneAt ?: 0) >= weekAgo }
        out += context.getString(R.string.brief_week_tasks, done)
        val checks = habits.checks(8).first()
        val today = LocalDate.now(zone).toEpochDay()
        records.observeKind(RecordKind.HABIT).first().forEach { h ->
            val n = checks[h.id].orEmpty().count { it > today - 7 }
            out += "🔥 ${h.title}: $n/7"
        }
        return context.getString(R.string.brief_weekly_title) to out
    }

    companion object {
        const val PREFS = "briefing"
        const val KEY_DAILY = "daily"
        const val KEY_WEEKLY = "weekly"
        const val KEY_NIGHT = "night"

        fun nightOn(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("night_on", true)
        fun nightAt(c: Context): LocalTime = runCatching { LocalTime.parse(c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("night_at", "22:00")) }.getOrDefault(LocalTime.of(22, 0))
        fun setNight(c: Context, on: Boolean, at: LocalTime = nightAt(c)) {
            c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("night_on", on).putString("night_at", at.toString()).apply()
            scheduleNight(c, true)
        }

        /** Every evening at the chosen bedtime (22:00 by default). */
        fun scheduleNight(context: Context, replace: Boolean = false) {
            val now = LocalDateTime.now()
            var at = now.toLocalDate().atTime(nightAt(context))
            if (!at.isAfter(now)) at = at.plusDays(1)
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                "lifora_brief_night", if (replace) ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE else ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<BriefingWorker>(1, TimeUnit.DAYS)
                    .setInitialDelay(Duration.between(now, at).toMinutes(), TimeUnit.MINUTES)
                    .setInputData(workDataOf(KEY_NIGHT to true)).build(),
            )
        }

        /** Morning at the time set in Settings → Notifications (7:00 by default); weekly on Friday at 20:00. */
        fun schedule(context: Context, replace: Boolean = false) {
            scheduleNight(context, replace)
            val wm = WorkManager.getInstance(context)
            val now = LocalDateTime.now()
            val at = com.lifora.core.data.notify.NotificationCenter.prefs(context).briefingAt
            var morning = now.toLocalDate().atTime(at)
            if (!morning.isAfter(now)) morning = morning.plusDays(1)
            wm.enqueueUniquePeriodicWork(
                "lifora_brief_daily", if (replace) ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE else ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<BriefingWorker>(1, TimeUnit.DAYS)
                    .setInitialDelay(Duration.between(now, morning).toMinutes(), TimeUnit.MINUTES).build(),
            )
            var friday = now.toLocalDate().with(TemporalAdjusters.nextOrSame(DayOfWeek.FRIDAY)).atTime(LocalTime.of(20, 0))
            if (!friday.isAfter(now)) friday = friday.plusWeeks(1)
            wm.enqueueUniquePeriodicWork(
                "lifora_brief_weekly", ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<BriefingWorker>(7, TimeUnit.DAYS)
                    .setInitialDelay(Duration.between(now, friday).toMinutes(), TimeUnit.MINUTES)
                    .setInputData(workDataOf(KEY_WEEKLY to true)).build(),
            )
        }

        fun setEnabled(context: Context, weekly: Boolean, on: Boolean) = com.lifora.core.data.notify.NotificationCenter.setEnabled(
            context, if (weekly) com.lifora.core.data.notify.NotifyType.WEEKLY else com.lifora.core.data.notify.NotifyType.BRIEFING, on,
        )

        fun isEnabled(context: Context, weekly: Boolean): Boolean = com.lifora.core.data.notify.NotificationCenter.prefs(context)
            .enabled(if (weekly) com.lifora.core.data.notify.NotifyType.WEEKLY else com.lifora.core.data.notify.NotifyType.BRIEFING)
    }
}
