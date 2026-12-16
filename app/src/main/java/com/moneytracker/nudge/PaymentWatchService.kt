package com.moneytracker.nudge

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import com.moneytracker.MoneyApp
import com.moneytracker.capture.Notifier
import com.moneytracker.data.repo.StateKeys
import com.moneytracker.domain.MoneyClock
import com.moneytracker.domain.nudge.NudgeRules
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
 * Watches for a payment app being closed, so the nudge can arrive about half a minute later.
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

        val notification = Notifier.watching(this)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(Notifier.WATCH_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(Notifier.WATCH_ID, notification)
        }

        if (job?.isActive != true) job = scope.launch { watch() }
        return START_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    /**
     * Looks every [POLL_MS] for a finished visit that has sat for the settle window, then hands
     * over to [NudgeCheck]. Latency is the settle window plus at most one poll.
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
            runCatching {
                if (app.container.state.get(StateKeys.FAST_NUDGES) == "0") {
                    stopSelf()
                    return
                }
                if (watcher.hasAccess()) {
                    val now = MoneyClock.now()
                    val settle = NudgeCheck.settleFor(app.container)
                    val ripe = watcher
                        .visitsSince(now - LOOKBACK_MS, now, AppSource.WATCHED_PACKAGES)
                        .filter { it.lengthMs >= NudgeRules.MIN_VISIT_MS }
                        .filter { now - it.endedAt >= settle }
                        .maxByOrNull { it.endedAt }

                    // One hand-over per visit: NudgeCheck keeps its own quiet period, but there is
                    // no reason to wake the database every five seconds for a visit already dealt
                    // with.
                    if (ripe != null && ripe.endedAt > handledEnd) {
                        Log.i(TAG, "visit ripe, handing to NudgeCheck: ended=\${ripe.endedAt}")
                        handledEnd = ripe.endedAt
                        NudgeCheck.runOnce(applicationContext)
                    }
                }
            }.onFailure { Log.w(TAG, "watch poll failed", it) }
            delay(POLL_MS)
        }
    }

    companion object {
        private const val TAG = "PaymentWatch"

        /** Five seconds: the whole of the error on top of the settle window. */
        const val POLL_MS: Long = 5_000

        /** Far enough back to catch a visit the service was started just after. */
        private const val LOOKBACK_MS: Long = 10 * 60 * 1000

        const val ACTION_STOP = "com.moneytracker.STOP_WATCHING"

        /** Starts the watcher when the setting allows it. Safe to call repeatedly. */
        fun start(context: Context) {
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
