package com.moneytracker.ui.activity

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.moneytracker.data.local.AccountEntity
import com.moneytracker.data.local.TransactionEntity
import com.moneytracker.domain.Money
import com.moneytracker.domain.MoneyClock
import com.moneytracker.domain.model.TxKind
import com.moneytracker.ui.common.EmptyNote
import com.moneytracker.ui.common.container
import com.moneytracker.ui.common.factoryOf
import com.moneytracker.ui.common.formatDay
import com.moneytracker.ui.common.formatTime
import com.moneytracker.ui.common.label

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TransactionListScreen(onAdd: () -> Unit, onEdit: (Long) -> Unit) {
    val appContainer = container()
    val vm: ActivityViewModel = viewModel(factory = factoryOf { ActivityViewModel(appContainer) })
    val state by vm.state.collectAsStateWithLifecycle()

    Scaffold(
        topBar = { TopAppBar(title = { Text("Activity") }) },
        floatingActionButton = {
            FloatingActionButton(onClick = onAdd) {
                Icon(Icons.Filled.Add, contentDescription = "Add transaction")
            }
        },
    ) { padding ->
        if (state.loaded && state.transactions.isEmpty()) {
            EmptyNote(
                "No transactions yet.\nAdd one with +, or link an account's SMS sender so payments arrive on their own.",
                Modifier.padding(padding),
            )
            return@Scaffold
        }

        val byDay = state.transactions.groupBy { MoneyClock.dateOf(it.occurredAt) }

        LazyColumn(modifier = Modifier.fillMaxSize().padding(padding)) {
            if (state.needsCategory > 0) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        ),
                    ) {
                        Text(
                            "${state.needsCategory} captured payment(s) still need a category",
                            modifier = Modifier.padding(16.dp),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            }
            byDay.forEach { (day, rows) ->
                item(key = "day-${day}") {
                    DayHeader(
                        title = formatDay(MoneyClock.startOfDay(day)),
                        spentMinor = rows.filter { it.kind == TxKind.SPENDING }.sumOf { it.amountMinor },
                    )
                }
                items(rows, key = { it.id }) { tx ->
                    TransactionRow(
                        tx = tx,
                        account = state.accounts[tx.accountId],
                        counterAccount = tx.counterAccountId?.let { state.accounts[it] },
                        onClick = { onEdit(tx.id) },
                    )
                    HorizontalDivider()
                }
            }
        }
    }
}

@Composable
private fun DayHeader(title: String, spentMinor: Long) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            title,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
        )
        if (spentMinor != 0L) {
            Text(
                "spent ${Money.format(spentMinor)}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun TransactionRow(
    tx: TransactionEntity,
    account: AccountEntity?,
    counterAccount: AccountEntity?,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                primaryLabel(tx),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (tx.needsCategory) FontWeight.SemiBold else FontWeight.Normal,
            )
            Text(
                secondaryLabel(tx, account, counterAccount),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(
            amountLabel(tx),
            style = MaterialTheme.typography.bodyLarge,
            color = if (isInflow(tx)) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        )
    }
}

private fun isInflow(tx: TransactionEntity): Boolean = when (tx.kind) {
    TxKind.MONEY_IN -> true
    TxKind.PASS_THROUGH -> tx.inflow
    TxKind.ADJUSTMENT -> tx.amountMinor > 0
    else -> false
}

private fun primaryLabel(tx: TransactionEntity): String = when {
    tx.needsCategory -> (tx.counterparty ?: "Captured payment") + " — what was this?"
    !tx.counterparty.isNullOrBlank() -> tx.counterparty
    !tx.note.isNullOrBlank() -> tx.note
    else -> kindLabel(tx)
}

private fun kindLabel(tx: TransactionEntity): String = when (tx.kind) {
    TxKind.SPENDING -> tx.categoryGroup?.label() ?: "Spending"
    TxKind.PASS_THROUGH -> if (tx.inflow) "Paid back to me" else "Paid for someone"
    TxKind.MOVE -> tx.moveKind?.label() ?: "Move"
    TxKind.MONEY_IN -> tx.incomeKind?.label() ?: "Money in"
    TxKind.ADJUSTMENT -> "Adjustment"
}

private fun secondaryLabel(
    tx: TransactionEntity,
    account: AccountEntity?,
    counterAccount: AccountEntity?,
): String {
    val where = when {
        tx.kind == TxKind.MOVE && counterAccount != null ->
            "${account?.name ?: "?"} → ${counterAccount.name}"
        else -> account?.name ?: "?"
    }
    return listOfNotNull(formatTime(tx.occurredAt), kindLabel(tx), where).joinToString(" · ")
}

private fun amountLabel(tx: TransactionEntity): String = when {
    tx.kind == TxKind.ADJUSTMENT -> Money.formatSigned(tx.amountMinor)
    isInflow(tx) -> "+" + Money.format(tx.amountMinor)
    else -> "-" + Money.format(tx.amountMinor)
}
