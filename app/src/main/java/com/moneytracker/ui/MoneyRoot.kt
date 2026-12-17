package com.moneytracker.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.moneytracker.data.repo.StateKeys
import com.moneytracker.domain.MoneyClock
import com.moneytracker.ui.accounts.AccountsScreen
import com.moneytracker.ui.accounts.ReconcileScreen
import com.moneytracker.ui.activity.ActivityScreen
import com.moneytracker.ui.activity.ManualEntryScreen
import com.moneytracker.ui.backup.BackupScreen
import com.moneytracker.ui.capture.MerchantRulesScreen
import com.moneytracker.ui.capture.PermissionsScreen
import com.moneytracker.ui.common.container
import com.moneytracker.ui.design.LocalMoney
import com.moneytracker.ui.endofday.EndOfDaySheet
import com.moneytracker.ui.home.HomeScreen
import com.moneytracker.ui.month.MonthScreen
import com.moneytracker.ui.onboarding.OnboardingFlow
import com.moneytracker.ui.plan.PlanSettingsScreen
import com.moneytracker.ui.quickadd.QuickAddScreen
import com.moneytracker.ui.settings.HelpScreen
import com.moneytracker.ui.settings.SettingsScreen
import com.moneytracker.ui.summary.SummaryScreen
import com.moneytracker.ui.trackers.CardBillScreen
import com.moneytracker.ui.trackers.GoalEditorScreen
import com.moneytracker.ui.trackers.GoalsScreen
import com.moneytracker.ui.trackers.HoldingEditorScreen
import com.moneytracker.ui.trackers.HoldingScreen
import com.moneytracker.ui.trackers.LendingEditorScreen
import com.moneytracker.ui.trackers.LendingScreen
import com.moneytracker.ui.trackers.LoanEditorScreen
import com.moneytracker.ui.trackers.LoanScreen
import com.moneytracker.ui.trackers.NetWorthScreen
import com.moneytracker.ui.trackers.SipEditorScreen
import com.moneytracker.ui.trackers.SipScreen
import com.moneytracker.ui.trackers.TrackersScreen
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.time.YearMonth

private const val ENTRY_ROUTE = "entry"
private const val QUICK_ADD_ROUTE = "quickadd"
/** Before the saved "day done" mark has been read, so the sheet doesn't flash on a rebuild. */
private const val END_OF_DAY_LOADING = "\u0000"
private const val CARD_BILL_ROUTE = "trackers/card"
private const val LOAN_ROUTE = "trackers/loan"
private const val LOAN_EDIT_ROUTE = "trackers/loan-edit"
private const val NET_WORTH_ROUTE = "trackers/net-worth"
private const val LENDING_ROUTE = "trackers/lending"
private const val LENDING_EDIT_ROUTE = "trackers/lending-edit"
private const val SIP_ROUTE = "trackers/sip"
private const val SIP_EDIT_ROUTE = "trackers/sip-edit"
private const val HOLDING_ROUTE = "trackers/holding"
private const val HOLDING_EDIT_ROUTE = "trackers/holding-edit"
private const val GOALS_ROUTE = "trackers/goals"
private const val GOAL_EDIT_ROUTE = "trackers/goal-edit"
private const val SUMMARY_ROUTE = "month/summary"

/**
 * Setup runs before anything else, and only once. While the flag is still being read the
 * screen stays the page colour rather than flashing one state and then the other.
 */
@Composable
fun MoneyRoot(
    openTxId: Long? = null,
    forceSetup: Boolean = false,
    /** Set when the 21:30 notification was tapped; one value per tap. */
    openEndOfDay: String? = null,
) {
    val container = container()
    val setUp: Boolean? by remember(container) {
        container.state.observe(StateKeys.SETUP_DONE).map { it == "1" }
    }.collectAsStateWithLifecycle(initialValue = null)
    val scope = rememberCoroutineScope()

    when {
        // A forced preview of setup never reaches MainApp, so drop the "open the plan"
        // note it leaves; otherwise the plan would open on the next normal launch.
        forceSetup -> OnboardingFlow(onDone = {
            scope.launch { container.state.remove(StateKeys.OPEN_PLAN_ONCE) }
        })
        setUp == null -> Box(Modifier.fillMaxSize().background(LocalMoney.current.page))
        setUp == false -> OnboardingFlow(onDone = {})
        else -> MainApp(openTxId, openEndOfDay)
    }
}

