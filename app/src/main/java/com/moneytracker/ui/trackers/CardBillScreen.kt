package com.moneytracker.ui.trackers

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.moneytracker.domain.Money
import com.moneytracker.ui.common.container
import com.moneytracker.ui.common.factoryOf
import com.moneytracker.ui.design.Caption
import com.moneytracker.ui.design.LocalMoney
import com.moneytracker.ui.design.LocalMoneyType
import com.moneytracker.ui.design.MoneyScreen
import com.moneytracker.ui.design.Rule
import com.moneytracker.ui.design.Track
import com.moneytracker.ui.design.gutter
import java.time.format.DateTimeFormatter

private val dayMonth = DateTimeFormatter.ofPattern("d MMM")

/**
 * What the next card bill will be, and whether the money for it is there — asked before the
 * bill arrives rather than after, which is the only time the answer is any use.
 */
@Composable
fun CardBillScreen(onBack: () -> Unit) {
    val appContainer = container()
    val viewModel: CardBillViewModel = viewModel(factory = factoryOf { CardBillViewModel(appContainer) })
    val state by viewModel.state.collectAsStateWithLifecycle()
    val palette = LocalMoney.current
    val type = LocalMoneyType.current

    MoneyScreen(washAtX = 0.2f) {
        Column(Modifier.verticalScroll(rememberScrollState())) {

            Row(
                Modifier.fillMaxWidth().gutter().padding(top = 22.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "Back",
                    style = type.secondary,
                    color = palette.dim,
                    modifier = Modifier.weight(1f).clickable(onClick = onBack),
                )
                Caption("Card bill")
                Spacer(Modifier.weight(1f))
            }

            val card = state.card
            val cycle = state.cycle
            if (card == null || cycle == null) {
                Text(
                    if (state.loaded) "No credit card yet." else "",
                    style = type.question,
                    color = palette.ink,
                    modifier = Modifier.gutter().padding(top = 40.dp),
                )
                if (state.loaded) {
                    Text(
                        "Add one on the Accounts screen and this becomes the screen that tells " +
                            "you what the bill will be before it lands.",
                        style = type.secondary,
                        color = palette.dim,
                        modifier = Modifier.gutter().padding(top = 12.dp, end = 24.dp),
                    )
                }
                return@Column
            }

            Spacer(Modifier.height(22.dp))
            Caption("Building towards the ${cycle.due.format(dayMonth)} bill", Modifier.gutter())
            Spacer(Modifier.height(8.dp))
            Text(
                Money.format(state.spentThisCycleMinor),
                style = type.figure,
                color = palette.ink,
                modifier = Modifier.gutter(),
            )
            Spacer(Modifier.height(11.dp))
            Row(Modifier.gutter(), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(5.dp).background(
                        if (state.coveredByCash) palette.good else palette.owed,
                        CircleShape,
                    ),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    if (state.coveredByCash) {
                        "the money for it is there"
                    } else {
                        "you are " + Money.format(state.owedNowMinor - state.spendableMinor) +
                            " short of covering it"
                    },
                    style = type.secondary,
                    color = if (state.coveredByCash) palette.good else palette.owed,
                )
            }

            // the cycle, as one line
            Spacer(Modifier.height(26.dp))
            CycleLine(state)

            Spacer(Modifier.height(16.dp))
            Rule()

            Caption("This cycle", Modifier.gutter().padding(top = 16.dp))
            Fact("Spent on the card", Money.format(state.spentThisCycleMinor))
            Fact("Owed right now", Money.format(state.owedNowMinor), palette.owed)
            state.limitMinor?.takeIf { it > 0 }?.let { limit ->
                Fact("Of a limit of", Money.format(limit))
                Spacer(Modifier.height(4.dp))
                Track(
                    fraction = state.owedNowMinor.toFloat() / limit,
                    color = palette.owed,
                    modifier = Modifier.gutter(),
                )
                Row(Modifier.fillMaxWidth().gutter().padding(top = 7.dp)) {
                    Text(
                        percentUsed(state.owedNowMinor, limit),
                        style = type.footnote,
                        color = palette.faint,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        Money.format((limit - state.owedNowMinor).coerceAtLeast(0)) + " free",
                        style = type.footnote,
                        color = palette.dim,
                    )
                }
                Spacer(Modifier.height(8.dp))
            }

            Rule()
            Caption("When it happens", Modifier.gutter().padding(top = 16.dp))
            DayStepper(
                label = "Statement is cut on",
                day = state.statementDay,
                onChange = viewModel::setStatementDay,
            )
            DayStepper(
                label = "Bill is due on",
                day = state.dueDay,
                onChange = viewModel::setDueDay,
            )

            if (state.history.any { it.amountMinor > 0 }) {
                Rule()
                Row(
                    Modifier.fillMaxWidth().gutter().padding(top = 16.dp),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    Caption("The last six bills", Modifier.weight(1f))
                    Text(
                        "average " + Money.format(state.averageBillMinor),
                        style = type.footnote,
                        color = palette.faint,
                    )
                }
                Spacer(Modifier.height(16.dp))
                HistoryBars(state)
            }

            Spacer(Modifier.height(40.dp))
        }
    }
}

