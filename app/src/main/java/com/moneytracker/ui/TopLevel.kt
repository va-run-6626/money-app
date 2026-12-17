package com.moneytracker.ui

/**
 * The destinations with a route of their own. Only [tabs] appear in the bar: the bar is for
 * the daily loop. Settings is reached from the top of Home, and the month from Home's headline,
 * so the bar stays on Home while the month is open.
 */
enum class TopLevel(val route: String, val label: String) {
    HOME("home", "Home"),
    ACTIVITY("activity", "Activity"),
    MONTH("month", "Month"),
    TRACKERS("trackers", "Trackers"),
    ACCOUNTS("accounts", "Accounts"),
    SETTINGS("settings", "Settings");

    companion object {
        val tabs = listOf(HOME, ACTIVITY, TRACKERS, ACCOUNTS)

        /** Routes that show the bar, and which tab it lights while they are open. */
        fun tabFor(route: String?): TopLevel? = when (route) {
            MONTH.route -> HOME
            else -> tabs.firstOrNull { it.route == route }
        }
    }
}
