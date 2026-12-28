package com.moneytracker.nudge

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import com.moneytracker.MoneyApp
import com.moneytracker.capture.Notifier
import com.moneytracker.data.repo.StateKeys
import com.moneytracker.domain.MoneyClock
import com.moneytracker.domain.nudge.NudgeRules
import com.moneytracker.domain.nudge.NudgeStep
import com.moneytracker.domain.text.AppSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Watches for a payment app being closed, so the nudge can arrive a few seconds later.
 *
 * Why a foreground service at all: Android gives a third-party app no callback for "the user left
 * that app". [android.app.usage.UsageStatsManager] is entirely poll-based — queryEvents and its
 * siblings, nothing to register against — and every background scheduler is far too coarse to
 * poll at the rate this needs. WorkManager's shortest period is fifteen minutes; an inexact alarm
 * is batched and deferred; setAndAllowWhileIdle is held to roughly once every nine minutes in
 * Doze. A foreground service is the only thing Android exempts from all of that, and the price it
 * charges is a notification that cannot be hidden.
 *
 * It decides nothing. Ripeness is the only thing it works out for itself; the question of whether
 * to ask stays in [NudgeCheck] and [NudgeRules], so there is still one place to change the rules.
 */
class PaymentWatchService : Service() {

    private var job: Job? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            scope.launch {
                (applicationContext as? MoneyApp)?.container?.state?.put(StateKeys.FAST_NUDGES, "0")
                stopSelf()
            }
            return START_NOT_STICKY
        }

        // When Android restarts a sticky service on its own (a null intent), the app may be in
        // the background, where Android 12 and later refuse a foreground start with an exception.
        // That must stop the watcher, not crash the app: the alarm still covers nudges, and the
        // next time the app is opened it starts the watcher again.
        val started = runCatching {
            val notification = Notifier.watching(this)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(Notifier.WATCH_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else {
                startForeground(Notifier.WATCH_ID, notification)
            }
        }
        if (started.isFailure) {
            Log.w(TAG, "could not start in the foreground; stopping", started.exceptionOrNull())
            stopSelf()
            return START_NOT_STICKY
        }

        if (job?.isActive != true) job = scope.launch { watch() }
        return START_STICKY
    }

    /** Held only while a visit is under way; it lets go by itself if the loop ever stops. */
    private val awake: PowerManager.WakeLock by lazy {
        getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Money:payment-visit")
            .apply { setReferenceCounted(false) }
    }

    private fun letSleep() {
        if (awake.isHeld) awake.release()
    }

    override fun onDestroy() {
        scope.cancel()
        letSleep()
        super.onDestroy()
    }

    /**
     * Looks every [POLL_MS] for a finished visit that has sat for the settle window, then hands
     * over to [NudgeCheck]. Latency is the wait plus at most one short poll.
     */
    private suspend fun watch() {
        val app = applicationContext as? MoneyApp ?: run {
            Log.w(TAG, "no MoneyApp; watcher not starting")
            return
        }
        val watcher = UsageWatcher(applicationContext)
        var handledEnd = 0L
        Log.i(TAG, "watcher loop started")

        while (scope.isActive) {
            var pause = POLL_MS
            runCatching {
                // Nothing to watch for once fast nudges or nudges themselves are off, or usage
                // access was taken back: a notification that says "watching" would then be false.
                if (!wanted(app) || !watcher.hasAccess()) {
                    stopSelf()
                    return
                }
                val now = MoneyClock.now()
                val settle = NudgeCheck.settleFor(app.container)
                val log = watcher.visitsSince(now - LOOKBACK_MS, now, AppSource.WATCHED_PACKAGES)

                // Pay, press the power button, and the processor sleeps, and this loop with it, in
                // the middle of the half minute it is counting. So the phone is kept awake, but
                // only from a payment app opening until its nudge has gone out.
                val underWay = log.isUnderWay(now, settle)
                if (underWay) {
                    awake.acquire(AWAKE_MS)
                    pause = BUSY_POLL_MS
                }

                val ripe = log.finished
                    .filter { it.lengthMs >= NudgeRules.MIN_VISIT_MS }
                    .filter { now - it.endedAt >= NudgeRules.waitFor(it, settle) }
                    .maxByOrNull { it.endedAt }
                val due = NudgeCheck.nextLookAt?.let { now >= it } == true

                // One hand-over per visit, and one whenever something held back comes due: there
                // is no reason to wake the database every five seconds otherwise.
                // Back in an app whose nudge is already up: it came too soon, and must go at once.
                val tooSoon = NudgeStep.continued(NudgeCheck.asked, log).isNotEmpty()
                if (due || tooSoon || (ripe != null && ripe.endedAt > handledEnd)) {
                    Log.i(TAG, "handing to NudgeCheck: ripe=${ripe?.endedAt} due=$due tooSoon=$tooSoon")
                    if (ripe != null) handledEnd = ripe.endedAt
                    NudgeCheck.runOnce(applicationContext)
                }
                if (!underWay) letSleep()
            }.onFailure { Log.w(TAG, "watch poll failed", it) }
            delay(pause)
        }
    }

    companion object {
        private const val TAG = "PaymentWatch"

        /** How often to look when no payment app is open. */
        const val POLL_MS: Long = 5_000

        /** And while one is, or its nudge is due: this is what the nudge can be late by. */
        private const val BUSY_POLL_MS: Long = 2_000

        /** Renewed at every look while a visit is under way, so it only has to outlast a few. */
        private const val AWAKE_MS: Long = 4 * POLL_MS

        /** Far enough back to catch a visit the service was started just after. */
        private const val LOOKBACK_MS: Long = 10 * 60 * 1000

        const val ACTION_STOP = "com.moneytracker.STOP_WATCHING"

        /**
         * Starts the watcher only when it has something to do: fast nudges on, nudges after a
         * payment on, and usage access granted. Safe to call repeatedly.
         */
        suspend fun startIfWanted(app: MoneyApp) {
            if (!wanted(app)) return
            if (!UsageWatcher(app).hasAccess()) return
            start(app)
        }

        private suspend fun wanted(app: MoneyApp): Boolean =
            app.container.state.get(StateKeys.FAST_NUDGES) != "0" &&
                app.container.state.get(StateKeys.NUDGE_AFTER_PAYMENT) != "0"

        private fun start(context: Context) {
            val intent = Intent(context.applicationContext, PaymentWatchService::class.java)
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.applicationContext.startForegroundService(intent)
                } else {
                    context.applicationContext.startService(intent)
                }
            }
        }

        fun stop(context: Context) {
            runCatching {
                context.applicationContext.stopService(
                    Intent(context.applicationContext, PaymentWatchService::class.java),
                )
            }
        }
    }
}
