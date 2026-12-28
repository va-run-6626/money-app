package com.moneytracker.nudge

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Process
import com.moneytracker.domain.nudge.ScreenStep
import com.moneytracker.domain.nudge.VisitLog

/**
 * Reads Android's usage statistics to find out when a payment app was open.
 *
 * This is all the system will tell us: which app, and for how long. There is no amount and no
 * payee — that is the price of not using an accessibility service, which payment apps block.
 */
class UsageWatcher(private val context: Context) {

    fun hasAccess(): Boolean {
        val appOps = context.getSystemService(AppOpsManager::class.java) ?: return false
        val mode = appOps.unsafeCheckOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS,
            Process.myUid(),
            context.packageName,
        )
        return mode == AppOpsManager.MODE_ALLOWED
    }

    /** Visits to [packages] between [since] and [now], over and still going on. */
    fun visitsSince(since: Long, now: Long, packages: Set<String>): VisitLog {
        if (!hasAccess()) return NOTHING
        val usage = context.getSystemService(UsageStatsManager::class.java) ?: return NOTHING
        val events = runCatching { usage.queryEvents(since, now) }.getOrNull() ?: return NOTHING

        val steps = mutableListOf<ScreenStep>()
        val elsewhere = mutableListOf<Long>()
        var inMoney = false
        val event = UsageEvents.Event()
        while (events.getNextEvent(event)) {
            if (event.eventType == UsageEvents.Event.SCREEN_NON_INTERACTIVE) elsewhere += event.timeStamp
            val name = event.packageName ?: continue
            val opened = when (event.eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED -> true
                UsageEvents.Event.ACTIVITY_PAUSED -> false
                else -> continue
            }
            val screen = event.className.orEmpty()
            if (name in packages) steps += ScreenStep(name, screen, opened, event.timeStamp)
            if (name == context.packageName) inMoney = opened
            if (opened && !isAskingWhoYouAre(name, screen)) elsewhere += event.timeStamp
        }
        // Someone who came straight here is probably logging the payment. Asking them about it
        // while they type is the one time the quick nudge can only get in the way.
        return VisitLog.of(steps, now, if (inMoney) emptyList() else elsewhere)
    }

    /** The phone's own PIN or fingerprint page, which payment apps put up over themselves. */
    private fun isAskingWhoYouAre(packageName: String, screen: String) =
        packageName == "com.android.settings" && screen.contains(".password.")

    private companion object {
        val NOTHING = VisitLog(emptyList(), emptyList())
    }
}
