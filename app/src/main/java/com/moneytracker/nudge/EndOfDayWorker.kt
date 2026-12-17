package com.moneytracker.nudge

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.moneytracker.MoneyApp
import com.moneytracker.capture.Notifier
import com.moneytracker.data.repo.StateKeys
import com.moneytracker.domain.MoneyClock
import com.moneytracker.domain.nudge.EndOfDay
import java.time.LocalTime
import java.util.concurrent.TimeUnit

/**
 * Money that came in is the half of the ledger nobody logs in the moment: you are handed cash,
 * or a friend pays you back, and by the evening it is gone from memory. So the app asks once a
 * day, at half past nine, and never again.
 */
class EndOfDayWorker(context: Context, params: WorkerParameters) :
    CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? MoneyApp ?: return Result.success()
        if (app.container.state.get(StateKeys.NUDGE_END_OF_DAY) == "0") return Result.success()
        // Already gone through today from the app: nothing to ask.
        val today = MoneyClock.dateOf(MoneyClock.now()).toString()
        if (app.container.state.get(StateKeys.END_OF_DAY_DONE) == today) return Result.success()
        Notifier.askWhatCameIn(applicationContext)
        return Result.success()
    }

    companion object {
        private const val NAME = "end-of-day"

        /** Half past nine: late enough that the day is done, early enough to still be awake. */
        val ASK_AT: LocalTime get() = EndOfDay.ASK_AT

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<EndOfDayWorker>(1, TimeUnit.DAYS)
                .setInitialDelay(millisUntilNextAsk(MoneyClock.now()), TimeUnit.MILLISECONDS)
                .build()
            // UPDATE, not KEEP. KEEP discards the request when the work already exists, which
            // means the delay computed just above — the one that aims at half past nine — was
            // thrown away on every install that had ever scheduled this. The ask stayed pinned
            // to whatever time the work was first enqueued, which is why it did not arrive at
            // half past nine. UPDATE re-anchors it, and since millisUntilNextAsk always returns
            // the time to the *next* 21:30, re-anchoring on launch cannot push the ask past it.
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                request,
            )
        }

        /** How long from [now] until the next 21:30; the rule itself lives in [EndOfDay]. */
        fun millisUntilNextAsk(now: Long): Long = EndOfDay.millisUntilNextAsk(now)
    }
}
