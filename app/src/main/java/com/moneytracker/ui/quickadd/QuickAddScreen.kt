package com.moneytracker.ui.quickadd

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.moneytracker.data.local.AccountEntity
import com.moneytracker.data.local.TransactionEntity
import com.moneytracker.domain.Money
import com.moneytracker.domain.MoneyClock
import com.moneytracker.domain.model.AccountType
import com.moneytracker.domain.model.CategoryGroup
import com.moneytracker.domain.model.TxKind
import com.moneytracker.domain.model.TxSource
import com.moneytracker.ui.common.SectionTitle
import com.moneytracker.ui.common.container
import com.moneytracker.ui.common.formatTime
import com.moneytracker.ui.common.label
import kotlinx.coroutines.launch

/** Amounts worth one tap, because most daily spending is small and round. */
private val QUICK_AMOUNTS = listOf(20L, 50L, 100L, 200L, 500L)

/** A payment this close to one already recorded, for the same account and amount, is suspicious. */
private const val DUPLICATE_WINDOW_MS = 90 * 60 * 1000L

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickAddScreen(
    suggestedAccountId: Long?,
    suggestedTime: Long?,
    onClose: () -> Unit,
) {
    val appContainer = container()
    val scope = rememberCoroutineScope()
    val focus = remember { FocusRequester() }

    val accounts by produceState(initialValue = emptyList<AccountEntity>()) {
        value = appContainer.accounts.activeNow()
    }
    var amount by remember { mutableStateOf("") }
    var accountId by remember { mutableStateOf(suggestedAccountId) }
    var group by remember { mutableStateOf(CategoryGroup.DAILY) }
    var payee by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var duplicate by remember { mutableStateOf<TransactionEntity?>(null) }
    var saving by remember { mutableStateOf(false) }

    val occurredAt = suggestedTime ?: MoneyClock.now()

    LaunchedEffect(accounts) {
        if (accountId == null) {
            accountId = (accounts.firstOrNull { it.type == AccountType.SPEND } ?: accounts.firstOrNull())?.id
        }
    }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    fun save(force: Boolean) {
        val minor = Money.parse(amount)
        val account = accountId
        when {
            minor == null || minor <= 0 -> { error = "Enter an amount"; return }
            account == null -> { error = "Add an account first"; return }
        }
        saving = true
        scope.launch {
            if (!force) {
                val near = appContainer.transactions.monthWindow(
                    occurredAt - DUPLICATE_WINDOW_MS,
                    occurredAt + DUPLICATE_WINDOW_MS,
                )
                val clash = near.firstOrNull {
                    it.accountId == account && it.amountMinor == minor && !it.inflow
                }
                if (clash != null) {
                    duplicate = clash
                    saving = false
                    return@launch
                }
            }
            appContainer.transactions.save(
                TransactionEntity(
                    kind = TxKind.SPENDING,
                    amountMinor = minor!!,
                    accountId = account!!,
                    inflow = false,
                    occurredAt = occurredAt,
                    categoryGroup = group,
                    counterparty = payee.trim().ifEmpty { null },
                    source = TxSource.MANUAL,
                    needsCategory = false,
                    createdAt = MoneyClock.now(),
                ),
            )
            onClose()
        }
    }

    Scaffold(topBar = { TopAppBar(title = { Text("Quick add") }) }) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (suggestedTime != null) {
                Text(
                    "For the payment around ${formatTime(suggestedTime)}.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            OutlinedTextField(
                value = amount,
                onValueChange = { amount = it; error = null },
                label = { Text("Amount (₹)") },
                singleLine = true,
                isError = error != null,
                supportingText = error?.let { message -> { Text(message) } },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp).focusRequester(focus),
            )

            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                QUICK_AMOUNTS.forEach { rupees ->
                    FilterChip(
                        selected = amount == rupees.toString(),
                        onClick = { amount = rupees.toString(); error = null },
                        label = { Text("₹$rupees") },
                    )
                }
            }

            SectionTitle("What for")
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CategoryGroup.entries.forEach { option ->
                    FilterChip(
                        selected = option == group,
                        onClick = { group = option },
                        label = { Text(option.label()) },
                    )
                }
            }

            SectionTitle("Paid from")
            if (accounts.isEmpty()) {
                Text(
                    "No accounts yet — add one on the Accounts tab.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                accounts.forEach { account ->
                    FilterChip(
                        selected = account.id == accountId,
                        onClick = { accountId = account.id },
                        label = { Text("${account.name} · ${account.type.label()}") },
                    )
                }
            }

            OutlinedTextField(
                value = payee,
                onValueChange = { payee = it },
                label = { Text("Who / where (optional)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
            )

            Button(
                enabled = !saving,
                onClick = { save(force = false) },
                modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
            ) { Text(if (saving) "Adding…" else "Add payment") }

            OutlinedButton(
                onClick = onClose,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 32.dp),
            ) { Text("Cancel") }
        }
    }

    duplicate?.let { clash ->
        AlertDialog(
            onDismissRequest = { duplicate = null },
            title = { Text("Already recorded?") },
            text = {
                Text(
                    "${Money.format(clash.amountMinor)} from the same account was recorded at " +
                        "${formatTime(clash.occurredAt)}. Adding this would count the money twice.",
                )
            },
            confirmButton = {
                TextButton(onClick = { duplicate = null; save(force = true) }) {
                    Text("Add anyway")
                }
            },
            dismissButton = {
                TextButton(onClick = { duplicate = null; onClose() }) { Text("Skip it") }
            },
        )
    }
}
