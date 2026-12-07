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
import com.lifora.core.data.notify.NotificationCenter
import com.lifora.core.data.notify.NotifyType
import com.lifora.core.model.records.LinkData
import com.lifora.core.model.records.RecordKind
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.flow.first
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.TemporalAdjusters
import java.util.concurrent.TimeUnit

/** Friday evening: the videos saved to watch later and not yet watched, in one quiet notification. */
@HiltWorker
class WatchLaterWorker @AssistedInject constructor(
    @Assisted private val context: Context,
    @Assisted params: WorkerParameters,
    private val records: RecordRepository,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        if (!NotificationCenter.canPost(context)) return Result.success()
        val waiting = records.observeKind(RecordKind.LINK).first().filter { r ->
            runCatching { r.typed<LinkData>() }.getOrNull()?.let { it.later && !it.watched } ?: false
        }
        if (waiting.isEmpty()) return Result.success()
        val style = NotificationCompat.InboxStyle()
        waiting.take(6).forEach { style.addLine("🎬 " + it.title) }
        NotificationCenter.post(
            context, NotifyType.WEEKLY, NOTIFICATION_ID,
            NotificationCenter.builder(context, NotifyType.WEEKLY).setContentTitle(context.getString(R.string.ln_weekly_title, waiting.size)).setStyle(style),
        )
        return Result.success()
    }

    companion object {
        private const val NAME = "watch-later"
        private const val NOTIFICATION_ID = 4401

        fun schedule(context: Context) {
            val now = LocalDateTime.now()
            var next = now.toLocalDate().with(TemporalAdjusters.nextOrSame(DayOfWeek.FRIDAY)).atTime(LocalTime.of(20, 0))
            if (!next.isAfter(now)) next = next.plusWeeks(1)
            val request = PeriodicWorkRequestBuilder<WatchLaterWorker>(7, TimeUnit.DAYS)
                .setInitialDelay(Duration.between(now, next).toMinutes(), TimeUnit.MINUTES)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}
