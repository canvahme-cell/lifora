package com.lifora.core.data.reminders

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

/**
 * The phone mode's safety net: every 15 minutes, while a prayer window is on or one starts within two hours, the
 * phone-mode rules run again. So even when Android drops the window's own alarms (app stopped, battery saver), the
 * phone is back to general within 15 minutes of the end. Otherwise it does nothing.
 */
@HiltWorker
class PhoneModeWorker @AssistedInject constructor(
    @Assisted private val context: Context,
    @Assisted params: WorkerParameters,
    private val prayers: PrayerSettings,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        if (PhoneModeRunner.busy(context, prayers)) runCatching { PhoneModeRunner.run(context, prayers) }
        return Result.success()
    }

    companion object {
        private const val NAME = "phone-mode-check"

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<PhoneModeWorker>(15, TimeUnit.MINUTES).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}
