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
        val ASK_AT: LocalTime = LocalTime.of(21, 30)

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<EndOfDayWorker>(1, TimeUnit.DAYS)
                .setInitialDelay(millisUntilNextAsk(MoneyClock.now()), TimeUnit.MILLISECONDS)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request,
            )
        }

        /** How long from [now] until the next 21:30 in Asia/Kolkata, wherever the phone thinks it is. */
        fun millisUntilNextAsk(now: Long): Long {
            val here = MoneyClock.zoned(now)
            val todayAsk = here.toLocalDate().atTime(ASK_AT).atZone(MoneyClock.ZONE)
            val next = if (here.isBefore(todayAsk)) todayAsk else todayAsk.plusDays(1)
            return next.toInstant().toEpochMilli() - now
        }
    }
}
