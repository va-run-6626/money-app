package com.moneytracker.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBox
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Settings
import androidx.compose.ui.graphics.vector.ImageVector

/** The five tabs. Each milestone replaces one placeholder with the real screen. */
enum class TopLevel(val route: String, val label: String, val note: String) {
    HOME("home", "Home", "Dashboard lands in M4."),
    ACTIVITY("activity", "Activity", "Transactions and manual entry land in M1."),
    ACCOUNTS("accounts", "Accounts", "Balances and reconcile land in M3."),
    MONTH("month", "Month", "Plan vs actual lands in M4."),
    SETTINGS("settings", "Settings", "Plan, parser rules and backup land in M4/M5.");

    fun icon(): ImageVector = when (this) {
        HOME -> Icons.Filled.Home
        ACTIVITY -> Icons.Filled.List
        ACCOUNTS -> Icons.Filled.AccountBox
        MONTH -> Icons.Filled.DateRange
        SETTINGS -> Icons.Filled.Settings
    }
}