/** The statement period drawn as one line: where you are on it, and what is still to come. */
@Composable
private fun CycleLine(state: CardBillState) {
    val palette = LocalMoney.current
    val type = LocalMoneyType.current
    val cycle = state.cycle ?: return
    val total = java.time.temporal.ChronoUnit.DAYS.between(cycle.start, cycle.due).toFloat()
    val elapsed = java.time.temporal.ChronoUnit.DAYS.between(cycle.start, state.today).toFloat()
    val toStatement = java.time.temporal.ChronoUnit.DAYS.between(cycle.start, cycle.statementOn).toFloat()

    Column(Modifier.gutter()) {
        Canvas(Modifier.fillMaxWidth().height(14.dp)) {
            val y = size.height / 2
            drawLine(
                color = palette.trackBase,
                start = Offset(0f, y),
                end = Offset(size.width, y),
                strokeWidth = 2.dp.toPx(),
            )
            if (total > 0f) {
                drawLine(
                    color = palette.accent,
                    start = Offset(0f, y),
                    end = Offset(size.width * (elapsed / total).coerceIn(0f, 1f), y),
                    strokeWidth = 2.dp.toPx(),
                )
                // where the bill is cut
                val cut = size.width * (toStatement / total).coerceIn(0f, 1f)
                drawRect(
                    color = palette.ink.copy(alpha = 0.3f),
                    topLeft = Offset(cut - 1.dp.toPx(), y - 5.dp.toPx()),
                    size = Size(2.dp.toPx(), 10.dp.toPx()),
                )
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp)) {
            Text(
                cycle.start.format(dayMonth),
                style = type.caption,
                color = palette.faint,
                modifier = Modifier.weight(1f),
            )
            Text(
                "cut " + cycle.statementOn.format(dayMonth),
                style = type.caption,
                color = palette.faint,
                modifier = Modifier.weight(1f),
                textAlign = TextAlign.Center,
            )
            Text(
                "due " + cycle.due.format(dayMonth),
                style = type.caption,
                color = palette.accentQuiet,
                modifier = Modifier.weight(1f),
                textAlign = TextAlign.End,
            )
        }
        Text(
            when {
                cycle.daysUntilStatement(state.today) > 0 ->
                    "${cycle.daysUntilStatement(state.today)} days of spending still land on this bill"
                else -> "the bill is cut — ${cycle.daysUntilDue(state.today)} days to pay it"
            },
            style = type.footnote,
            color = palette.faint,
            modifier = Modifier.padding(top = 10.dp),
        )
    }
}

@Composable
private fun HistoryBars(state: CardBillState) {
    val palette = LocalMoney.current
    val type = LocalMoneyType.current
    val peak = state.history.maxOf { it.amountMinor }.coerceAtLeast(1)
    Column(Modifier.gutter()) {
        Row(
            Modifier.fillMaxWidth().height(64.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom,
        ) {
            state.history.forEach { bill ->
                Box(
                    Modifier
                        .width(7.dp)
                        .height((64f * bill.amountMinor / peak).dp.coerceAtLeast(2.dp))
                        .background(palette.accent.copy(alpha = 0.55f)),
                )
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 9.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            state.history.forEach { bill ->
                Text(
                    Money.format(bill.amountMinor, withSymbol = false),
                    style = type.caption,
                    color = palette.faint,
                )
            }
        }
    }
}

@Composable
private fun Fact(label: String, value: String, valueColor: androidx.compose.ui.graphics.Color? = null) {
    val palette = LocalMoney.current
    val type = LocalMoneyType.current
    Column {
        Rule(faint = true)
        Row(
            Modifier.fillMaxWidth().gutter().padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, style = type.secondary, color = palette.dim, modifier = Modifier.weight(1f))
            Text(value, style = type.row, color = valueColor ?: palette.ink)
        }
    }
}

@Composable
private fun DayStepper(label: String, day: Int, onChange: (Int) -> Unit) {
    val palette = LocalMoney.current
    val type = LocalMoneyType.current
    Column {
        Rule(faint = true)
        Row(
            Modifier.fillMaxWidth().gutter().padding(vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, style = type.secondary, color = palette.dim, modifier = Modifier.weight(1f))
            Step("−") { onChange(day - 1) }
            Text(
                ordinal(day),
                style = type.row,
                color = palette.ink,
                textAlign = TextAlign.Center,
                modifier = Modifier.width(66.dp),
            )
            Step("+") { onChange(day + 1) }
        }
    }
}

@Composable
private fun Step(glyph: String, onClick: () -> Unit) {
    val palette = LocalMoney.current
    Box(
        Modifier.size(30.dp).border(1.dp, palette.outline, CircleShape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(glyph, style = LocalMoneyType.current.row, color = palette.muted)
    }
}

private fun ordinal(day: Int): String {
    val suffix = when {
        day % 100 in 11..13 -> "th"
        day % 10 == 1 -> "st"
        day % 10 == 2 -> "nd"
        day % 10 == 3 -> "rd"
        else -> "th"
    }
    return "the $day$suffix"
}

/**
 * Integer division reported a card with money on it as "0% used": ₹2,000 against a ₹2,50,000
 * limit is 0.8%, and the floor of that is nothing at all. A balance that exists should never
 * read as untouched, so anything above zero and below one per cent says so.
 */
internal fun percentUsed(owedMinor: Long, limitMinor: Long): String {
    if (limitMinor <= 0L) return ""
    if (owedMinor <= 0L) return "0% used"
    val whole = owedMinor * 100 / limitMinor
    return if (whole < 1L) "under 1% used" else "${whole.coerceAtMost(999L)}% used"
}
