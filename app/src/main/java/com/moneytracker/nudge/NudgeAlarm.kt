package com.moneytracker.nudge

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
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
        val alarms = context.getSystemService(AlarmManager::class.java) ?: return
        runCatching {
            alarms.set(
                AlarmManager.RTC,
                MoneyClock.now() + INTERVAL_MS,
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
            return
        }
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                NudgeCheck.runOnce(appContext)
            } finally {
                NudgeAlarm.schedule(appContext)
                pending.finish()
            }
        }
    }
}
