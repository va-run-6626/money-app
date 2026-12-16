package com.moneytracker.ui.month

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.moneytracker.domain.GroupFigures
import com.moneytracker.domain.Money
import com.moneytracker.domain.MoneyClock
import com.moneytracker.domain.MonthReport
import com.moneytracker.ui.common.container
import com.moneytracker.ui.common.factoryOf
import com.moneytracker.ui.design.Caption
import com.moneytracker.ui.design.DayBars
import com.moneytracker.ui.design.LocalMoney
import com.moneytracker.ui.design.LocalMoneyType
import com.moneytracker.ui.design.MoneyScreen
import com.moneytracker.ui.design.Rule
import com.moneytracker.ui.design.TextTabs
import com.moneytracker.ui.design.Track
import com.moneytracker.ui.design.gutter
import java.time.format.DateTimeFormatter

private val monthFormat = DateTimeFormatter.ofPattern("MMMM yyyy")

/** The month: what it cost, which days caused it, and where it went. */
@Composable
fun MonthScreen() {
    val container = container()
    val viewModel: MonthViewModel = viewModel(factory = factoryOf { MonthViewModel(container) })
    val state by viewModel.state.collectAsStateWithLifecycle()
    val palette = LocalMoney.current
    val type = LocalMoneyType.current
    val report = state.report

    MoneyScreen(washAtX = 0.5f) {
        Column(Modifier.verticalScroll(rememberScrollState())) {

            // the month, as text
            Row(
                Modifier.fillMaxWidth().gutter().padding(top = 22.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Chevron(back = true, onClick = viewModel::previousMonth)
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        state.month.atDay(1).format(monthFormat),
                        style = type.title.copy(fontSize = type.row.fontSize * 1.26f),
                        color = palette.ink,
                    )
                    Text(
                        if (state.isCurrentMonth) {
                            "day ${state.elapsed} of ${state.month.lengthOfMonth()}"
                        } else {
                            "${state.month.lengthOfMonth()} days, all of them"
                        },
                        style = type.footnote,
                        color = palette.faint,
                    )
                }
                Chevron(back = false, onClick = viewModel::nextMonth)
            }

            if (state.isCurrentMonth) {
                Row(Modifier.gutter().padding(top = 22.dp)) {
                    TextTabs(
                        labels = listOf("To date", "Whole month"),
                        selected = if (state.toDate) 0 else 1,
                        onSelect = { viewModel.setToDate(it == 0) },
                    )
                }
            } else {
                Spacer(Modifier.height(22.dp))
            }

            Rule()

            // the headline
            Row(
                Modifier.fillMaxWidth().gutter().padding(top = 20.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                Column(Modifier.weight(1f)) {
                    Caption(if (state.isCurrentMonth && state.toDate) "Spent so far" else "Spent")
                    Spacer(Modifier.height(7.dp))
                    Text(
                        Money.format(report?.total?.actual ?: 0L),
                        style = type.figure,
                        color = palette.ink,
                    )
                }
                if (state.hasPlan && report != null) {
                    Column(horizontalAlignment = Alignment.End, modifier = Modifier.padding(bottom = 5.dp)) {
                        Drift(report.total.drift)
                        Spacer(Modifier.height(5.dp))
                        Text(
                            perDayLeft(state),
                            style = type.footnote,
                            color = palette.faint,
                            textAlign = TextAlign.End,
                        )
                    }
                }
            }

            // every day of the month
            if (state.dailySpend.any { it > 0 }) {
                val peak = state.dailySpend.max().toFloat()
                val average = if (state.hasPlan) {
                    state.wholeMonthPlanMinor.toFloat() / state.month.lengthOfMonth()
                } else {
                    0f
                }
                Spacer(Modifier.height(20.dp))
                DayBars(
                    spent = state.dailySpend.map { it.toFloat() / peak },
                    elapsed = state.elapsed,
                    planFraction = if (peak > 0) (average / peak).coerceIn(0f, 1f) else 0f,
                    modifier = Modifier.gutter(),
                )
                Row(
                    Modifier.fillMaxWidth().gutter().padding(top = 9.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("1", style = type.secondary, color = palette.muted)
                    if (state.hasPlan) {
                        Text("dashed — your average day", style = type.secondary, color = palette.muted)
                    }
                    Text("${state.month.lengthOfMonth()}", style = type.secondary, color = palette.muted)
                }
                Spacer(Modifier.height(18.dp))
            } else {
                Spacer(Modifier.height(24.dp))
            }

            Rule()

            // where it went
            if (report != null) {
                Column(
                    Modifier.gutter().padding(top = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(15.dp),
                ) {
                    // Only a finished month can be compared with the one before it. The current
                    // month has only partly happened whichever tab is showing, and ten days of
                    // December against the whole of November made every group look like a
                    // dramatic improvement.
                    val before = state.previous.takeIf { !state.isCurrentMonth }
                    GroupLine("Daily", report.daily, before?.daily, true)
                    GroupLine("Fun", report.fun_, before?.fun_, false)
                    GroupLine("Bills", report.bills, before?.bills, false)
                    GroupLine("One-off", report.oneOff, before?.oneOff, false)
                    if (report.uncategorisedMinor > 0) {
                        GroupLine("Not yet attributed", GroupFigures(0, report.uncategorisedMinor), null, false)
                    }
                }
                Spacer(Modifier.height(20.dp))
                Rule()

                // the fun pot
                Row(
                    Modifier.fillMaxWidth().gutter().padding(top = 18.dp),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    Column(Modifier.weight(1f)) {
                        Caption("Fun pot left")
                        Spacer(Modifier.height(6.dp))
                        Text(
                            Money.format(report.funState.left),
                            style = type.amount.copy(fontSize = type.figure.fontSize * 0.68f),
                            color = palette.ink,
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            Money.format(report.funState.carryIn) + " carried in",
                            style = type.footnote,
                            color = palette.faint,
                        )
                        Text(
                            "+ " + Money.format(report.funState.perMonth) + " added",
                            style = type.footnote,
                            color = palette.faint,
                        )
                        Text(
                            "− " + Money.format(report.funState.actual) + " spent",
                            style = type.footnote,
                            color = palette.faint,
                        )
                    }
                }

                if (report.passThroughOut > 0 || report.passThroughIn > 0) {
                    Spacer(Modifier.height(18.dp))
                    Rule()
                    Row(
                        Modifier.fillMaxWidth().gutter().padding(top = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("Paid for other people", style = type.row, color = palette.ink)
                            Text(
                                Money.format(report.passThroughOut) + " out · " +
                                    Money.format(report.passThroughIn) + " back",
                                style = type.footnote,
                                color = palette.faint,
                            )
                        }
                        val net = report.passThroughOut - report.passThroughIn
                        Text(
                            if (net == 0L) "settled" else Money.format(net) + " out there",
                            style = type.rowAmount,
                            color = if (net == 0L) palette.good else palette.muted,
                        )
                    }
                }
            }

            Spacer(Modifier.height(104.dp))
        }
    }
}

@Composable
private fun Chevron(back: Boolean, onClick: () -> Unit) {
    val palette = LocalMoney.current
    Box(
        Modifier.size(34.dp).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            if (back) "‹" else "›",
            style = LocalMoneyType.current.title,
            color = palette.dim,
        )
    }
}

/** Under or over, in one phrase and one colour. */
@Composable
private fun Drift(drift: Long) {
    val palette = LocalMoney.current
    val type = LocalMoneyType.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .size(5.dp)
                .background(if (drift > 0) palette.owed else palette.good, CircleShape),
        )
        Spacer(Modifier.width(7.dp))
        Text(
            when {
                drift > 0 -> Money.format(drift) + " over"
                drift < 0 -> Money.format(-drift) + " under"
                else -> "on plan"
            },
            style = type.secondary,
            color = if (drift > 0) palette.owed else palette.good,
        )
    }
}

