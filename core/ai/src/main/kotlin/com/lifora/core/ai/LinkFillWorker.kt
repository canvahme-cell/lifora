package com.lifora.core.ai

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.util.concurrent.TimeUnit

/**
 * Reads the title and picture of links that did not get theirs when they were saved: the phone was offline, or Android
 * stopped Lifora as soon as the share sheet closed. Runs once there is internet, and a few times more if a site fails.
 */
@HiltWorker
class LinkFillWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val links: LinkRepository,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = if (links.fillMissing() && runAttemptCount < 4) Result.retry() else Result.success()

    companion object {
        private const val NAME = "link-fill"

        /** After a link is saved: a little later, so that it usually finds nothing left to do. */
        fun enqueue(context: Context) {
            val request = OneTimeWorkRequestBuilder<LinkFillWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setInitialDelay(20, TimeUnit.SECONDS)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
                .build()
            runCatching { WorkManager.getInstance(context).enqueueUniqueWork(NAME, ExistingWorkPolicy.REPLACE, request) }
        }
    }
}
