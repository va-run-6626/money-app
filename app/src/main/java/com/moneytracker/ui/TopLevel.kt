package com.moneytracker.ui

/**
 * The destinations with a route of their own. Only [tabs] appear in the bar: the bar is for
 * the daily loop, and settings is reached from the top of Home, where you already are.
 */
enum class TopLevel(val route: String, val label: String) {
    HOME("home", "Home"),
    ACTIVITY("activity", "Activity"),
    MONTH("month", "Month"),
    ACCOUNTS("accounts", "Accounts"),
    SETTINGS("settings", "Settings");

    companion object {
        val tabs = listOf(HOME, ACTIVITY, MONTH, ACCOUNTS)
    }
}
