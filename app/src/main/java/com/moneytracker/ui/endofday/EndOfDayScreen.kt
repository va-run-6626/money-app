package com.moneytracker.ui.endofday

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.moneytracker.capture.Notifier
import com.moneytracker.data.local.TransactionEntity
import com.moneytracker.domain.Money
import com.moneytracker.domain.MoneyClock
import com.moneytracker.domain.nudge.EndOfDay
import com.moneytracker.ui.common.container
import com.moneytracker.ui.common.factoryOf
import com.moneytracker.ui.common.label
import com.moneytracker.ui.common.txAmount
import com.moneytracker.ui.common.txAmountColor
import com.moneytracker.ui.common.txTitle
import com.moneytracker.ui.design.Caption
import com.moneytracker.ui.design.LedgerRow
import com.moneytracker.ui.design.LocalMoney
import com.moneytracker.ui.design.LocalMoneyType
import com.moneytracker.ui.design.MoneyDims
import com.moneytracker.ui.design.MoneyScreen
import com.moneytracker.ui.design.PrimaryButton
import com.moneytracker.ui.design.QuietButton
import com.moneytracker.ui.design.Rule
import com.moneytracker.ui.design.TextTabs
import com.moneytracker.ui.design.gutter
import java.time.format.DateTimeFormatter

private val clock = DateTimeFormatter.ofPattern("HH:mm")

/**
 * What the 21:30 notification opens: the one ask a day about money that came in, with the day's
 * spending under it so the day can be closed in one look.
 */
