package com.moneytracker.nudge

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Process
import com.moneytracker.domain.nudge.AppVisit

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

    /** Finished visits to [packages] between [since] and [now], newest last. */
    fun visitsSince(since: Long, now: Long, packages: Set<String>): List<AppVisit> {
        if (!hasAccess()) return emptyList()
        val usage = context.getSystemService(UsageStatsManager::class.java) ?: return emptyList()
        val events = runCatching { usage.queryEvents(since, now) }.getOrNull() ?: return emptyList()

        val openedAt = HashMap<String, Long>()
        val visits = mutableListOf<AppVisit>()
        val event = UsageEvents.Event()
        while (events.getNextEvent(event)) {
            val name = event.packageName ?: continue
            if (name !in packages) continue
            when (event.eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED -> openedAt[name] = event.timeStamp
                UsageEvents.Event.ACTIVITY_PAUSED -> {
                    val started = openedAt.remove(name) ?: continue
                    if (event.timeStamp > started) {
                        visits += AppVisit(name, started, event.timeStamp)
                    }
                }
            }
        }
        return visits.sortedBy { it.endedAt }
    }
}
