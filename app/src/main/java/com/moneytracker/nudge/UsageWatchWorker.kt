package com.moneytracker.nudge

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.moneytracker.MoneyApp
import com.moneytracker.capture.Notifier
import com.moneytracker.domain.MoneyClock
import com.moneytracker.domain.nudge.NudgeRules
import com.moneytracker.domain.text.AppSource
import java.util.concurrent.TimeUnit

/**
 * Looks back every quarter of an hour: was a payment app open, and is there nothing in the ledger
 * around that time? If so, ask once. The delay is the cost of not draining the battery — a prompt
 * ten minutes after paying is still useful, and a service watching continuously would not be.
 */
class UsageWatchWorker(context: Context, params: WorkerParameters) :
    CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? MoneyApp ?: return Result.success()
        val container = app.container
        val watcher = UsageWatcher(applicationContext)
        if (!watcher.hasAccess()) return Result.success()

        return runCatching {
            val now = MoneyClock.now()
            val since = container.state.get(KEY_LAST_CHECK)?.toLongOrNull()
                ?: (now - DEFAULT_LOOKBACK_MS)

            val visits = watcher.visitsSince(since, now, AppSource.WATCHED_PACKAGES)
            val recorded = container.transactions
                .monthWindow(now - RECORDED_LOOKBACK_MS, now)
                .map { it.occurredAt }
            val lastNudge = container.state.get(KEY_LAST_NUDGE)?.toLongOrNull()

            NudgeRules.decide(visits, recorded, lastNudge, now)?.let { visit ->
                val label = AppSource.presetFor(visit.packageName)?.label ?: "a payment app"
                val accountId = accountFor(container, visit.packageName)
                Notifier.askIfYouPaid(applicationContext, label, visit.endedAt, accountId)
                container.state.put(KEY_LAST_NUDGE, now.toString())
            }

            container.state.put(KEY_LAST_CHECK, now.toString())
            Result.success()
        }.getOrElse { Result.retry() }
    }

    /** The account that app pays from, when the user has linked it. */
    private suspend fun accountFor(
        container: com.moneytracker.di.AppContainer,
        packageName: String,
    ): Long? = container.accounts.allSenders()
        .firstOrNull { AppSource.matches(it.senderId, packageName) }
        ?.accountId

    companion object {
        private const val NAME = "usage-nudge"
        const val KEY_LAST_CHECK = "usage_last_checked"
        const val KEY_LAST_NUDGE = "usage_last_nudge"
        private const val DEFAULT_LOOKBACK_MS = 60 * 60 * 1000L
        private const val RECORDED_LOOKBACK_MS = 3 * 60 * 60 * 1000L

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
