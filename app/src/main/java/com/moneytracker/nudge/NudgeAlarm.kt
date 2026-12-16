package com.moneytracker.nudge

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.moneytracker.MoneyApp
import com.moneytracker.domain.MoneyClock
import com.moneytracker.domain.nudge.NudgeRules
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Android will not tell an app when another app opens, so the only way to notice a payment app
 * is to look. This looks every four minutes.
 *
 * The alarm is deliberately **inexact**: an exact alarm would need a permission meant for
 * calendars and timers, and would wake a sleeping phone to ask about a payment. Inexact means
 * the system delivers it when it is already awake — prompt while you are using the phone,
 * deferred while it is in your pocket, which is exactly the right trade for a nudge.
 */
object NudgeAlarm {

    private const val REQUEST = 424_244
    private const val ACTION = "com.moneytracker.CHECK_FOR_PAYMENTS"

    /** Matching the settle window: by the time a visit qualifies, a check is due. */
    val INTERVAL_MS: Long = NudgeRules.SETTLE_MS

    fun schedule(context: Context) {
        scheduleAt(context, MoneyClock.now() + INTERVAL_MS)
    }

    /**
     * Books the next look for [atMs], clamped so a stale timestamp cannot schedule the past and
     * spin, and never further out than one interval.
     *
     * RTC_WAKEUP, not RTC: a plain RTC alarm does not wake the phone, so with the screen off it
     * simply did not fire — the nudge never arrived at all, which is the one case it exists for.
     * setAndAllowWhileIdle gets through Doze; Android rate-limits it to roughly once every nine
     * minutes while idle, which is the floor for this path and the reason the watcher exists.
     */
    fun scheduleAt(context: Context, atMs: Long) {
        val alarms = context.getSystemService(AlarmManager::class.java) ?: return
        val now = MoneyClock.now()
        val at = atMs.coerceIn(now + 1_000, now + INTERVAL_MS)
        runCatching {
            alarms.setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                at,
                pendingIntent(context),
            )
        }
    }

    fun cancel(context: Context) {
        val alarms = context.getSystemService(AlarmManager::class.java) ?: return
        runCatching { alarms.cancel(pendingIntent(context)) }
    }

    private fun pendingIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context,
        REQUEST,
        Intent(context, NudgeAlarmReceiver::class.java).setAction(ACTION),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
}

/**
 * Runs the check and immediately books the next look. Alarms do not survive a reboot, so this
 * also listens for BOOT_COMPLETED and starts the chain again.
 */
class NudgeAlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val appContext = context.applicationContext
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            NudgeAlarm.schedule(appContext)
            val app = appContext as? MoneyApp
            if (app != null) {
                val pendingBoot = goAsync()
                app.container.scope.launch {
                    try {
                        PaymentWatchService.startIfWanted(app)
                    } finally {
                        pendingBoot.finish()
                    }
                }
            }
            return
        }
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            var booked = false
            try {
                // A run that finishes books its own next look, aimed at the moment the earliest
                // pending visit qualifies. Booking a flat interval here as well would replace it.
                booked = NudgeCheck.runOnce(appContext)
            } finally {
                if (!booked) NudgeAlarm.schedule(appContext)
                pending.finish()
            }
        }
    }
}
