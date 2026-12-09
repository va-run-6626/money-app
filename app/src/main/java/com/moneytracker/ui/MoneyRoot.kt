package com.moneytracker.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.navArgument
import com.moneytracker.data.repo.StateKeys
import com.moneytracker.ui.common.container
import com.moneytracker.ui.design.LocalMoney
import com.moneytracker.ui.onboarding.OnboardingFlow
import kotlinx.coroutines.flow.map
import com.moneytracker.ui.activity.ManualEntryScreen
import com.moneytracker.ui.accounts.AccountsScreen
import com.moneytracker.ui.accounts.ReconcileScreen
import com.moneytracker.ui.backup.BackupScreen
import com.moneytracker.ui.capture.MerchantRulesScreen
import com.moneytracker.ui.home.HomeScreen
import com.moneytracker.ui.month.MonthScreen
import com.moneytracker.ui.plan.PlanSettingsScreen
import com.moneytracker.ui.capture.PermissionsScreen
import com.moneytracker.ui.settings.SettingsScreen
import com.moneytracker.ui.activity.TransactionListScreen

private const val ENTRY_ROUTE = "entry"

/**
 * Setup runs before anything else, and only once. While the flag is still being read the screen
 * stays the page colour rather than flashing one state and then the other.
 */
@Composable
fun MoneyRoot(openTxId: Long? = null, forceSetup: Boolean = false) {
    val container = container()
    val setUp: Boolean? by remember(container) {
        container.state.observe(StateKeys.SETUP_DONE).map { it == "1" }
    }.collectAsStateWithLifecycle(initialValue = null)

    when {
        forceSetup -> OnboardingFlow(onDone = {})
        setUp == null -> Box(Modifier.fillMaxSize().background(LocalMoney.current.page))
        setUp == false -> OnboardingFlow(onDone = {})
        else -> MainApp(openTxId)
    }
}

@Composable
private fun MainApp(openTxId: Long?) {
    val nav = rememberNavController()

    LaunchedEffect(openTxId) {
        if (openTxId != null) nav.navigate("$ENTRY_ROUTE?id=$openTxId")
    }

    val current = nav.currentBackStackEntryAsState().value?.destination
    val onTopLevel = TopLevel.entries.any { dest ->
        current?.hierarchy?.any { it.route == dest.route } == true
    }

    Scaffold(
        bottomBar = {
            if (onTopLevel) {
                NavigationBar {
                    TopLevel.entries.forEach { dest ->
                        NavigationBarItem(
                            selected = current?.hierarchy?.any { it.route == dest.route } == true,
                            onClick = {
                                nav.navigate(dest.route) {
                                    popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(dest.icon(), contentDescription = null) },
                            label = { Text(dest.label) },
                        )
                    }
                }
            }
        },
    ) { padding ->
        NavHost(
            navController = nav,
            startDestination = TopLevel.HOME.route,
            modifier = Modifier.padding(padding),
        ) {
            composable(TopLevel.HOME.route) {
                HomeScreen(
                    onUncategorised = { nav.navigate(TopLevel.ACTIVITY.route) },
                    onSetUp = { nav.navigate(TopLevel.SETTINGS.route) },
                    onAdd = { nav.navigate(ENTRY_ROUTE) },
                )
            }
            composable(TopLevel.MONTH.route) { MonthScreen() }
            composable(TopLevel.ACTIVITY.route) {
                TransactionListScreen(
                    onAdd = { nav.navigate(ENTRY_ROUTE) },
                    onEdit = { id -> nav.navigate("$ENTRY_ROUTE?id=$id") },
                )
            }
            composable(
                route = "$ENTRY_ROUTE?id={id}",
                arguments = listOf(
                    navArgument("id") { type = NavType.LongType; defaultValue = -1L },
                ),
            ) { entry ->
                val id = entry.arguments?.getLong("id") ?: -1L
                ManualEntryScreen(
                    editId = id.takeIf { it > 0 },
                    onDone = { nav.popBackStack() },
                )
            }
            composable(TopLevel.ACCOUNTS.route) {
                AccountsScreen(onReconcile = { nav.navigate("accounts/reconcile") })
            }
            composable("accounts/reconcile") {
                ReconcileScreen(onBack = { nav.popBackStack() })
            }
            composable(TopLevel.SETTINGS.route) {
                SettingsScreen(
                    onPermissions = { nav.navigate("settings/permissions") },
                    onMerchantRules = { nav.navigate("settings/merchants") },
                    onPlan = { nav.navigate("settings/plan") },
                    onBackup = { nav.navigate("settings/backup") },
                )
            }
            composable("settings/merchants") {
                MerchantRulesScreen(onBack = { nav.popBackStack() })
            }
            composable("settings/backup") {
                BackupScreen(onBack = { nav.popBackStack() })
            }
            composable("settings/plan") {
                PlanSettingsScreen(onBack = { nav.popBackStack() })
            }
            composable("settings/permissions") {
                PermissionsScreen(onBack = { nav.popBackStack() })
            }

        }
    }
}

@Composable
private fun Placeholder(title: String, note: String) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(title, style = MaterialTheme.typography.headlineSmall)
        Text(note, style = MaterialTheme.typography.bodyMedium)
    }
}