@Composable
private fun MainApp(openTxId: Long?, openEndOfDay: String?) {
    val nav = rememberNavController()
    val container = container()

    // What a notification asked to open is opened once. The activity is rebuilt on rotation and
    // on a restore with the same intent, and the back stack comes back by itself then.
    var openedTx by rememberSaveable { mutableStateOf<Long?>(null) }
    var openedEndOfDay by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(openTxId) {
        if (openTxId != null && openTxId != openedTx) {
            openedTx = openTxId
            nav.navigate("$ENTRY_ROUTE?id=$openTxId")
        }
    }
    // The 21:30 notification opens the end-of-day sheet over Home. It stays open, but out of
    // sight, while a lending or Quick add it led to is on screen, and is back on return to Home.
    // Held as the day it was opened, so a sheet left out of sight never comes back on another day,
    // and never once the day is marked done, even if the activity is rebuilt mid-answer.
    var endOfDayOpenedOn by rememberSaveable { mutableStateOf<String?>(null) }
    var endOfDayTab by rememberSaveable { mutableIntStateOf(0) }
    val endOfDayDone by remember(container) {
        container.state.observe(StateKeys.END_OF_DAY_DONE)
    }.collectAsStateWithLifecycle(initialValue = END_OF_DAY_LOADING)
    LaunchedEffect(openEndOfDay) {
        if (openEndOfDay != null && openEndOfDay != openedEndOfDay) {
            openedEndOfDay = openEndOfDay
            nav.navigate(TopLevel.HOME.route) {
                popUpTo(nav.graph.findStartDestination().id)
                launchSingleTop = true
            }
            endOfDayTab = 0
            endOfDayOpenedOn = MoneyClock.dateOf(MoneyClock.now()).toString()
        }
    }

    // Setup ended on "Set it up now": open the plan once, over Home, so Back lands on Home.
    LaunchedEffect(Unit) {
        if (container.state.get(StateKeys.OPEN_PLAN_ONCE) == "1") {
            container.state.remove(StateKeys.OPEN_PLAN_ONCE)
            nav.navigate("settings/plan")
        }
    }

    val currentRoute = nav.currentBackStackEntryAsState().value?.destination?.route

    // A tab is a place, not a step: going to one keeps each tab's own history. The month opens
    // over Home but is not part of Home's history: leaving it for any tab drops it first, or
    // the tab switch would save it under Home and tapping Home later would bring it back.
    fun goTab(destination: TopLevel) {
        if (currentRoute == TopLevel.MONTH.route) {
            nav.popBackStack(TopLevel.HOME.route, inclusive = false)
            if (destination == TopLevel.HOME) return
        }
        nav.navigate(destination.route) {
            popUpTo(nav.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }
    val onTab = TopLevel.tabFor(currentRoute) != null

    Box(Modifier.fillMaxSize().background(LocalMoney.current.page)) {
        NavHost(navController = nav, startDestination = TopLevel.HOME.route) {
            composable(TopLevel.HOME.route) {
                HomeScreen(
                    onUncategorised = { nav.navigate(TopLevel.ACTIVITY.route) },
                    onPlan = { nav.navigate("settings/plan") },
                    onSettings = { nav.navigate(TopLevel.SETTINGS.route) },
                    onMonth = { nav.navigate(TopLevel.MONTH.route) { launchSingleTop = true } },
                    onReminders = { nav.navigate("settings/permissions") },
                    onAllActivity = { nav.navigate(TopLevel.ACTIVITY.route) },
                    onOpenTransaction = { id -> nav.navigate("$ENTRY_ROUTE?id=$id") },
                )
            }
            composable(TopLevel.ACTIVITY.route) {
                ActivityScreen(onEdit = { id -> nav.navigate("$ENTRY_ROUTE?id=$id") })
            }
            composable(TopLevel.MONTH.route) {
                MonthScreen(onSummary = { month -> nav.navigate("$SUMMARY_ROUTE?month=$month") })
            }
            composable(
                "$SUMMARY_ROUTE?month={month}",
                arguments = listOf(navArgument("month") { type = NavType.StringType; defaultValue = "" }),
            ) { entry ->
                // A month that can't be read falls back to last month, the summary's usual subject.
                val month = entry.arguments?.getString("month")
                    ?.let { runCatching { YearMonth.parse(it) }.getOrNull() }
                    ?: MoneyClock.monthOf(MoneyClock.now()).minusMonths(1)
                SummaryScreen(month = month, onBack = { nav.popBackStack() })
            }
            composable(TopLevel.ACCOUNTS.route) {
                AccountsScreen(
                    onReconcile = { nav.navigate("accounts/reconcile") },
                    onCardBill = { nav.navigate(CARD_BILL_ROUTE) },
                    onTrackers = { goTab(TopLevel.TRACKERS) },
                )
            }
            composable(CARD_BILL_ROUTE) {
                CardBillScreen(onBack = { nav.popBackStack() })
            }
            composable(TopLevel.TRACKERS.route) {
                TrackersScreen(
                    onLoan = { id -> nav.navigate("$LOAN_ROUTE/$id") },
                    onAddLoan = { nav.navigate(LOAN_EDIT_ROUTE) },
                    onCardBill = { nav.navigate(CARD_BILL_ROUTE) },
                    onNetWorth = { nav.navigate(NET_WORTH_ROUTE) },
                    onLending = { nav.navigate(LENDING_ROUTE) },
                    onSip = { id -> nav.navigate("$SIP_ROUTE/$id") },
                    onAddSip = { nav.navigate(SIP_EDIT_ROUTE) },
                    onHolding = { id -> nav.navigate("$HOLDING_ROUTE/$id") },
                    onAddHolding = { nav.navigate(HOLDING_EDIT_ROUTE) },
                    onGoals = { nav.navigate(GOALS_ROUTE) },
                )
            }
            composable(
                "$SIP_ROUTE/{id}",
                arguments = listOf(navArgument("id") { type = NavType.LongType }),
            ) { entry ->
                val id = entry.arguments?.getLong("id") ?: -1L
                SipScreen(
                    sipId = id,
                    onBack = { nav.popBackStack() },
                    onEdit = { nav.navigate("$SIP_EDIT_ROUTE?id=$id") },
                )
            }
            composable(
                "$SIP_EDIT_ROUTE?id={id}",
                arguments = listOf(navArgument("id") { type = NavType.LongType; defaultValue = -1L }),
            ) { entry ->
                val id = (entry.arguments?.getLong("id") ?: -1L).takeIf { it > 0 }
                // Leave only while this editor is still on top, so a save that lands after back
                // was pressed doesn't close the screen behind it too.
                val onTop = { nav.currentBackStackEntry?.id == entry.id }
                SipEditorScreen(
                    sipId = id,
                    onBack = { if (onTop()) nav.popBackStack() },
                    // A new SIP opens on its own screen; an edit goes back to the one it came from.
                    onSaved = { savedId ->
                        if (onTop()) {
                            nav.popBackStack()
                            if (id == null) nav.navigate("$SIP_ROUTE/$savedId")
                        }
                    },
                    onDeleted = { if (onTop()) nav.popBackStack(TopLevel.TRACKERS.route, inclusive = false) },
                )
            }
            composable(
                "$HOLDING_ROUTE/{id}",
                arguments = listOf(navArgument("id") { type = NavType.LongType }),
            ) { entry ->
                val id = entry.arguments?.getLong("id") ?: -1L
                HoldingScreen(
                    holdingId = id,
                    onBack = { nav.popBackStack() },
                    onUpdate = { nav.navigate("$HOLDING_EDIT_ROUTE?id=$id") },
                )
            }
            composable(
                "$HOLDING_EDIT_ROUTE?id={id}",
                arguments = listOf(navArgument("id") { type = NavType.LongType; defaultValue = -1L }),
            ) { entry ->
                val id = (entry.arguments?.getLong("id") ?: -1L).takeIf { it > 0 }
                val onTop = { nav.currentBackStackEntry?.id == entry.id }
                HoldingEditorScreen(
                    holdingId = id,
                    onBack = { if (onTop()) nav.popBackStack() },
                    onSaved = { savedId ->
                        if (onTop()) {
                            nav.popBackStack()
                            if (id == null) nav.navigate("$HOLDING_ROUTE/$savedId")
                        }
                    },
                    onDeleted = { if (onTop()) nav.popBackStack(TopLevel.TRACKERS.route, inclusive = false) },
                )
            }
            composable(
                "$GOALS_ROUTE?from={from}",
                arguments = listOf(navArgument("from") { type = NavType.StringType; defaultValue = "" }),
            ) { entry ->
                GoalsScreen(
                    back = if (entry.arguments?.getString("from") == "lending") "Lending" else "Trackers",
                    onBack = { nav.popBackStack() },
                    onOpen = { id -> nav.navigate("$GOAL_EDIT_ROUTE?id=$id") },
                    onAdd = { nav.navigate(GOAL_EDIT_ROUTE) },
                )
            }
            composable(
                "$GOAL_EDIT_ROUTE?id={id}",
                arguments = listOf(navArgument("id") { type = NavType.LongType; defaultValue = -1L }),
            ) { entry ->
                val id = (entry.arguments?.getLong("id") ?: -1L).takeIf { it > 0 }
                val leave: () -> Unit = { if (nav.currentBackStackEntry?.id == entry.id) nav.popBackStack() }
                GoalEditorScreen(goalId = id, onBack = leave, onDone = leave)
            }
            composable(NET_WORTH_ROUTE) {
                NetWorthScreen(onBack = { nav.popBackStack() })
            }
            composable(LENDING_ROUTE) {
                LendingScreen(
                    onBack = { nav.popBackStack() },
                    onOpen = { id -> nav.navigate("$LENDING_EDIT_ROUTE?id=$id") },
                    onAdd = { nav.navigate(LENDING_EDIT_ROUTE) },
                    onGoals = { nav.navigate("$GOALS_ROUTE?from=lending") },
                )
            }
            composable(
                "$LENDING_EDIT_ROUTE?id={id}",
                arguments = listOf(navArgument("id") { type = NavType.LongType; defaultValue = -1L }),
            ) { entry ->
                val id = (entry.arguments?.getLong("id") ?: -1L).takeIf { it > 0 }
                // Leave only while this editor is still on top, so a save or settle that finishes
                // after back was pressed doesn't close the lending list too.
                val leaveEditor: () -> Unit = { if (nav.currentBackStackEntry?.id == entry.id) nav.popBackStack() }
                LendingEditorScreen(
                    lendingId = id,
                    onBack = leaveEditor,
                    onDone = leaveEditor,
                )
            }
            composable(
                "$LOAN_ROUTE/{id}",
                arguments = listOf(navArgument("id") { type = NavType.LongType }),
            ) { entry ->
                val id = entry.arguments?.getLong("id") ?: -1L
                LoanScreen(
                    loanId = id,
                    onBack = { nav.popBackStack() },
                    onEdit = { nav.navigate("$LOAN_EDIT_ROUTE?id=$id") },
                )
            }
            composable(
                "$LOAN_EDIT_ROUTE?id={id}",
                arguments = listOf(navArgument("id") { type = NavType.LongType; defaultValue = -1L }),
            ) { entry ->
                val id = (entry.arguments?.getLong("id") ?: -1L).takeIf { it > 0 }
                LoanEditorScreen(
                    loanId = id,
                    onBack = { nav.popBackStack() },
                    // A new loan opens on its own screen; an edit goes back to the one it came from.
                    onSaved = { savedId ->
                        nav.popBackStack()
                        if (id == null) nav.navigate("$LOAN_ROUTE/$savedId")
                    },
                    onDeleted = { nav.popBackStack(TopLevel.TRACKERS.route, inclusive = false) },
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
            composable(
                "$QUICK_ADD_ROUTE?inflow={inflow}",
                arguments = listOf(navArgument("inflow") { type = NavType.BoolType; defaultValue = false }),
            ) { entry ->
                QuickAddScreen(
                    suggestedAccountId = null,
                    suggestedTime = null,
                    inflow = entry.arguments?.getBoolean("inflow") == true,
                    onClose = { nav.popBackStack() },
                    onMore = {
                        nav.popBackStack()
                        nav.navigate(ENTRY_ROUTE)
                    },
                )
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
                    onHelp = { nav.navigate("settings/help") },
                    // Opened over Settings rather than as a tab, so Back comes back here.
                    onAccounts = { nav.navigate(TopLevel.ACCOUNTS.route) },
                    onTrackers = { nav.navigate(TopLevel.TRACKERS.route) },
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
            composable("settings/help") {
                HelpScreen(onBack = { nav.popBackStack() })
            }
            composable("settings/permissions") {
                PermissionsScreen(onBack = { nav.popBackStack() })
            }
        }

        if (onTab) {
            MoneyNavBar(
                current = currentRoute,
                onSelect = { destination -> goTab(destination) },
                onAdd = { nav.navigate(QUICK_ADD_ROUTE) },
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }

        val today = MoneyClock.dateOf(MoneyClock.now()).toString()
        val endOfDayShows = endOfDayOpenedOn == today &&
            endOfDayDone != END_OF_DAY_LOADING && endOfDayDone != today
        if (endOfDayShows && currentRoute == TopLevel.HOME.route) {
            EndOfDaySheet(
                onDismiss = { endOfDayOpenedOn = null },
                tab = endOfDayTab,
                onTab = { endOfDayTab = it },
                onLending = { id -> nav.navigate("$LENDING_EDIT_ROUTE?id=$id") },
                onMoneyIn = { nav.navigate("$QUICK_ADD_ROUTE?inflow=true") },
                onOpenTransaction = { id -> nav.navigate("$ENTRY_ROUTE?id=$id") },
            )
        }
    }
}
