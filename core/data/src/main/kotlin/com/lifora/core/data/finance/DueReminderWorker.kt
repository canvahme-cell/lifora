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
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        // Bills set to "record automatically" are posted even when notifications are off.
        runCatching { planning.postDueAutomatic() }
        runCatching { reminders.reschedule() }
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return Result.success()
        }
        val zone = ZoneId.systemDefault()
        val now = System.currentTimeMillis()
        val endOfTomorrow = LocalDate.now(zone).plusDays(2).atStartOfDay(zone).toInstant().toEpochMilli()
        val open = ledger.dues.first().filter { !it.settled && it.due.dueAt != null && it.due.dueAt!! < endOfTomorrow }
        notifyTasksAndDocuments(now, zone)
        runCatching { notifyBillsAndBudgets(now, zone) }
        if (open.isEmpty()) return Result.success()
        val people = finance.people.first().associateBy { it.id }
        val overdue = open.count { it.due.dueAt!! < now }
        val lines = open.sortedBy { it.due.dueAt }.take(6).map {
            val who = people[it.due.personId]?.name ?: "?"
            val dir = context.getString(if (it.due.direction == DueDirection.RECEIVABLE) R.string.due_notify_receive else R.string.due_notify_pay)
            "$who · $dir ${it.remainingMinor / 100}"
        }
        ensureChannel(context)
        val launch = context.packageManager.getLaunchIntentForPackage(context.packageName)
        val pi = launch?.let { PendingIntent.getActivity(context, 0, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT) }
        val title = if (overdue > 0) {
            context.getString(R.string.due_notify_title_overdue, overdue)
        } else {
            context.getString(R.string.due_notify_title, open.size)
        }
        val style = NotificationCompat.InboxStyle()
        lines.forEach { style.addLine(it) }
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle(title)
            .setContentText(lines.first())
            .setStyle(style)
            .setContentIntent(pi)
            .setAutoCancel(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, n) }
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
        if (bills.isEmpty() && warn.isEmpty()) return
        ensureChannel(context)
        val launch = context.packageManager.getLaunchIntentForPackage(context.packageName)
        val pi = launch?.let { PendingIntent.getActivity(context, 2, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT) }
        val style = NotificationCompat.InboxStyle()
        bills.sortedBy { it.nextDueAt }.take(5).forEach { style.addLine("🧾 ${it.name} · ${it.amountMinor / 100}") }
        warn.take(3).forEach { e ->
            val name = e.categoryId?.let { cat.categoryById[it] }?.let { it.name ?: it.systemKey } ?: context.getString(R.string.budget_all)
            style.addLine("⚠ $name")
        }
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle(context.getString(R.string.bills_notify_title, bills.size, warn.size))
            .setStyle(style)
            .setContentIntent(pi)
            .setAutoCancel(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .build()
        if (Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        ) {
            runCatching { NotificationManagerCompat.from(context).notify(NOTIFICATION_ID + 2, n) }
        }
        warn.forEach { planning.markBudgetAlerted(it, month) }
    }

    /** Tasks due today or overdue, and documents whose expiry is within their reminder window. */
    private suspend fun notifyTasksAndDocuments(now: Long, zone: java.time.ZoneId) {
        val endOfToday = LocalDate.now(zone).plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val tasks = recordDao.openTasksDueBefore(endOfToday)
        val docs = recordDao.documentsWithExpiry().filter { d ->
            val days = Regex("\"remindDays\":(\\d+)").find(d.data)?.groupValues?.get(1)?.toIntOrNull() ?: 30
            d.dueAt!! - now < days * 86_400_000L
        }
        if (tasks.isEmpty() && docs.isEmpty()) return
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        ensureChannel(context)
        val launch = context.packageManager.getLaunchIntentForPackage(context.packageName)
        val pi = launch?.let { PendingIntent.getActivity(context, 1, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT) }
        val style = NotificationCompat.InboxStyle()
        tasks.take(5).forEach { style.addLine("✓ " + it.title) }
        docs.take(3).forEach { style.addLine((if (it.kind == "ASSET") "🛡️ " else "📄 ") + it.title) }
        val title = context.getString(R.string.day_notify_title, tasks.size, docs.size)
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle(title)
            .setStyle(style)
            .setContentIntent(pi)
            .setAutoCancel(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(NOTIFICATION_ID + 1, n) }
    }

    companion object {
        private const val NAME = "due_reminders"
        private const val CHANNEL = "dues"
        private const val NOTIFICATION_ID = 4101

        fun ensureChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val nm = context.getSystemService(NotificationManager::class.java)
                nm.createNotificationChannel(
                    NotificationChannel(CHANNEL, context.getString(R.string.due_channel_name), NotificationManager.IMPORTANCE_DEFAULT),
                )
            }
        }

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
