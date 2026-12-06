package com.lifora.core.data.finance

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.lifora.core.data.R
import com.lifora.core.model.finance.DueDirection
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.flow.first
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.concurrent.TimeUnit

/** Once a day: reminds about dues that are due today or tomorrow, and those that are overdue. */
@HiltWorker
class DueReminderWorker @AssistedInject constructor(
    @Assisted private val context: Context,
    @Assisted params: WorkerParameters,
    private val ledger: LedgerRepository,
    private val finance: FinanceRepository,
    private val recordDao: com.lifora.core.database.dao.RecordDao,
    private val planning: PlanningRepository,
    private val txns: TransactionRepository,
    private val reminders: com.lifora.core.data.reminders.ReminderScheduler,
    private val insights: InsightsRepository,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        // Bills set to "record automatically" are posted even when notifications are off.
        runCatching { planning.postDueAutomatic() }
        runCatching { reminders.reschedule() }
        if (!com.lifora.core.data.notify.NotificationCenter.canPost(context)) return Result.success()
        val zone = ZoneId.systemDefault()
        val now = System.currentTimeMillis()
        val endOfTomorrow = LocalDate.now(zone).plusDays(2).atStartOfDay(zone).toInstant().toEpochMilli()
        val open = ledger.dues.first().filter { !it.settled && it.due.dueAt != null && it.due.dueAt!! < endOfTomorrow }
        notifyTasksAndDocuments(now, zone)
        runCatching { notifyBillsAndBudgets(now, zone) }
        runCatching { notifyInsights() }
        runCatching { notifyZakatAndRamadan() }
        runCatching { notifyVaccines(now) }
        if (open.isEmpty()) return Result.success()
        val people = finance.people.first().associateBy { it.id }
        val overdue = open.count { it.due.dueAt!! < now }
        val lines = open.sortedBy { it.due.dueAt }.take(6).map {
            val who = people[it.due.personId]?.name ?: "?"
            val dir = context.getString(if (it.due.direction == DueDirection.RECEIVABLE) R.string.due_notify_receive else R.string.due_notify_pay)
            "$who · $dir ${it.remainingMinor / 100}"
        }
        val title = if (overdue > 0) {
            context.getString(R.string.due_notify_title_overdue, overdue)
        } else {
            context.getString(R.string.due_notify_title, open.size)
        }
        val style = NotificationCompat.InboxStyle()
        lines.forEach { style.addLine(it) }
        com.lifora.core.data.notify.NotificationCenter.post(context, com.lifora.core.data.notify.NotifyType.DUES_BILLS, NOTIFICATION_ID, com.lifora.core.data.notify.NotificationCenter.builder(context, com.lifora.core.data.notify.NotifyType.DUES_BILLS).setContentTitle(title).setContentText(lines.first()).setStyle(style))
        return Result.success()
    }

    /** Bills within their reminder window, and budgets that passed their warning level this month (once a month each). */
    private suspend fun notifyBillsAndBudgets(now: Long, zone: ZoneId) {
        val today = LocalDate.now(zone)
        val bills = planning.activeRecurring().filter { r ->
            val start = Instant.ofEpochMilli(r.nextDueAt).atZone(zone).toLocalDate().minusDays(r.remindDays.toLong())
            !today.isBefore(start)
        }
        val cat = finance.catalog.first()
        val month = today.year * 100 + today.monthValue
        val monthStart = today.withDayOfMonth(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val monthTxns = txns.observeRange(monthStart, Long.MAX_VALUE).first()
        val warn = planning.budgetEntities().filter { e ->
            if (e.alertedMonth == month) return@filter false
            val b = com.lifora.core.model.finance.Budget(e.id, e.categoryId, e.businessUnitId, e.amountMinor, e.alertPct)
            val spent = BudgetMath.spent(b, monthTxns, { cat.topCategoryOf(it) }) { cat.toBase(it.amountMinor, it.currency) ?: 0 }
            e.amountMinor > 0 && spent * 100 >= e.amountMinor * e.alertPct
        }
        if (bills.isNotEmpty()) {
            val style = NotificationCompat.InboxStyle()
            bills.sortedBy { it.nextDueAt }.take(5).forEach { style.addLine("🧾 ${it.name} · ${it.amountMinor / 100}") }
            com.lifora.core.data.notify.NotificationCenter.post(
                context, com.lifora.core.data.notify.NotifyType.DUES_BILLS, NOTIFICATION_ID + 2,
                com.lifora.core.data.notify.NotificationCenter.builder(context, com.lifora.core.data.notify.NotifyType.DUES_BILLS).setContentTitle(context.getString(R.string.nt_bills_title, bills.size)).setStyle(style),
            )
        }
        if (warn.isNotEmpty()) {
            val style = NotificationCompat.InboxStyle()
            warn.take(5).forEach { e ->
                val name = e.categoryId?.let { cat.categoryById[it] }?.let { it.name ?: it.systemKey } ?: context.getString(R.string.budget_all)
                style.addLine("⚠ $name")
            }
            val shown = com.lifora.core.data.notify.NotificationCenter.post(
                context, com.lifora.core.data.notify.NotifyType.BUDGETS, NOTIFICATION_ID + 3,
                com.lifora.core.data.notify.NotificationCenter.builder(context, com.lifora.core.data.notify.NotifyType.BUDGETS).setContentTitle(context.getString(R.string.nt_budgets_title, warn.size)).setStyle(style),
            )
            // Marked as sent only when it was really shown, so it comes again otherwise.
            if (shown) warn.forEach { planning.markBudgetAlerted(it, month) }
        }
    }

    /** Vaccine doses due within a week (for everyone with a health profile). */
    private suspend fun notifyVaccines(now: Long) {
        val due = recordDao.healthWithData().mapNotNull { e ->
            runCatching { com.lifora.core.model.records.RecordJson.decodeFromString(com.lifora.core.model.records.HealthData.serializer(), e.data) }.getOrNull()
                ?.vaccines?.filter { v -> v.name.isNotBlank() && v.nextDueAt != null && v.nextDueAt!! - now in -86_400_000L..7 * 86_400_000L }
                ?.map { it.name + " · " + e.title }
        }.flatten()
        if (due.isEmpty()) return
        val style = NotificationCompat.InboxStyle()
        due.take(6).forEach { style.addLine("💉 $it") }
        val t = com.lifora.core.data.notify.NotifyType.MEDICINE
        com.lifora.core.data.notify.NotificationCenter.post(
            context, t, NOTIFICATION_ID + 8,
            com.lifora.core.data.notify.NotificationCenter.builder(context, t).setContentTitle(context.getString(R.string.nt_vaccines_title, due.size)).setStyle(style),
        )
    }

    /** A week before the zakat year ends, and three days before Ramadan (each once a year). */
    private fun notifyZakatAndRamadan() {
        val p = context.getSharedPreferences("zakat", Context.MODE_PRIVATE)
        val today = LocalDate.now()
        val t = com.lifora.core.data.notify.NotifyType.ISLAMIC
        p.getLong("hawl_start", 0L).takeIf { it > 0 }?.let { start ->
            val due = com.lifora.core.model.finance.IslamicCalendar.zakatDue(LocalDate.ofEpochDay(start))
            val key = "told_zakat_$due"
            if (!today.isBefore(due.minusDays(7)) && !p.getBoolean(key, false)) {
                val ok = com.lifora.core.data.notify.NotificationCenter.post(
                    context, t, NOTIFICATION_ID + 6,
                    com.lifora.core.data.notify.NotificationCenter.builder(context, t).setContentTitle(context.getString(R.string.zk_n_title)).setContentText(context.getString(R.string.zk_n_text, due.toString())),
                )
                if (ok) p.edit().putBoolean(key, true).apply()
            }
        }
        val ramadan = com.lifora.core.model.finance.IslamicCalendar.ramadanStart(today)
        val rk = "told_ramadan_$ramadan"
        if (!today.isBefore(ramadan.minusDays(3)) && today.isBefore(ramadan) && !p.getBoolean(rk, false)) {
            val ok = com.lifora.core.data.notify.NotificationCenter.post(
                context, t, NOTIFICATION_ID + 7,
                com.lifora.core.data.notify.NotificationCenter.builder(context, t).setContentTitle(context.getString(R.string.rm_n_title)).setContentText(context.getString(R.string.rm_n_text, ramadan.toString())),
            )
            if (ok) p.edit().putBoolean(rk, true).apply()
        }
    }

    /** New insights (each told once): unusual spending, budget pace, a bill paid every month, last month's story. */
    private suspend fun notifyInsights() {
        val fresh = insights.current().filter { !insights.notified(it.key) }
        if (fresh.isEmpty()) return
        val cat = finance.catalog.first()
        fun name(id: String?) = id?.let { cat.categoryById[it] }?.let { it.name ?: it.systemKey } ?: context.getString(R.string.budget_all)
        fun tk(m: Long) = "৳" + java.text.NumberFormat.getIntegerInstance().format(m / 100)
        val lines = fresh.take(5).map { i ->
            when (i) {
                is com.lifora.core.model.finance.Insight.Unusual -> context.getString(R.string.in_unusual, name(i.categoryId), i.percentMore)
                is com.lifora.core.model.finance.Insight.BudgetPace -> context.getString(R.string.in_pace, name(i.categoryId), i.crossDay)
                is com.lifora.core.model.finance.Insight.RecurringFound -> context.getString(R.string.in_recurring, i.name, tk(i.amountMinor))
                is com.lifora.core.model.finance.Insight.MonthStory -> context.getString(R.string.in_story, tk(i.total))
                is com.lifora.core.model.finance.Insight.CashShort -> context.getString(R.string.in_cash_short, i.date.toString())
                is com.lifora.core.model.finance.Insight.GoalBehind -> context.getString(R.string.in_goal_behind, i.name, tk(i.perWeek))
            }
        }
        val style = NotificationCompat.InboxStyle()
        lines.forEach { style.addLine(it) }
        val shown = com.lifora.core.data.notify.NotificationCenter.post(
            context, com.lifora.core.data.notify.NotifyType.INSIGHTS, NOTIFICATION_ID + 5,
            com.lifora.core.data.notify.NotificationCenter.builder(context, com.lifora.core.data.notify.NotifyType.INSIGHTS)
                .setContentTitle(context.getString(R.string.in_title)).setContentText(lines.first()).setStyle(style),
        )
        if (shown) insights.markNotified(fresh.map { it.key })
    }

    /** Tasks due today or overdue, and documents whose expiry is within their reminder window. */
    private suspend fun notifyTasksAndDocuments(now: Long, zone: java.time.ZoneId) {
        val endOfToday = LocalDate.now(zone).plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val tasks = recordDao.openTasksDueBefore(endOfToday)
        val docs = recordDao.documentsWithExpiry().filter { d ->
            val days = Regex("\"remindDays\":(\\d+)").find(d.data)?.groupValues?.get(1)?.toIntOrNull() ?: 30
            d.dueAt!! - now < days * 86_400_000L
        }
        if (tasks.isNotEmpty()) {
            val style = NotificationCompat.InboxStyle()
            tasks.take(6).forEach { style.addLine("✓ " + it.title) }
            com.lifora.core.data.notify.NotificationCenter.post(
                context, com.lifora.core.data.notify.NotifyType.TASKS, NOTIFICATION_ID + 1,
                com.lifora.core.data.notify.NotificationCenter.builder(context, com.lifora.core.data.notify.NotifyType.TASKS).setContentTitle(context.getString(R.string.nt_tasks_title, tasks.size)).setStyle(style),
            )
        }
        if (docs.isNotEmpty()) {
            val style = NotificationCompat.InboxStyle()
            docs.take(5).forEach { style.addLine((if (it.kind == "ASSET") "🛡️ " else "📄 ") + it.title) }
            com.lifora.core.data.notify.NotificationCenter.post(
                context, com.lifora.core.data.notify.NotifyType.DOCUMENTS, NOTIFICATION_ID + 4,
                com.lifora.core.data.notify.NotificationCenter.builder(context, com.lifora.core.data.notify.NotifyType.DOCUMENTS).setContentTitle(context.getString(R.string.nt_docs_title, docs.size)).setStyle(style),
            )
        }
    }

    companion object {
        private const val NAME = "due_reminders"
        private const val CHANNEL = "dues"
        private const val NOTIFICATION_ID = 4101

        fun ensureChannel(context: Context) = com.lifora.core.data.notify.NotificationCenter.ensureChannels(context)

        /** Runs daily around 9 AM. */
        fun schedule(context: Context) {
            val now = LocalDateTime.now()
            var next = now.toLocalDate().atTime(LocalTime.of(9, 0))
            if (!next.isAfter(now)) next = next.plusDays(1)
            val delay = Duration.between(now, next).toMinutes()
            val request = PeriodicWorkRequestBuilder<DueReminderWorker>(1, TimeUnit.DAYS)
                .setInitialDelay(delay, TimeUnit.MINUTES)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}
