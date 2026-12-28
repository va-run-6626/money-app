package com.moneytracker.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.sp
import com.moneytracker.data.repo.StateKeys
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.moneytracker.domain.GroupFigures
import com.moneytracker.domain.Money
import com.moneytracker.domain.MoneyClock
import com.moneytracker.domain.MonthReport
import com.moneytracker.ui.common.container
import com.moneytracker.ui.common.factoryOf
import com.moneytracker.ui.common.txAmount
import com.moneytracker.ui.common.txAmountColor
import com.moneytracker.ui.common.txSub
import com.moneytracker.ui.common.txTitle
import com.moneytracker.ui.common.txTitleColor
import com.moneytracker.ui.design.Caption
import com.moneytracker.ui.design.LedgerRow
import com.moneytracker.ui.design.LocalMoney
import com.moneytracker.ui.design.LocalMoneyType
import com.moneytracker.ui.design.MoneyScreen
import com.moneytracker.ui.design.PlanCurve
import com.moneytracker.ui.design.Rule
import com.moneytracker.ui.design.TextTabs
import com.moneytracker.ui.design.Track
import com.moneytracker.ui.design.gutter
import java.time.format.DateTimeFormatter

private val dayFormat = DateTimeFormatter.ofPattern("EEEE, d MMMM")

/**
 * The pulse: one number, your line against the plan, where it went, and what happened today.
 * Everything else on this screen is a way of getting somewhere else.
 */
