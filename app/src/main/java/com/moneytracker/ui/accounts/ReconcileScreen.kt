package com.moneytracker.ui.accounts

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.moneytracker.data.local.AccountEntity
import com.moneytracker.domain.Money
import com.moneytracker.domain.model.isOwed
import com.moneytracker.domain.model.isParked
import com.moneytracker.domain.model.isSpendable
import com.moneytracker.ui.common.container
import com.moneytracker.ui.common.factoryOf
import com.moneytracker.ui.design.Caption
import com.moneytracker.ui.design.LocalMoney
import com.moneytracker.ui.design.LocalMoneyType
import com.moneytracker.ui.design.MoneyScreen
import com.moneytracker.ui.design.PrimaryButton
import com.moneytracker.ui.design.QuietButton
import com.moneytracker.ui.design.Rule
import com.moneytracker.ui.design.SerifInput
import com.moneytracker.ui.design.gutter

/**
 * One account at a time, with its own screen. The ledger is only ever as true as the last time
 * someone checked it against the bank, and a list of six inputs is a form nobody finishes.
 */
@Composable
fun ReconcileScreen(onBack: () -> Unit) {
    val appContainer = container()
    val viewModel: AccountsViewModel = viewModel(factory = factoryOf { AccountsViewModel(appContainer) })
    val accounts by viewModel.accounts.collectAsStateWithLifecycle()
    val balances by viewModel.balances.collectAsStateWithLifecycle()
    val palette = LocalMoney.current
    val type = LocalMoneyType.current

    val queue = remember(accounts) {
        accounts.filterNot { it.archived }
            .sortedBy { account ->
                when {
                    account.type.isSpendable -> 0
                    account.type.isOwed -> 1
                    else -> 2
                }
            }
    }

    var index by remember { mutableIntStateOf(0) }
    var typed by remember { mutableStateOf("") }

    if (queue.isEmpty() || index >= queue.size) {
        Finished(onBack = onBack, checked = queue.size)
        return
    }

    val account = queue[index]
    val expected = balances[account.id] ?: account.openingMinor
    val actual = Money.parse(typed)
    val difference = actual?.let { it - expected }

    fun settle(withActual: Long) {
        viewModel.reconcile(account.id, expected, withActual)
        typed = ""
        index += 1
    }

    MoneyScreen(washAtX = 0.5f) {
        Column(Modifier.verticalScroll(rememberScrollState()).weight(1f)) {
            Row(
                Modifier.fillMaxWidth().gutter().padding(top = 22.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "Later",
                    style = type.secondary,
                    color = palette.dim,
                    modifier = Modifier.weight(1f).clickable(onClick = onBack),
                )
                Caption("Reconcile")
                Text(
                    "${index + 1} / ${queue.size}",
                    style = type.secondary,
                    color = palette.muted,
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.End,
                )
            }

            Row(
                Modifier.fillMaxWidth().gutter().padding(top = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                repeat(queue.size) { position ->
                    Box(
                        Modifier
                            .weight(1f)
                            .height(2.dp)
                            .background(if (position <= index) palette.accent else palette.trackBase),
                    )
                }
            }

            Text(
                "Open your bank app.\nWhat does ${account.name} say?",
                style = type.question,
                color = palette.ink,
                modifier = Modifier.gutter().padding(top = 30.dp),
            )
            Text(
                "Type the balance you can see. If the two differ, this app is the one that is " +
                    "wrong — it will correct itself.",
                style = type.secondary,
                color = palette.dim,
                modifier = Modifier.gutter().padding(top = 12.dp, end = 24.dp),
            )

            Spacer(Modifier.height(26.dp))
            Rule()

            Row(
                Modifier.fillMaxWidth().gutter().padding(vertical = 15.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    if (account.type.isOwed) "This app thinks you owe" else "This app thinks",
                    style = type.secondary,
                    color = palette.dim,
                    modifier = Modifier.weight(1f),
                )
                Text(Money.format(expected), style = type.row, color = palette.muted)
            }

            Rule(faint = true)
            Column(Modifier.gutter().padding(top = 18.dp, bottom = 20.dp)) {
                Caption(
                    if (account.type.isOwed) "What the card says you owe" else "What the bank app says",
                    color = palette.accentQuiet,
                )
                Spacer(Modifier.height(10.dp))
                SerifInput(
                    value = typed,
                    onValueChange = { typed = it },
                    placeholder = "0",
                    style = type.figure,
                    fill = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            if (difference != null) {
                Rule(faint = true)
                Row(
                    Modifier.fillMaxWidth().gutter().padding(vertical = 15.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "Difference",
                        style = type.secondary,
                        color = palette.dim,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        if (difference == 0L) "none, they agree" else Money.formatSigned(difference),
                        style = type.row,
                        color = when {
                            difference == 0L -> palette.good
                            difference < 0 -> palette.owed
                            else -> palette.good
                        },
                    )
                }
            }

            Rule()
            Text(
                "An adjustment is written so the two agree. Adjustments are never counted as " +
                    "spending, so your month stays honest.",
                style = type.footnote,
                color = palette.faint,
                modifier = Modifier.gutter().padding(top = 18.dp),
            )

            val remaining = queue.drop(index + 1)
            if (remaining.isNotEmpty()) {
                Caption("Still to check", Modifier.gutter().padding(top = 26.dp))
                remaining.forEach { next ->
                    Rule(faint = true)
                    Row(
                        Modifier.fillMaxWidth().gutter().padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            next.name,
                            style = type.row,
                            color = palette.muted,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            Money.format(balances[next.id] ?: next.openingMinor) +
                                if (next.type.isOwed) " owed" else "",
                            style = type.footnote,
                            color = palette.faint,
                        )
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }

        Column(Modifier.fillMaxWidth().gutter().padding(bottom = 20.dp)) {
            PrimaryButton(
                label = when {
                    actual == null -> "Type what it says"
                    difference == 0L -> "They agree — next"
                    else -> "Accept ${Money.formatSigned(difference ?: 0L)} and continue"
                },
                onClick = { actual?.let(::settle) },
                enabled = actual != null,
            )
            QuietButton("They already match — skip", onClick = { settle(expected) })
        }
    }
}

/** Nothing left to check. Said plainly, then out of the way. */
@Composable
private fun Finished(onBack: () -> Unit, checked: Int) {
    val palette = LocalMoney.current
    val type = LocalMoneyType.current
    MoneyScreen(washAtX = 0.5f) {
        Spacer(Modifier.height(90.dp))
        Text(
            if (checked == 0) "There is nothing to check yet." else "That is all of them.",
            style = type.question,
            color = palette.ink,
            modifier = Modifier.gutter(),
        )
        Text(
            if (checked == 0) {
                "Add an account first and this becomes the monthly minute that keeps the ledger true."
            } else {
                "The ledger and your bank agree. Worth doing once a month, and no more often."
            },
            style = type.secondary,
            color = palette.dim,
            modifier = Modifier.gutter().padding(top = 12.dp, end = 24.dp),
        )
        Spacer(Modifier.weight(1f))
        Column(Modifier.fillMaxWidth().gutter().padding(bottom = 20.dp)) {
            PrimaryButton("Done", onClick = onBack)
        }
    }
}