/**
 * One group, what it spent against its plan, and which way it moved since last month. The
 * movement is only shown when last month actually had something to compare with.
 */
@Composable
private fun GroupLine(
    name: String,
    figures: GroupFigures,
    previous: GroupFigures?,
    accent: Boolean,
) {
    val palette = LocalMoney.current
    val type = LocalMoneyType.current
    val change = previous?.takeIf { it.actual > 0 }?.let { before ->
        ((figures.actual - before.actual) * 100.0 / before.actual).toInt()
    }
    Column {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
            Text(name, style = type.row, color = palette.ink)
            if (change != null) {
                Spacer(Modifier.width(8.dp))
                Text(
                    (if (change > 0) "+$change" else "$change") + "% vs last month",
                    style = type.footnote,
                    color = if (change > 0) palette.faint else palette.good,
                )
            }
            Spacer(Modifier.weight(1f))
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
            fraction = if (figures.plan > 0) figures.actual.toFloat() / figures.plan else 0f,
            color = if (accent) palette.accent else palette.inkSoft,
        )
    }
}

/** What is left per remaining day — the figure that actually changes behaviour. */
private fun perDayLeft(state: MonthState): String {
    val spent = state.report?.total?.actual ?: 0L
    val left = state.wholeMonthPlanMinor - spent
    if (!state.isCurrentMonth) return ""
    val daysLeft = state.month.lengthOfMonth() - state.elapsed + 1
    if (daysLeft <= 0 || left <= 0) return "nothing left in the plan"
    // Whole rupees: nobody paces a month to the paisa, and "₹196.77 a day" reads as precision
    // the figure does not have.
    val perDay = (left / daysLeft) / 100 * 100
    return Money.format(perDay) + " a day left"
}
