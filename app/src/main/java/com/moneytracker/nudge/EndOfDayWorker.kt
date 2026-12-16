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
            // KEEP on every launch, so a run that is about to fire is never pushed back. But KEEP
            // also kept the first anchor forever: installs that scheduled this before the ask was
            // aimed at half past nine stayed pinned to whenever it was first enqueued. UPDATE does
            // not fix that, because WorkManager keeps the old enqueue time and period count and
            // ignores the new initial delay once the work has run. So the work is cancelled and
            // enqueued afresh exactly once per anchor, recorded below, and kept after that.
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val reanchor = prefs.getString(KEY_ANCHOR, null) != ANCHOR
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                NAME,
                if (reanchor) ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE else ExistingPeriodicWorkPolicy.KEEP,
                request,
            )
            if (reanchor) prefs.edit().putString(KEY_ANCHOR, ANCHOR).apply()
        }

        private const val PREFS = "scheduled_work"
        private const val KEY_ANCHOR = "end_of_day_anchor"

        /** Change this whenever [ASK_AT] changes, so existing installs move to the new time once. */
        private val ANCHOR: String get() = "at-$ASK_AT"

        /** How long from [now] until the next 21:30; the rule itself lives in [EndOfDay]. */
        fun millisUntilNextAsk(now: Long): Long = EndOfDay.millisUntilNextAsk(now)
    }
}
