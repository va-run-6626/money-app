package com.moneytracker.ui.trackers

import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.moneytracker.domain.Money
import com.moneytracker.domain.MoneyClock
import com.moneytracker.domain.track.Lending
import com.moneytracker.ui.common.container
import com.moneytracker.ui.common.factoryOf
import com.moneytracker.ui.design.Caption
import com.moneytracker.ui.design.LedgerRow
import com.moneytracker.ui.design.LocalMoney
import com.moneytracker.ui.design.LocalMoneyType
import com.moneytracker.ui.design.MoneyScreen
import com.moneytracker.ui.design.Rule
import com.moneytracker.ui.design.Track
import com.moneytracker.ui.design.gutter

/**
 * Money lent that has not come back yet, and money you owe people. Lent money is still yours,
 * so it counts towards net worth; it never counts towards a month's spending.
 */
@Composable
fun LendingScreen(onBack: () -> Unit, onOpen: (Long) -> Unit, onAdd: () -> Unit, onGoals: () -> Unit) {
    val appContainer = container()
    val viewModel: LendingViewModel = viewModel(factory = factoryOf { LendingViewModel(appContainer) })
    val state by viewModel.state.collectAsStateWithLifecycle()
    val palette = LocalMoney.current
    val type = LocalMoneyType.current
    val context = LocalContext.current
    val today = MoneyClock.dateOf(MoneyClock.now())

    MoneyScreen(washAtX = 0.15f) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            BackBar(back = "Trackers", title = "Lending", onBack = onBack, action = "Add", onAction = onAdd)

            Caption("Out there, not back yet", Modifier.gutter().padding(top = 26.dp))
            Text(Money.format(state.outMinor), style = type.figure, color = palette.ink, modifier = Modifier.gutter().padding(top = 8.dp))
            Text(
                if (state.owedToYou.isEmpty()) {
                    "nobody owes you anything right now"
                } else {
                    "across ${Lending.people(state.people)} · ${oldestText(state.oldestDays ?: 0L)}"
                },
                style = type.secondary,
                color = palette.dim,
                modifier = Modifier.gutter().padding(top = 11.dp),
            )

            Rule(Modifier.padding(top = 24.dp))
            Caption("Owed to you", Modifier.gutter().padding(top = 16.dp, bottom = 2.dp))
            state.owedToYou.forEachIndexed { index, line ->
                LendingRow(
                    line = line,
                    since = Lending.since(MoneyClock.dateOf(line.lending.startedAt), today),
                    divider = index > 0,
                    action = if (line.standing.backMinor > 0) "Mark settled" else "Nudge",
                    onAction = {
                        if (line.standing.backMinor > 0) {
                            viewModel.settle(line)
                        } else {
                            val send = Intent(Intent.ACTION_SEND).apply {
                                setType("text/plain")
                                putExtra(Intent.EXTRA_TEXT, nudgeText(line))
                            }
                            context.startActivity(Intent.createChooser(send, "Nudge ${line.lending.person}"))
                        }
                    },
                    onOpen = { onOpen(line.lending.id) },
                )
            }
            if (state.owedToYou.isEmpty() && state.loaded) {
                Text("Nobody, right now.", style = type.secondary, color = palette.faint, modifier = Modifier.gutter().padding(top = 15.dp, bottom = 4.dp))
            }
            LedgerRow(
                name = "Lent someone money",
                sub = "or paid for them, and they will pay you back",
                flagged = state.owedToYou.isEmpty() && state.loaded,
                onClick = onAdd,
            )

            Rule(Modifier.padding(top = 4.dp))
            Caption("You owe", Modifier.gutter().padding(top = 16.dp))
            state.youOwe.forEachIndexed { index, line ->
                LendingRow(
                    line = line,
                    since = Lending.since(MoneyClock.dateOf(line.lending.startedAt), today),
                    divider = index > 0,
                    action = "Paid back",
                    onAction = { viewModel.settle(line) },
                    onOpen = { onOpen(line.lending.id) },
                    theyOwe = false,
                )
            }
            if (state.youOwe.isEmpty()) {
                val others = listOfNotNull(
                    "the card".takeIf { state.cardOwes },
                    "the loan".takeIf { state.hasLoan },
                )
                Text(
                    if (others.isEmpty()) "Nothing." else "Nothing, other than ${others.joinToString(" and ")}.",
                    style = type.secondary,
                    color = palette.faint,
                    modifier = Modifier.gutter().padding(top = 15.dp),
                )
            }

            Rule(Modifier.padding(top = 20.dp))
            Text(
                "Money lent is still yours, so it counts towards net worth, but never towards a month’s " +
                    "spending. When it comes back, the two payments cancel out and the month stays unchanged.",
                style = type.footnote,
                color = palette.faint,
                modifier = Modifier.gutter().padding(top = 17.dp, end = 8.dp),
            )
            Row(
                Modifier.fillMaxWidth().clickable(onClick = onGoals).gutter().padding(top = 22.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Caption("What you are saving for", Modifier.weight(1f))
                Text("Goals →", style = type.secondary, color = palette.accent)
            }
            Spacer(Modifier.height(28.dp))
        }
    }
}

/** One lending: who, what for and since when, what is still out, a bar of what came back. */
@Composable
private fun LendingRow(
    line: LendingLine,
    since: String,
    divider: Boolean,
    action: String,
    onAction: () -> Unit,
    onOpen: () -> Unit,
    theyOwe: Boolean = true,
) {
    val palette = LocalMoney.current
    val type = LocalMoneyType.current
    Column(Modifier.fillMaxWidth()) {
        if (divider) Rule(faint = true)
        Column(Modifier.fillMaxWidth().clickable(onClick = onOpen).gutter().padding(top = 14.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    Text(line.lending.person, style = type.row, color = palette.ink)
                    Text(
                        listOfNotNull(line.lending.what?.takeIf { it.isNotBlank() }, since).joinToString(" · "),
                        style = type.footnote,
                        color = palette.dim,
                    )
                }
                Spacer(Modifier.width(10.dp))
                Text(
                    Money.format(line.standing.outstandingMinor),
                    style = type.rowAmount,
                    color = if (theyOwe) palette.ink else palette.owed,
                )
            }
            Track(fraction = line.standing.fractionBack, color = palette.good, modifier = Modifier.padding(top = 9.dp))
        }
        Row(Modifier.fillMaxWidth().gutter().padding(top = 8.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                Lending.progress(line.standing, { Money.format(it) }, theyOwe),
                style = type.footnote,
                color = palette.faint,
                modifier = Modifier.weight(1f),
            )
            Text(action, style = type.footnote, color = palette.accent, modifier = Modifier.clickable(onClick = onAction))
        }
    }
}

internal fun oldestText(days: Long): String = when (days) {
    0L -> "the oldest is from today"
    1L -> "oldest is 1 day old"
    else -> "oldest is $days days old"
}
