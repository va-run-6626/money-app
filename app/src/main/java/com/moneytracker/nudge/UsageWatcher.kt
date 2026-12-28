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
        val event = UsageEvents.Event()
        while (events.getNextEvent(event)) {
            val name = event.packageName ?: continue
            if (name !in packages) continue
            val opened = when (event.eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED -> true
                UsageEvents.Event.ACTIVITY_PAUSED -> false
                else -> continue
            }
            steps += ScreenStep(name, event.className.orEmpty(), opened, event.timeStamp)
        }
        return VisitLog.of(steps, now)
    }

    private companion object {
        val NOTHING = VisitLog(emptyList(), emptyList())
    }
}
