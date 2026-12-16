package com.moneytracker.ui.accounts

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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.moneytracker.data.local.AccountEntity
import com.moneytracker.domain.Money
import com.moneytracker.domain.model.AccountType
import com.moneytracker.domain.model.isOwed
import com.moneytracker.domain.model.isParked
import com.moneytracker.domain.model.isSpendable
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
 * What you have, what you owe, and what is not reachable today — in that order, because that
 * is the order the questions arrive in.
 */
@Composable
fun AccountsScreen(onReconcile: () -> Unit, onCardBill: () -> Unit = {}, onTrackers: () -> Unit = {}) {
    val appContainer = container()
    val viewModel: AccountsViewModel = viewModel(factory = factoryOf { AccountsViewModel(appContainer) })
    val accounts by viewModel.accounts.collectAsStateWithLifecycle()
    val balances by viewModel.balances.collectAsStateWithLifecycle()
    val palette = LocalMoney.current
    val type = LocalMoneyType.current

    var editing by remember { mutableStateOf<AccountEntity?>(null) }
    var adding by remember { mutableStateOf(false) }
    var senders by remember { mutableStateOf("") }

    LaunchedEffect(editing) {
        senders = editing?.let { account ->
            viewModel.sendersOf(account.id).joinToString(", ") { it.senderId }
        }.orEmpty()
    }

    fun balance(account: AccountEntity) = balances[account.id] ?: account.openingMinor

    val live = accounts.filterNot { it.archived }
    val spendable = live.filter { it.type.isSpendable }
    val cards = live.filter { it.type.isOwed }
    val parked = live.filter { it.type.isParked }
    val spendableTotal = spendable.sumOf { balance(it) }
    val owedTotal = cards.sumOf { balance(it) }

    MoneyScreen(washAtX = 0.85f) {
        Column(Modifier.verticalScroll(rememberScrollState())) {

            Row(
                Modifier.fillMaxWidth().gutter().padding(top = 22.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                Text("Accounts", style = type.title, color = palette.ink, modifier = Modifier.weight(1f))
                Text(
                    "Add",
                    style = type.secondary,
                    color = palette.accent,
                    modifier = Modifier.clickable { adding = true },
                )
            }

            Spacer(Modifier.height(26.dp))
            Caption("Spendable right now", Modifier.gutter())
            Spacer(Modifier.height(8.dp))
            Text(
                Money.format(spendableTotal),
                style = type.figure,
                color = palette.ink,
                modifier = Modifier.gutter(),
            )
            if (owedTotal > 0) {
                Spacer(Modifier.height(11.dp))
                Text(
                    Money.format(owedTotal) + " of it is already owed on the card",
                    style = type.secondary,
                    color = palette.muted,
                    modifier = Modifier.gutter(),
                )
            }

            Spacer(Modifier.height(24.dp))
            Rule()

            if (spendable.isNotEmpty()) {
                Caption("In your pocket", Modifier.gutter().padding(top = 16.dp))
                spendable.forEachIndexed { index, account ->
                    if (index > 0) Rule(faint = true)
                    LedgerRow(
                        name = account.name,
                        sub = describe(account),
                        amount = Money.format(balance(account)),
                        onClick = { editing = account },
                    )
                }
                Spacer(Modifier.height(10.dp))
                Rule()
            }

            cards.forEach { card ->
                Caption("What you owe", Modifier.gutter().padding(top = 16.dp))
                Row(
                    Modifier.fillMaxWidth().clickable { editing = card }.gutter().padding(top = 13.dp),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(card.name, style = type.row, color = palette.owed)
                        Text(describe(card), style = type.footnote, color = palette.faint)
                    }
                    Text(Money.format(balance(card)), style = type.rowAmount, color = palette.owed)
                }
                val limit = card.creditLimitMinor ?: 0L
                if (limit > 0) {
                    Spacer(Modifier.height(12.dp))
                    Track(
                        fraction = balance(card).toFloat() / limit,
                        color = palette.owed,
                        modifier = Modifier.gutter(),
                    )
                    Row(Modifier.fillMaxWidth().gutter().padding(top = 7.dp)) {
                        Text(
                            percentOf(balance(card), limit) + " of your " +
                                Money.format(limit) + " limit",
                            style = type.footnote,
                            color = palette.faint,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            Money.format((limit - balance(card)).coerceAtLeast(0)) + " free",
                            style = type.footnote,
                            color = palette.dim,
                        )
                    }
                }
                Spacer(Modifier.height(16.dp))
                LedgerRow(
                    name = "What this month's bill will be",
                    sub = "and whether the money for it is there",
                    onClick = onCardBill,
                )
                Spacer(Modifier.height(4.dp))
                Rule()
            }

            if (parked.isNotEmpty()) {
                Caption("Parked, not spendable", Modifier.gutter().padding(top = 16.dp))
                parked.forEachIndexed { index, account ->
                    if (index > 0) Rule(faint = true)
                    LedgerRow(
                        name = account.name,
                        sub = describe(account),
                        amount = Money.format(balance(account)),
                        nameColor = palette.muted,
                        amountColor = palette.muted,
                        onClick = { editing = account },
                    )
                }
                Spacer(Modifier.height(10.dp))
                Rule()
            }

            if (live.isEmpty()) {
                Text(
                    "No accounts yet.",
                    style = type.secondary,
                    color = palette.faint,
                    modifier = Modifier.gutter().padding(top = 20.dp),
                )
            }

            LedgerRow(
                name = "Check these against your bank app",
                sub = "the monthly reconcile — it takes a minute",
                flagged = true,
                onClick = onReconcile,
                modifier = Modifier.padding(top = 6.dp),
            )
            LedgerRow(
                name = "Trackers and planners",
                sub = "the loan, the card bill, SIP, EPF, net worth",
                amount = "→",
                amountColor = palette.dim,
                onClick = onTrackers,
                modifier = Modifier.padding(top = 4.dp),
            )

            Spacer(Modifier.height(104.dp))
        }
    }

    val dialogFor = editing
    if (dialogFor != null || adding) {
        AccountDialog(
            account = dialogFor,
            now = viewModel.now(),
            initialSenders = if (dialogFor != null) senders else "",
            onDismiss = { editing = null; adding = false },
            onDelete = { account -> viewModel.delete(account); editing = null },
            onSave = { id, name, accountType, hint, opening, openingAt, limit, alertAt, alertAbove, sources ->
                viewModel.saveWithSources(
                    id = id,
                    name = name,
                    type = accountType,
                    identifierHint = hint,
                    openingMinor = opening,
                    openingAt = openingAt,
                    creditLimitMinor = limit,
                    alertAtMinor = alertAt,
                    alertWhenAbove = alertAbove,
                    sources = sources,
                )
                editing = null
                adding = false
            },
        )
    }
}

/** The second line of an account row: what kind it is, in the app's own words. */
private fun describe(account: AccountEntity): String = when (account.type) {
    AccountType.HUB -> "your hub — salary lands here"
    AccountType.SPEND -> "day-to-day spending"
    AccountType.CASH -> "cash you count yourself"
    AccountType.CARD -> "its balance is what you owe"
    AccountType.DEPOSIT -> "counts towards what you own, not what you can spend"
}

/**
 * Integer division reported a card with money on it as "0%": ₹2,000 against a ₹2,50,000 limit is
 * 0.8%, and the floor of that is nothing at all. A balance that exists should never read as
 * untouched.
 */
internal fun percentOf(part: Long, whole: Long): String {
    if (whole <= 0L) return ""
    if (part <= 0L) return "0%"
    val percent = part * 100 / whole
    return if (percent < 1L) "under 1%" else "${percent.coerceAtMost(999L)}%"
}
