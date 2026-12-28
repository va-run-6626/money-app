package com.moneytracker.nudge

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.moneytracker.MoneyApp
import com.moneytracker.capture.Notifier
import com.moneytracker.data.repo.StateKeys
import com.moneytracker.domain.MoneyClock
import com.moneytracker.domain.nudge.EndOfDay
import java.util.concurrent.TimeUnit
import kotlin.coroutines.cancellation.CancellationException

/**
 * Money that came in is the half of the ledger nobody logs in the moment: you are handed cash,
 * or a friend pays you back, and by the evening it is gone from memory. So the app asks once a
 * day, at half past nine, and never again.
 */
class EndOfDayWorker(context: Context, params: WorkerParameters) :
    CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        runCatching { askIfWanted() }.onFailure { if (it is CancellationException) throw it }
        // Last, so a run that Android stops half way and starts again books only one more.
        bookNext(applicationContext, ExistingWorkPolicy.APPEND_OR_REPLACE)
        return Result.success()
    }

    private suspend fun askIfWanted() {
        val app = applicationContext as? MoneyApp ?: return
        if (app.container.state.get(StateKeys.NUDGE_END_OF_DAY) == "0") return
        // Already gone through today from the app: nothing to ask.
        val today = MoneyClock.dateOf(MoneyClock.now()).toString()
        if (app.container.state.get(StateKeys.END_OF_DAY_DONE) == today) return
        Notifier.askWhatCameIn(applicationContext)
    }

    companion object {
        private const val NAME = "end-of-day-ask"

        /**
         * The daily repeating work this replaces. A repeat is timed from the run before it, so one
         * late run, a phone switched off or asleep at half past nine, moved every ask after it.
         */
        private const val OLD_REPEATING_NAME = "end-of-day"

        /** Makes sure an ask is booked. One already waiting, or running, is left alone. */
        fun schedule(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(OLD_REPEATING_NAME)
            bookNext(context, ExistingWorkPolicy.KEEP)
        }

        /** Every run books the next, aimed at half past nine afresh, so lateness never carries over. */
        private fun bookNext(context: Context, ifBooked: ExistingWorkPolicy) {
            val request = OneTimeWorkRequestBuilder<EndOfDayWorker>()
                .setInitialDelay(millisUntilNextAsk(MoneyClock.now()), TimeUnit.MILLISECONDS)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(NAME, ifBooked, request)
        }

        /** How long from [now] until the next 21:30; the rule itself lives in [EndOfDay]. */
        fun millisUntilNextAsk(now: Long): Long = EndOfDay.millisUntilNextAsk(now)
    }
}