@Composable
fun HomeScreen(
    onUncategorised: () -> Unit,
    onPlan: () -> Unit,
    onSettings: () -> Unit,
    onMonth: () -> Unit,
    onReminders: () -> Unit,
    onAllActivity: () -> Unit,
    onOpenTransaction: (Long) -> Unit,
) {
    val container = container()
    val viewModel: HomeViewModel = viewModel(factory = factoryOf { HomeViewModel(container) })
    val state by viewModel.state.collectAsStateWithLifecycle()
    val palette = LocalMoney.current
    val type = LocalMoneyType.current
    val name by remember(container) { container.state.observe(StateKeys.PROFILE_NAME) }
        .collectAsStateWithLifecycle(initialValue = null)

    var tab by rememberSaveable { mutableIntStateOf(0) }
    val report: MonthReport? = if (tab == 0) state.report else state.wholeMonth
    val hasPlan = (state.wholeMonth?.total?.plan ?: 0L) > 0L

    MoneyScreen(washAtX = 0.12f) {
        Column(Modifier.verticalScroll(rememberScrollState())) {

            // who and when
            Row(
                Modifier.fillMaxWidth().gutter().padding(top = 15.dp, bottom = 19.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    MoneyClock.dateOf(MoneyClock.now()).format(dayFormat),
                    style = type.secondary,
                    color = palette.muted,
                    modifier = Modifier.weight(1f),
                )
                // The bell opens reminders; your initial opens Settings.
                // Each draws at 26dp inside a 40dp touch area. The 7dp each side
                // makes the 14dp gap between them, the trimmed row padding keeps
                // the header height, and the offset keeps the avatar on the gutter.
                Box(
                    Modifier
                        .offset(x = 7.dp)
                        .size(40.dp)
                        .clickable(onClick = onReminders)
                        .semantics { contentDescription = "Reminders" },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(Modifier.size(26.dp), contentAlignment = Alignment.Center) {
                        Bell(palette.muted)
                    }
                }
                Box(
                    Modifier
                        .offset(x = 7.dp)
                        .size(40.dp)
                        .clickable(onClick = onSettings)
                        .semantics { contentDescription = "Settings" },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        Modifier
                            .size(26.dp)
                            .background(palette.raised, CircleShape)
                            .border(1.dp, palette.ink.copy(alpha = 0.1f), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            initialOf(name),
                            style = type.footnote.copy(fontSize = 12.sp),
                            color = palette.muted,
                        )
                    }
                }
            }

            // The number is what is still safe to spend, not what has gone. "Spent" is a fact
            // about the past and asks you to do the subtraction yourself; the question anyone
            // opens this app with is whether there is room for the next payment.
            //
            // Three states, because one number cannot be honest about all of them: with no plan
            // there is nothing to subtract from, and past the plan the figure has to change its
            // name rather than go quietly negative.
            val spent = report?.total?.actual ?: 0L
            val planned = report?.total?.plan ?: 0L
            // What is left is the whole month's plan less what has gone so far. On the first tab
            // `report` runs only to today, so its plan is the plan to date, and subtracting from
            // that gives how far under the line you are, which the drift line already says.
            val monthPlan = state.wholeMonth?.total?.plan ?: planned
            val left = monthPlan - spent
            val headline = when {
                tab != 0 -> "Planned for this month"
                !hasPlan -> "Spent this month"
                left < 0 -> "Over plan this month"
                else -> "Left to spend this month"
            }
            val figure = when {
                tab != 0 -> planned
                !hasPlan -> spent
                left < 0 -> -left
                else -> left
            }
            // The number is the way into the month: the month is where it is explained.
            Column(Modifier.fillMaxWidth().clickable(onClick = onMonth)) {
                Caption(headline, Modifier.gutter())
                Spacer(Modifier.height(9.dp))
                Text(
                    Money.format(figure),
                    style = type.hero,
                    color = if (tab == 0 && hasPlan && left < 0) palette.owed else palette.ink,
                    modifier = Modifier.gutter(),
                )
            }
            // The drift line carries its own 14dp above and below, so the tap target is a full
            // row tall (the board does the same: 14px padding on its "days left" link).
            DriftLine(report, hasPlan, state.daysInMonth - state.throughDay, tab, onPlan, onMonth)

            // you against the plan
            if (state.curve.isNotEmpty()) {
                Spacer(Modifier.height(2.dp))
                PlanCurve(spent = state.curve, daysInMonth = state.daysInMonth, planFromDay = state.planFromDay)
                Row(
                    Modifier.fillMaxWidth().gutter().padding(top = 7.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("1", style = type.secondary, color = palette.muted)
                    Text("dashed — your plan", style = type.secondary, color = palette.muted)
                    Text("${state.daysInMonth}", style = type.secondary, color = palette.muted)
                }
                Spacer(Modifier.height(14.dp))
            } else {
                Spacer(Modifier.height(24.dp))
            }

            Rule()

            if (hasPlan) {
                Row(Modifier.gutter().padding(top = 16.dp, bottom = 14.dp)) {
                    TextTabs(
                        labels = listOf("To date", "Whole month"),
                        selected = tab,
                        onSelect = { tab = it },
                    )
                }
                report?.let { GroupMeters(it) }
                Spacer(Modifier.height(22.dp))
                Rule()
            }

            state.alerts.forEach { alert ->
                Spacer(Modifier.height(4.dp))
                LedgerRow(
                    name = alert.accountName + if (alert.whenAbove) " is past your line" else " is below your line",
                    sub = Money.format(alert.balanceMinor) +
                        (if (alert.whenAbove) " owed, against the " else ", against the ") +
                        Money.format(alert.alertAtMinor) + " you set",
                    nameColor = palette.ink,
                    subColor = palette.accentQuiet,
                    flagged = true,
                    onClick = onAllActivity,
                )
                Rule(faint = true)
            }

            if (state.uncategorised > 0) {
                Spacer(Modifier.height(4.dp))
                LedgerRow(
                    name = "${state.uncategorised} payment${if (state.uncategorised == 1) "" else "s"} need a category",
                    sub = (report?.uncategorisedMinor ?: 0L).let { minor ->
                        if (minor > 0) {
                            Money.format(minor) + " counted, but not yet attributed"
                        } else {
                            "the app guessed the amount, not what it was for"
                        }
                    },
                    nameColor = palette.ink,
                    subColor = palette.accentQuiet,
                    flagged = true,
                    onClick = onUncategorised,
                )
                Rule(faint = true)
            }

            // today
            Row(
                Modifier.fillMaxWidth().gutter().padding(top = 16.dp, bottom = 2.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                Caption("Today", Modifier.weight(1f))
                Text(
                    "All activity",
                    style = type.footnote,
                    color = palette.accent,
                    modifier = Modifier.clickable(onClick = onAllActivity),
                )
            }

            if (state.today.isEmpty()) {
                Text(
                    "Nothing logged yet today.",
                    style = type.secondary,
                    color = palette.faint,
                    modifier = Modifier.gutter().padding(top = 14.dp),
                )
            } else {
                state.today.take(4).forEach { tx ->
                    LedgerRow(
                        name = txTitle(tx),
                        sub = txSub(tx, state.accountNames),
                        amount = txAmount(tx),
                        nameColor = txTitleColor(tx),
                        subColor = if (tx.needsCategory) palette.accentQuiet else palette.dim,
                        amountColor = txAmountColor(tx),
                        flagged = tx.needsCategory,
                        onClick = { onOpenTransaction(tx.id) },
                    )
                }
            }

            // clear of the tab bar
            Spacer(Modifier.height(104.dp))
        }
    }
}

/** Under plan, over it, or no plan at all — stated in one line, never as a gauge. */
@Composable
private fun DriftLine(
    report: MonthReport?,
    hasPlan: Boolean,
    daysLeft: Int,
    tab: Int,
    onPlan: () -> Unit,
    onMonth: () -> Unit,
) {
    val palette = LocalMoney.current
    val type = LocalMoneyType.current
    if (!hasPlan) {
        Text(
            "No plan yet — set what a day costs and this gets a line to beat",
            style = type.secondary,
            color = palette.accentQuiet,
            modifier = Modifier.fillMaxWidth().clickable(onClick = onPlan).gutter().padding(vertical = 14.dp),
        )
        return
    }
    val drift = report?.total?.drift ?: 0L
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onMonth).gutter().padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(5.dp)
                .background(if (drift > 0) palette.owed else palette.good, CircleShape),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            when {
                drift > 0 -> "${Money.format(drift)} over plan"
                drift < 0 -> "${Money.format(-drift)} under plan"
                else -> "exactly on plan"
            },
            style = type.secondary,
            color = palette.muted,
        )
        if (tab == 0 && daysLeft > 0) {
            Spacer(Modifier.width(10.dp))
            Box(Modifier.width(1.dp).height(11.dp).background(palette.ink.copy(alpha = 0.12f)))
            Spacer(Modifier.width(10.dp))
            Text(
                "$daysLeft day${if (daysLeft == 1) "" else "s"} left",
                style = type.secondary,
                color = palette.dim,
            )
        }
    }
}

