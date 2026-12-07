package com.lifora.core.data.records

import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.lifora.core.data.R
import com.lifora.core.data.finance.FinanceRepository
import com.lifora.core.data.notify.NotificationCenter
import com.lifora.core.data.notify.NotifyType
import com.lifora.core.model.records.HealthData
import com.lifora.core.model.records.MedCourse
import com.lifora.core.model.records.RecordKind
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.flow.first
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.concurrent.TimeUnit

/**
 * Every evening (about 9:30 pm): the family's doses planned today that were neither taken nor skipped, in one
 * notification, so a missed one can still be taken or noted. Nothing is posted when all are answered.
 */
@HiltWorker
class MissedDoseWorker @AssistedInject constructor(
    @Assisted private val context: Context,
    @Assisted params: WorkerParameters,
    private val records: RecordRepository,
    private val log: DailyLogRepository,
    private val finance: FinanceRepository,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        if (!NotificationCenter.canPost(context)) return Result.success()
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val now = System.currentTimeMillis()
        val logs = log.doseLogs.first()
        val people = finance.people.first().associateBy { it.id }
        val missed = ArrayList<String>()
        records.observeKind(RecordKind.HEALTH).first().forEach { r ->
            val d = runCatching { r.typed<HealthData>() }.getOrNull() ?: return@forEach
            d.medicines.filter { it.name.isNotBlank() }.forEach { m ->
                val answered = MedCourse.logsFor(logs, r.id, m.name)
                    .filter { (at, l) -> java.time.Instant.ofEpochMilli(l.scheduledAt ?: at).atZone(zone).toLocalDate() == today }
                    .map { it.second.slot }.toSet()
                MedCourse.planned(m, r.startAt, today, today, zone)
                    .filter { it.at(zone) + MedCourse.GRACE_MS < now && it.slot !in answered }
                    .forEach { pd ->
                        val who = r.personId?.let { people[it]?.name }
                        missed += listOfNotNull(who, m.name + " (" + pd.slot + ")").joinToString(" · ")
                    }
            }
        }
        if (missed.isEmpty()) return Result.success()
        val style = NotificationCompat.InboxStyle()
        missed.take(8).forEach { style.addLine(it) }
        NotificationCenter.post(
            context, NotifyType.MEDICINE, NOTIFICATION_ID,
            NotificationCenter.builder(context, NotifyType.MEDICINE)
                .setContentTitle(context.getString(R.string.md_missed_title, missed.size))
                .setContentText(missed.first()).setStyle(style),
        )
        return Result.success()
    }

    companion object {
        private const val NAME = "missed-doses"
        private const val NOTIFICATION_ID = 4201

        fun schedule(context: Context) {
            val now = LocalDateTime.now()
            var next = now.toLocalDate().atTime(LocalTime.of(21, 30))
            if (!next.isAfter(now)) next = next.plusDays(1)
            val request = PeriodicWorkRequestBuilder<MissedDoseWorker>(1, TimeUnit.DAYS)
                .setInitialDelay(Duration.between(now, next).toMinutes(), TimeUnit.MINUTES)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}
