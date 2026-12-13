package com.lifora.core.data.capture

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.util.concurrent.TimeUnit

/** Once a day: expired OTPs, clips not used for the keep-for days and the oldest beyond the limit go (pinned stay). */
@HiltWorker
class ClipPurgeWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val clips: ClipHistoryRepository,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        runCatching { clips.purge() }
        clips.refreshNote()
        return Result.success()
    }

    companion object {
        fun schedule(context: Context) {
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                "clip-purge", ExistingPeriodicWorkPolicy.KEEP, PeriodicWorkRequestBuilder<ClipPurgeWorker>(1, TimeUnit.DAYS).build(),
            )
        }
    }
}
