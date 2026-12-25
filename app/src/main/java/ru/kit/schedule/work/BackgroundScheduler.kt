package ru.kit.schedule.work

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

object BackgroundScheduler {

    private const val WORK_NAME = "schedule_periodic_refresh"

    fun ensureScheduled(context: Context, intervalMinutes: Int) {
        enqueue(context, intervalMinutes, ExistingPeriodicWorkPolicy.KEEP)
    }

    fun reschedule(context: Context, intervalMinutes: Int) {
        enqueue(context, intervalMinutes, ExistingPeriodicWorkPolicy.UPDATE)
    }

    fun cancel(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
    }

    private fun enqueue(
        context: Context,
        intervalMinutes: Int,
        policy: ExistingPeriodicWorkPolicy,
    ) {
        // WorkManager не поддерживает периодические задачи чаще 15 минут.
        val minutes = intervalMinutes.coerceIn(15, 720)
        val request = PeriodicWorkRequestBuilder<RefreshWorker>(minutes.toLong(), TimeUnit.MINUTES)
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build(),
            )
            .setInitialDelay(minutes.toLong(), TimeUnit.MINUTES)
            .setBackoffCriteria(BackoffPolicy.LINEAR, 5, TimeUnit.MINUTES)
            .addTag(WORK_NAME)
            .build()

        WorkManager.getInstance(context)
            .enqueueUniquePeriodicWork(WORK_NAME, policy, request)
    }
}
