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
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return Result.success()
        }
        val zone = ZoneId.systemDefault()
        val now = System.currentTimeMillis()
        val endOfTomorrow = LocalDate.now(zone).plusDays(2).atStartOfDay(zone).toInstant().toEpochMilli()
        val open = ledger.dues.first().filter { !it.settled && it.due.dueAt != null && it.due.dueAt!! < endOfTomorrow }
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
