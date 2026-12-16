package com.moneytracker.ui.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.moneytracker.BuildConfig
import com.moneytracker.data.backup.BackupResult
import com.moneytracker.data.repo.StateKeys
import com.moneytracker.domain.FunState
import com.moneytracker.domain.Money
import com.moneytracker.domain.MoneyClock
import com.moneytracker.domain.PlanCalculator
import com.moneytracker.domain.PlanInput
import com.moneytracker.nudge.UsageWatcher
import com.moneytracker.ui.common.container
import com.moneytracker.ui.design.Caption
import com.moneytracker.ui.design.LocalMoney
import com.moneytracker.ui.design.LocalMoneyType
import com.moneytracker.ui.design.MoneyDims
import com.moneytracker.ui.design.MoneyScreen
import com.moneytracker.ui.design.MoneySwitch
import com.moneytracker.ui.design.Rule
import com.moneytracker.ui.design.gutter
import com.moneytracker.ui.quickadd.QuickAddShortcut
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Settings as one grouped page: who you are, how payments get in, your money, your data, and
 * what leaves the phone. Every switch is the stored setting itself; there is nothing to save.
 */
@Composable
fun SettingsScreen(
    onPermissions: () -> Unit,
    onMerchantRules: () -> Unit,
    onPlan: () -> Unit,
    onBackup: () -> Unit,
    onHelp: () -> Unit,
    onAccounts: () -> Unit,
    onTrackers: () -> Unit,
) {
    val appContainer = container()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val palette = LocalMoney.current
    val type = LocalMoneyType.current

    val name by remember(appContainer) { appContainer.state.observe(StateKeys.PROFILE_NAME) }
        .collectAsStateWithLifecycle(initialValue = null)
    val picture by remember(appContainer) { appContainer.state.observe(StateKeys.PROFILE_PICTURE) }
        .collectAsStateWithLifecycle(initialValue = null)
    // Absent means on: that is what setup and the nudge itself assume.
    val nudgeOn by remember(appContainer) {
        appContainer.state.observe(StateKeys.NUDGE_AFTER_PAYMENT).map { it != "0" }
    }.collectAsStateWithLifecycle(initialValue = true)
    val endOfDayOn by remember(appContainer) {
        appContainer.state.observe(StateKeys.NUDGE_END_OF_DAY).map { it != "0" }
    }.collectAsStateWithLifecycle(initialValue = true)
    val shortcutOn by remember(appContainer) {
        appContainer.state.observe(StateKeys.HOME_SHORTCUT).map { it != "0" }
    }.collectAsStateWithLifecycle(initialValue = true)
    val monthlyPlan by remember(appContainer) {
        appContainer.plan.planInput.map { wholeMonthPlan(it) }
    }.collectAsStateWithLifecycle(initialValue = 0L)
    val accountCount by remember(appContainer) {
        appContainer.accounts.active.map { it.size }
    }.collectAsStateWithLifecycle(initialValue = 0)
    // Read again whenever Settings comes back to the front, so access granted in the system's
    // own settings (or on the permissions page) shows at once.
    var usageAllowed by remember { mutableStateOf(UsageWatcher(context).hasAccess()) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) usageAllowed = UsageWatcher(context).hasAccess()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var lastBackupAt by remember { mutableStateOf<Long?>(null) }
    var backupRead by remember { mutableIntStateOf(0) }
    var backingUp by remember { mutableStateOf(false) }
    var backupNote by remember { mutableStateOf<String?>(null) }
    var confirmWipe by remember { mutableStateOf(false) }

    LaunchedEffect(backupRead) {
        lastBackupAt = appContainer.backup.lastBackupAt()
    }

    fun setSwitch(key: String, on: Boolean) {
        scope.launch { appContainer.state.put(key, if (on) "1" else "0") }
    }

    fun setShortcut(on: Boolean) {
        scope.launch {
            appContainer.state.put(StateKeys.HOME_SHORTCUT, if (on) "1" else "0")
            QuickAddShortcut.apply(context, on)
        }
    }

    // Back up straight away when a folder is already chosen; otherwise the backup screen is
    // where a folder gets chosen.
    fun backUpNow() {
        if (backingUp) return
        scope.launch {
            if (appContainer.backup.savedFolder() == null) {
                onBackup()
                return@launch
            }
            backingUp = true
            val result = appContainer.backup.exportToSavedFolder()
            backingUp = false
            backupNote = when (result) {
                is BackupResult.Failed -> "The backup did not finish: ${result.reason}"
                BackupResult.NoFolder -> "Choose a folder on the backup screen first."
                else -> null
            }
            backupRead++
        }
    }

    MoneyScreen(wash = false) {
        Column(Modifier.verticalScroll(rememberScrollState())) {

            // who
            Row(
                Modifier.fillMaxWidth().gutter().padding(top = 22.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .size(34.dp)
                        .background(palette.raised, CircleShape)
                        .border(1.dp, palette.ink.copy(alpha = 0.1f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(initialOf(name), style = type.secondary, color = palette.muted)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(name?.takeIf { it.isNotBlank() } ?: "You", style = type.row, color = palette.ink)
                    // Only a Google sign-in brings a picture with it, so that is the tell.
                    Text(
                        if (picture.isNullOrBlank()) "name typed, not signed in" else "Google",
                        style = type.footnote,
                        color = palette.label,
                    )
                }
                Text("v" + BuildConfig.VERSION_NAME, style = type.footnote, color = palette.label)
            }

            GroupHeading("How payments get in", top = 22.dp, rule = false)
            SettingRow(
                title = "Nudge me after a payment app",
                sub = "once per visit",
                first = true,
                onClick = { setSwitch(StateKeys.NUDGE_AFTER_PAYMENT, !nudgeOn) },
            ) {
                MoneySwitch(checked = nudgeOn, onCheckedChange = { setSwitch(StateKeys.NUDGE_AFTER_PAYMENT, it) })
            }
            SettingRow(
                title = "Ask at the end of the day",
                sub = "21:30, for money that came in",
                onClick = { setSwitch(StateKeys.NUDGE_END_OF_DAY, !endOfDayOn) },
            ) {
                MoneySwitch(checked = endOfDayOn, onCheckedChange = { setSwitch(StateKeys.NUDGE_END_OF_DAY, it) })
            }
            SettingRow(
                title = "Home screen shortcut",
                sub = "long-press the icon",
                onClick = { setShortcut(!shortcutOn) },
            ) {
                MoneySwitch(checked = shortcutOn, onCheckedChange = { setShortcut(it) })
            }
            SettingRow(title = "Usage access", sub = "the nudge needs it", onClick = onPermissions) {
                Text(
                    if (usageAllowed) "granted" else "not granted",
                    style = type.secondary,
                    color = if (usageAllowed) palette.good else palette.accentQuiet,
                )
            }
            SettingRow(
                title = "Automatic capture",
                sub = "receipts, SMS and screen reading",
                titleColor = palette.muted,
                onClick = onHelp,
            ) {
                Text("off", style = type.secondary, color = palette.label)
            }

            GroupHeading("Your money")
            SettingRow(
                title = "The plan",
                sub = if (monthlyPlan > 0) Money.format(monthlyPlan) + " a month" else "not set up yet",
                first = true,
                onClick = onPlan,
            ) { Chevron() }
            SettingRow(
                title = "Accounts",
                sub = if (accountCount == 0) "none yet" else countWord(accountCount),
                onClick = onAccounts,
            ) { Chevron() }
            SettingRow(title = "Trackers", onClick = onTrackers) { Chevron() }

            GroupHeading("Your data")
            SettingRow(
                title = "Back up to a file",
                sub = backupNote ?: if (backingUp) "backing up…" else backupAge(lastBackupAt),
                first = true,
                onClick = onBackup,
            ) {
                Text(
                    "Back up",
                    style = type.secondary,
                    color = palette.accent,
                    modifier = Modifier
                        .clickable { backUpNow() }
                        .padding(vertical = 6.dp, horizontal = 2.dp),
                )
            }
            SettingRow(
                title = "Restore from a file",
                sub = "replaces everything on this phone",
                onClick = onBackup,
            ) { Chevron() }
            SettingRow(
                title = "Start fresh",
                sub = "delete every account, payment, plan and tracker",
                titleColor = palette.owed,
                onClick = { confirmWipe = true },
            ) { Chevron() }

            GroupHeading("What leaves this phone")
            Row(
                Modifier.fillMaxWidth().gutter().padding(top = 13.dp, bottom = 4.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Tick(palette.good, Modifier.padding(top = 4.dp))
                Spacer(Modifier.width(9.dp))
                Text("Only your sign-in. Nothing else.", style = type.secondary, color = palette.muted)
            }

            GroupHeading("More")
            SettingRow(
                title = "Auto-categorize rules",
                sub = "payees that file themselves",
                first = true,
                onClick = onMerchantRules,
            ) { Chevron() }
            SettingRow(
                title = "How this works",
                sub = "the ways a payment gets in, and what is yours to do",
                onClick = onHelp,
            ) { Chevron() }

            Spacer(Modifier.height(40.dp))
        }
    }

    if (confirmWipe) {
        AlertDialog(
            onDismissRequest = { confirmWipe = false },
            title = { Text("Delete everything?") },
            text = {
                Text(
                    "Every account, payment, plan and tracker on this phone goes. It cannot be " +
                        "undone, and the app starts again at the first setup screen. If you want " +
                        "a copy, back up first.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmWipe = false
                    // The wipe clears the switch back to on, so put the shortcut back to match. It
                    // runs on the app's own scope: the wipe swaps this screen for setup, which
                    // would cancel a coroutine started here.
                    appContainer.scope.launch {
                        QuickAddShortcut.apply(context.applicationContext, true)
                        appContainer.backup.startFresh()
                    }
                }) { Text("Delete everything") }
            },
            dismissButton = {
                TextButton(onClick = { confirmWipe = false }) { Text("Keep it") }
            },
        )
    }
}

/** A group's caps heading, under a full-bleed rule. */
@Composable
private fun GroupHeading(text: String, top: Dp = 16.dp, rule: Boolean = true) {
    if (rule) {
        Spacer(Modifier.height(12.dp))
        Rule()
    }
    Caption(text, Modifier.gutter().padding(top = top, bottom = 4.dp))
}

/**
 * One setting: its name, a line under it, and what sits at the end (a switch, a status or a
 * chevron). Rows inside a group are divided by a faint rule; the first has none.
 */
@Composable
private fun SettingRow(
    title: String,
    sub: String? = null,
    first: Boolean = false,
    titleColor: Color? = null,
    onClick: (() -> Unit)? = null,
    trailing: @Composable () -> Unit = {},
) {
    val palette = LocalMoney.current
    val type = LocalMoneyType.current
    Column(Modifier.fillMaxWidth()) {
        if (!first) Rule(Modifier.gutter(), faint = true)
        Row(
            Modifier
                .fillMaxWidth()
                .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
                .gutter()
                .heightIn(min = MoneyDims.row)
                .padding(vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, style = type.row, color = titleColor ?: palette.ink)
                if (sub != null) {
                    Text(sub, style = type.footnote, color = palette.label)
                }
            }
            Spacer(Modifier.width(12.dp))
            trailing()
        }
    }
}

/** The small arrow at the end of a row that opens a screen. */
@Composable
private fun Chevron() {
    val color = LocalMoney.current.dim
    Canvas(Modifier.size(10.dp)) {
        val u = size.width / 10f
        val path = Path().apply {
            moveTo(3.5f * u, 1.5f * u)
            lineTo(7f * u, 5f * u)
            lineTo(3.5f * u, 8.5f * u)
        }
        drawPath(path, color, style = Stroke(width = 1.3f * u, cap = StrokeCap.Round))
    }
}

/** The green tick beside what leaves the phone. */
@Composable
private fun Tick(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier.size(12.dp)) {
        val u = size.width / 14f
        val stroke = 1.6f * u
        drawLine(color, Offset(2f * u, 7.5f * u), Offset(5.5f * u, 11f * u), stroke, StrokeCap.Round)
        drawLine(color, Offset(5.5f * u, 11f * u), Offset(12f * u, 3.5f * u), stroke, StrokeCap.Round)
    }
}

/** This month's whole plan: the daily budgets, the fun pot and the bills. */
private fun wholeMonthPlan(plan: PlanInput): Long {
    val month = MoneyClock.monthOf(MoneyClock.now())
    return PlanCalculator.report(
        month = month,
        throughDay = month.lengthOfMonth(),
        plan = plan,
        monthTransactions = emptyList(),
        funState = FunState(0, plan.funPerMonthMinor, plan.funPerMonthMinor, 0, plan.funPerMonthMinor),
    ).total.plan
}

/** When the last backup was written, in words. */
private fun backupAge(at: Long?): String {
    if (at == null) return "not backed up yet"
    val days = ChronoUnit.DAYS.between(MoneyClock.dateOf(at), MoneyClock.dateOf(MoneyClock.now()))
    return when {
        days <= 0L -> "today"
        days == 1L -> "yesterday"
        else -> countWord(days.toInt()) + " days ago"
    }
}

private val countWords = listOf(
    "none", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten",
)

/** Small counts read better as words: "five", not "5". */
private fun countWord(count: Int): String = countWords.getOrNull(count) ?: count.toString()

/** The first letter of the name given at setup, or a dot when there is none. */
private fun initialOf(name: String?): String =
    name?.trim()?.firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "·"
