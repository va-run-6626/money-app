package com.moneytracker.ui.summary

import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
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
import com.moneytracker.domain.Money
import com.moneytracker.domain.MonthInShort
import com.moneytracker.ui.common.container
import com.moneytracker.ui.common.factoryOf
import com.moneytracker.ui.common.label
import com.moneytracker.ui.design.Caption
import com.moneytracker.ui.design.LocalMoney
import com.moneytracker.ui.design.LocalMoneyType
import com.moneytracker.ui.design.MoneyDims
import com.moneytracker.ui.design.MoneyScreen
import com.moneytracker.ui.design.Rule
import com.moneytracker.ui.design.Track
import com.moneytracker.ui.design.gutter
import com.moneytracker.ui.trackers.BackBar
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import kotlin.math.abs

private val monthYear = DateTimeFormatter.ofPattern("MMMM yyyy")
private val monthName = DateTimeFormatter.ofPattern("MMMM")

/** The longest bar in the "every month" list. */
private val KEPT_BAR = 56.dp

/**
 * A month in short: what it cost against the plan, where most of it went, what moved to
 * savings and what was kept, then every month of the year by what it kept.
 */
@Composable
fun SummaryScreen(month: YearMonth, onBack: () -> Unit) {
    val appContainer = container()
    val viewModel: SummaryViewModel = viewModel(
        key = "summary-$month",
        factory = factoryOf { SummaryViewModel(appContainer, month) },
    )
    val state by viewModel.state.collectAsStateWithLifecycle()
    val palette = LocalMoney.current
    val type = LocalMoneyType.current
    val short = state.short
    val underWay = state.month == state.currentMonth

    MoneyScreen(washAtX = 0.2f) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            BackBar(back = "Month", title = "Summary", onBack = onBack)

            Text(
                state.month.atDay(1).format(monthYear),
                style = type.title,
                color = palette.ink,
                modifier = Modifier.gutter().padding(top = 26.dp),
            )
            Text(
                if (underWay) "so far, the month is not over" else "the whole month",
                style = type.footnote,
                color = palette.faint,
                modifier = Modifier.gutter().padding(top = 2.dp),
            )

            // against the plan
            Row(
                Modifier.fillMaxWidth().gutter().padding(top = 20.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                Column(Modifier.weight(1f)) {
                    Caption("Spent")
                    Spacer(Modifier.height(7.dp))
                    Text(Money.format(short?.spent ?: 0L), style = type.figure, color = palette.ink)
                }
                if (short != null) {
                    PlanLine(short)
                }
            }

            Spacer(Modifier.height(20.dp))
            Rule()

            // where most of it went
            Caption("Where most of it went", Modifier.gutter().padding(top = 18.dp, bottom = 6.dp))
            val biggest = short?.biggest.orEmpty()
            if (biggest.isEmpty()) {
                Text(
                    if (state.loaded) {
                        "Nothing was spent in ${state.month.atDay(1).format(monthName)}."
                    } else {
                        ""
                    },
                    style = type.secondary,
                    color = palette.dim,
                    modifier = Modifier.gutter().padding(top = 6.dp, bottom = 12.dp),
                )
            } else {
                val spent = short?.spent?.takeIf { it > 0 } ?: 1L
                biggest.forEachIndexed { index, (group, figures) ->
                    Column(Modifier.fillMaxWidth().gutter().padding(top = 10.dp, bottom = 8.dp)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                            Text(group.label(), style = type.row, color = palette.ink)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                "${figures.actual * 100 / spent}% of the month",
                                style = type.footnote,
                                color = palette.faint,
                            )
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
                            fraction = figures.actual.toFloat() / spent,
                            color = if (index == 0) palette.accent else palette.inkSoft,
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
            }

            Rule()

            // saved and kept
            Row(Modifier.fillMaxWidth().gutter().padding(top = 18.dp, bottom = 20.dp)) {
                Column(Modifier.weight(1f)) {
                    Caption("Moved to savings")
                    Spacer(Modifier.height(8.dp))
                    Text(
                        Money.format(short?.movedToSavings ?: 0L),
                        style = type.amount,
                        color = palette.ink,
                    )
                }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                    Caption("Kept")
                    Spacer(Modifier.height(8.dp))
                    val kept = short?.kept ?: 0L
                    Text(
                        signed(kept),
                        style = type.amount,
                        color = if (kept < 0) palette.owed else palette.ink,
                    )
                }
            }
            Text(
                "Kept is the money that came in, less what was spent. Moves between your own " +
                    "accounts are neither.",
                style = type.footnote,
                color = palette.faint,
                modifier = Modifier.gutter().padding(bottom = 20.dp),
            )

            Rule()

            // every month of the year, by what it kept
            Row(
                Modifier.fillMaxWidth().gutter().padding(top = 18.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Caption("Every month", Modifier.weight(1f))
                Caption("Kept")
            }
            val widest = state.everyMonth.maxOfOrNull { abs(it.second) }?.takeIf { it > 0 } ?: 1L
            state.everyMonth.forEachIndexed { index, (each, kept) ->
                if (index > 0) Rule(Modifier.gutter(), faint = true)
                Row(
                    Modifier.fillMaxWidth().gutter().heightIn(min = MoneyDims.fieldRow),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        each.atDay(1).format(monthName),
                        style = type.row,
                        color = if (each == state.month) palette.ink else palette.muted,
                    )
                    if (each == state.currentMonth) {
                        Text("  so far", style = type.footnote, color = palette.faint)
                    }
                    Spacer(Modifier.weight(1f))
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            signed(kept),
                            style = type.rowAmount,
                            color = if (kept < 0) palette.owed else palette.ink,
                            textAlign = TextAlign.End,
                        )
                        Spacer(Modifier.height(5.dp))
                        Box(
                            Modifier
                                .width(KEPT_BAR * (abs(kept).toFloat() / widest).coerceIn(0.05f, 1f))
                                .height(MoneyDims.track)
                                .background(
                                    when {
                                        kept < 0 -> palette.owed
                                        each == state.month -> palette.accent
                                        else -> palette.inkSoft
                                    },
                                    RoundedCornerShape(1.dp),
                                ),
                        )
                    }
                }
            }

            Spacer(Modifier.height(48.dp))
        }
    }
}

/** Under or over the plan, with the plan beside it; or plainly, that there was no plan. */
@Composable
private fun PlanLine(short: MonthInShort) {
    val palette = LocalMoney.current
    val type = LocalMoneyType.current
    Column(horizontalAlignment = Alignment.End, modifier = Modifier.padding(bottom = 5.dp)) {
        val drift = short.drift
        if (short.plan <= 0) {
            Text("no plan to measure against", style = type.footnote, color = palette.faint)
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(5.dp)
                        .background(if (drift > 0) palette.owed else palette.good, CircleShape),
                )
                Spacer(Modifier.width(7.dp))
                Text(
                    when {
                        drift > 0 -> Money.format(drift) + " over plan"
                        drift < 0 -> Money.format(-drift) + " under plan"
                        else -> "on plan"
                    },
                    style = type.secondary,
                    color = if (drift > 0) palette.owed else palette.good,
                )
            }
            Spacer(Modifier.height(5.dp))
            Text("of " + Money.format(short.plan) + " planned", style = type.footnote, color = palette.faint)
        }
    }
}

/** A kept figure: a minus sign when the month cost more than came in. */
private fun signed(minor: Long): String =
    if (minor < 0) "−" + Money.format(-minor) else Money.format(minor)