@Composable
fun EndOfDayScreen(
    onClose: () -> Unit,
    /** Opens a lending, where money that came back is logged. */
    onLending: (Long) -> Unit,
    /** Opens Quick add for money in. */
    onMoneyIn: () -> Unit,
    onOpenTransaction: (Long) -> Unit,
) {
    val appContainer = container()
    val viewModel: EndOfDayViewModel = viewModel(factory = factoryOf { EndOfDayViewModel(appContainer) })
    val state by viewModel.state.collectAsStateWithLifecycle()
    val palette = LocalMoney.current
    val type = LocalMoneyType.current
    val context = LocalContext.current
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val now = remember { MoneyClock.zoned(MoneyClock.now()).format(clock) }

    // Opened, from the notification or not: the ask has been seen.
    LaunchedEffect(Unit) { Notifier.cancelEndOfDay(context) }

    // Both buttons, and Close, leave once: a second tap must not pop the screen under this one.
    var leaving by remember { mutableStateOf(false) }
    val close = { if (!leaving) { leaving = true; onClose() } }
    val done = { if (!leaving) { leaving = true; viewModel.markDone { onClose() } } }

    MoneyScreen(washAtX = 0.18f) {
        Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())) {
            Row(Modifier.fillMaxWidth().gutter().padding(top = 22.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(now, style = type.secondary, color = palette.dim, modifier = Modifier.weight(1f))
                Caption("Today")
                Text(
                    "Close",
                    style = type.secondary,
                    color = palette.dim,
                    textAlign = TextAlign.End,
                    modifier = Modifier.weight(1f).clickable(onClick = close),
                )
            }

            Text(
                "Anything come in today?",
                style = type.question,
                color = palette.ink,
                modifier = Modifier.gutter().padding(top = 30.dp),
            )
            Text(
                "Money received almost never gets logged in the moment. This is the one ask, once a day, and then it is done.",
                style = type.secondary,
                color = palette.dim,
                modifier = Modifier.gutter().padding(top = 14.dp),
            )

            if (state.loaded) {
                TextTabs(
                    labels = listOf("Someone paid me back", "Other money in"),
                    selected = tab,
                    onSelect = { tab = it },
                    modifier = Modifier.gutter().padding(top = 24.dp, bottom = 12.dp),
                )
                Rule()

                if (tab == 0) {
                    state.owed.forEach { owed ->
                        val back = owed.backTodayMinor
                        LedgerRow(
                            name = owed.line.lending.person,
                            sub = if (owed.settled) {
                            "paid back in full"
                        } else {
                            Money.format(roundRupee(owed.line.standing.outstandingMinor)) + " still out"
                        },
                            amount = if (back > 0) "+" + Money.format(back) else "Add",
                            amountColor = if (back > 0) palette.accent else palette.dim,
                            flagged = back > 0,
                            onClick = {
                            val payback = owed.lastBackTodayId
                            when {
                                !owed.settled -> onLending(owed.line.lending.id)
                                payback != null -> onOpenTransaction(payback)
                            }
                        },
                        )
                        Rule(faint = true)
                    }
                    LedgerRow(
                        name = "Someone else",
                        nameColor = palette.muted,
                        amount = "Add",
                        amountColor = palette.dim,
                        onClick = onMoneyIn,
                    )
                } else {
                    state.otherIn.forEach { tx ->
                        LedgerRow(
                            name = txTitle(tx),
                            sub = tx.incomeKind?.label() ?: "Money in",
                            amount = txAmount(tx),
                            amountColor = txAmountColor(tx),
                            onClick = { onOpenTransaction(tx.id) },
                        )
                        Rule(faint = true)
                    }
                    LedgerRow(
                        name = if (state.otherIn.isEmpty()) "Cash, a refund, anything else" else "Something else",
                        nameColor = palette.muted,
                        amount = "Add",
                        amountColor = palette.dim,
                        onClick = onMoneyIn,
                    )
                }

                Rule(Modifier.padding(top = 18.dp))
                Caption("What today looks like so far", Modifier.gutter().padding(top = 22.dp))
                Row(Modifier.fillMaxWidth().gutter().padding(top = 12.dp), verticalAlignment = Alignment.Bottom) {
                    Column(Modifier.weight(1f)) {
                        Text(Money.format(state.spentMinor), style = type.figure, color = palette.ink)
                        Text(EndOfDay.acrossPayments(state.spending.size), style = type.footnote, color = palette.dim)
                    }
                    val plan = state.todayPlanMinor
                    if (plan != null) {
                        Column(horizontalAlignment = Alignment.End) {
                            val left = EndOfDay.underBy(state.dailySpentMinor, plan)
                            Text(
                                if (left >= 0) {
                                    Money.format(left) + " under today's " + Money.format(plan)
                                } else {
                                    Money.format(-left) + " over today's " + Money.format(plan)
                                },
                                style = type.secondary,
                                color = if (left >= 0) palette.good else palette.owed,
                            )
                            state.dayTypeName?.let { name ->
                                Text(dayTypeLine(name), style = type.footnote, color = palette.dim)
                            }
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))
                state.spending.forEach { tx ->
                    Rule(faint = true)
                    SpendRow(tx, onClick = { onOpenTransaction(tx.id) })
                }
            }
            Spacer(Modifier.height(20.dp))
        }
        // Kept in reach at the bottom, however long the day was.
        PrimaryButton("That is the day, done", onClick = done, modifier = Modifier.gutter().padding(top = 10.dp))
        QuietButton("Nothing came in", onClick = done, modifier = Modifier.padding(bottom = 12.dp))
    }
}

/** A payment from today: who, what it was for on the same line, and the amount. */
@Composable
private fun SpendRow(tx: TransactionEntity, onClick: () -> Unit) {
    val palette = LocalMoney.current
    val type = LocalMoneyType.current
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .gutter()
            .heightIn(min = MoneyDims.row),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(txTitle(tx), style = type.row, color = palette.ink)
        Spacer(Modifier.width(8.dp))
        val what = if (tx.needsCategory) "needs a category" else tx.categoryGroup?.label()
        if (what != null) {
            Text(what, style = type.footnote, color = if (tx.needsCategory) palette.accent else palette.dim)
        }
        Spacer(Modifier.weight(1f))
        Text(txAmount(tx), style = type.rowAmount, color = txAmountColor(tx))
    }
}

/** "a weekend day", "an office day". */
internal fun dayTypeLine(name: String): String {
    val word = name.trim().lowercase()
    val article = if (word.firstOrNull() in setOf('a', 'e', 'i', 'o', 'u')) "an" else "a"
    return if (word.endsWith("day")) "$article $word" else "$article $word day"
}

/** What is still out, to the rupee, the way the lending screens show it. */
private fun roundRupee(minor: Long): Long = Math.floorDiv(minor + 50, 100L) * 100
