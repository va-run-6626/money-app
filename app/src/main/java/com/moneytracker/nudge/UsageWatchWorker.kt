package com.moneytracker.nudge

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/**
 * The net behind [NudgeAlarm]: a quarter-hourly sweep for the times the phone was asleep and the
 * alarm was deferred. Both run exactly the same check, so there is one set of rules and one place
 * to change them.
 */
class UsageWatchWorker(context: Context, params: WorkerParameters) :
    CoroutineWorker(context, params) {

    override suspend fun doWork(): Result =
        if (NudgeCheck.runOnce(applicationContext)) Result.success() else Result.retry()

    companion object {
        private const val NAME = "usage-nudge"
        /** Runs the check immediately, for the "Check now" button and for testing. */
        fun runNow(context: Context) {
            WorkManager.getInstance(context)
                .enqueue(OneTimeWorkRequestBuilder<UsageWatchWorker>().build())
        }

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<UsageWatchWorker>(15, TimeUnit.MINUTES).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request,
            )
        }
    }
}