/**
 * Where it went. Gold marks the group closest to its own edge — the one worth looking at —
 * and every other group is ink, so a screen never has two things shouting.
 */
@Composable
private fun GroupMeters(report: MonthReport) {
    val palette = LocalMoney.current
    val type = LocalMoneyType.current
    val groups = listOf(
        "Daily" to report.daily,
        "Fun" to report.fun_,
        "Bills" to report.bills,
        "One-off" to report.oneOff,
    )
    fun fraction(figures: GroupFigures) =
        if (figures.plan > 0) figures.actual.toFloat() / figures.plan.toFloat() else 0f

    val tightest = groups.maxByOrNull { fraction(it.second) }?.first

    Column(Modifier.gutter(), verticalArrangement = Arrangement.spacedBy(15.dp)) {
        groups.forEach { (name, figures) ->
            Column {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                    Text(name, style = type.row, color = palette.ink, modifier = Modifier.weight(1f))
                    Text(Money.format(figures.actual), style = type.secondary, color = palette.muted)
                    if (figures.plan > 0) {
                        Text(
                            " of " + Money.format(figures.plan, withSymbol = false),
                            style = type.secondary,
                            color = palette.faint,
                        )
                    }
                }
                Spacer(Modifier.height(7.dp))
                Track(
                    fraction = fraction(figures),
                    color = if (name == tightest) palette.accent else palette.inkSoft,
                )
            }
        }
    }
}

/** The first letter of the name you gave at setup, or a dot when there is none. */
private fun initialOf(name: String?): String =
    name?.trim()?.firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "·"

/** The bell from the design, drawn rather than shipped as an icon font. */
@Composable
private fun Bell(color: Color) {
    Canvas(Modifier.size(16.dp)) {
        val u = size.width / 18f
        val stroke = Stroke(width = 1.2f * u, join = StrokeJoin.Round)
        val body = Path().apply {
            moveTo(4.5f * u, 7.2f * u)
            cubicTo(4.5f * u, 4.7f * u, 6.5f * u, 2.7f * u, 9f * u, 2.7f * u)
            cubicTo(11.5f * u, 2.7f * u, 13.5f * u, 4.7f * u, 13.5f * u, 7.2f * u)
            cubicTo(13.5f * u, 10.6f * u, 14.7f * u, 11.5f * u, 14.7f * u, 11.5f * u)
            lineTo(3.3f * u, 11.5f * u)
            cubicTo(3.3f * u, 11.5f * u, 4.5f * u, 10.6f * u, 4.5f * u, 7.2f * u)
            close()
        }
        drawPath(body, color, style = stroke)
        val clapper = Path().apply {
            moveTo(7.4f * u, 14f * u)
            cubicTo(7.6f * u, 14.7f * u, 8.3f * u, 15.2f * u, 9f * u, 15.2f * u)
            cubicTo(9.7f * u, 15.2f * u, 10.4f * u, 14.7f * u, 10.6f * u, 14f * u)
        }
        drawPath(clapper, color, style = Stroke(width = 1.2f * u))
    }
}
