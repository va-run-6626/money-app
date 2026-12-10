package com.moneytracker.ui.accounts

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.moneytracker.data.local.AccountEntity
import com.moneytracker.domain.Money
import com.moneytracker.domain.MoneyClock
import com.moneytracker.domain.model.AccountType
import com.moneytracker.domain.text.AppSource
import com.moneytracker.ui.common.EmptyNote
import com.moneytracker.ui.common.container
import com.moneytracker.ui.common.factoryOf
import com.moneytracker.ui.common.formatDate
import com.moneytracker.ui.common.label
import com.moneytracker.ui.common.utcMidnightOf
import com.moneytracker.ui.common.withPickedDate
import com.moneytracker.ui.theme.tabular
import kotlinx.coroutines.launch

private data class BankPreset(val label: String, val type: AccountType, val senders: String)

private val BANK_PRESETS = listOf(
    // UPI apps pay out of the bank account behind them, so they are linked to that account.
    BankPreset("SBI", AccountType.HUB, "app:com.google.android.apps.nbu.paisa.user, app:com.phonepe.app, SBIUPI"),
    BankPreset("HDFC", AccountType.HUB, "HDFCBK, HDFCBN"),
    BankPreset("ICICI", AccountType.HUB, "ICICIB"),
    BankPreset("Axis", AccountType.HUB, "AXISBK"),
    BankPreset("Slice", AccountType.SPEND, "app:indwin.c3.shareapp, SLCBNK"),
    BankPreset("Slice Card", AccountType.CARD, "app:indwin.c3.shareapp, SLCBNK"),
    BankPreset("Cash", AccountType.CASH, ""),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AccountDialog(
    account: AccountEntity?,
    now: Long,
    initialSenders: String,
    onDismiss: () -> Unit,
    onDelete: (AccountEntity) -> Unit,
    onSave: (Long, String, AccountType, String?, Long, Long, Long?, Long?, Boolean, String) -> Unit,
) {
    var name by remember { mutableStateOf(account?.name.orEmpty()) }
    var type by remember { mutableStateOf(account?.type ?: AccountType.SPEND) }
    var hint by remember { mutableStateOf(account?.identifierHint.orEmpty()) }
    var opening by remember {
        mutableStateOf(
            account?.let { Money.format(it.openingMinor, withSymbol = false).replace(",", "") }.orEmpty(),
        )
    }
    var alertAt by remember {
        mutableStateOf(
            account?.alertAtMinor?.let { Money.format(it, withSymbol = false).replace(",", "") }.orEmpty(),
        )
    }
    var alertAbove by remember { mutableStateOf(account?.alertWhenAbove ?: true) }
    var creditLimit by remember {
        mutableStateOf(
            account?.creditLimitMinor?.let { Money.format(it, withSymbol = false).replace(",", "") }.orEmpty(),
        )
    }
    var openingAt by remember { mutableStateOf(account?.openingAt ?: MoneyClock.startOfDay(MoneyClock.dateOf(now))) }
    var senders by remember(initialSenders) { mutableStateOf(initialSenders) }
    var showDate by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (account == null) "New account" else "Edit account") },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.verticalScroll(rememberScrollState()),
            ) {
                if (account == null) {
                    Text("Quick presets", style = MaterialTheme.typography.labelMedium)
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        BANK_PRESETS.forEach { preset ->
                            SuggestionChip(
                                onClick = {
                                    name = preset.label
                                    type = preset.type
                                    senders = preset.senders
                                },
                                label = { Text(preset.label) },
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    AccountType.entries.forEach { option ->
                        FilterChip(
                            selected = option == type,
                            onClick = { type = option },
                            label = { Text(option.label()) },
                        )
                    }
                }
                Text(
                    typeHelp(type),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = hint,
                    onValueChange = { hint = it },
                    label = { Text("Last 4 digits (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = opening,
                    onValueChange = { opening = it },
                    label = { Text(if (type == AccountType.CARD) "Opening owed (₹)" else "Opening balance (₹)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (type == AccountType.CARD) {
                    OutlinedTextField(
                        value = creditLimit,
                        onValueChange = { creditLimit = it },
                        label = { Text("Credit limit (₹, optional)") },
                        placeholder = { Text("250000") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                OutlinedTextField(
                    value = alertAt,
                    onValueChange = { alertAt = it },
                    label = {
                        Text(
                            if (alertAbove) "Tell me once it goes past (₹, optional)"
                            else "Tell me once it drops below (₹, optional)",
                        )
                    },
                    placeholder = { Text(if (type == AccountType.CARD) "3500" else "500") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = alertAbove,
                        onClick = { alertAbove = true },
                        label = { Text("Past this") },
                    )
                    FilterChip(
                        selected = !alertAbove,
                        onClick = { alertAbove = false },
                        label = { Text("Below this") },
                    )
                }
                Text(
                    "A line you draw yourself. It is the only thing the app will nag you about, " +
                        "and nothing else is derived from it.",
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(top = 4.dp),
                )
                OutlinedButton(onClick = { showDate = true }, modifier = Modifier.fillMaxWidth()) {
                    Text("Balance as of ${formatDate(openingAt)}")
                }
                if (type != AccountType.CASH) {
                    Text(
                        "Which apps pay from this account",
                        style = MaterialTheme.typography.labelMedium,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        AppSource.PRESETS.forEach { preset ->
                            val token = AppSource.link(preset.packageName)
                            FilterChip(
                                selected = senders.contains(token, ignoreCase = true),
                                onClick = { senders = toggleSource(senders, token) },
                                label = { Text(preset.label) },
                            )
                        }
                    }
                    OutlinedTextField(
                        value = senders,
                        onValueChange = { senders = it },
                        label = { Text("Capture sources, comma separated") },
                        placeholder = { Text("app:indwin.c3.shareapp") },
                        supportingText = {
                            Text("Only payments from the apps listed here are recorded.")
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                error?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                if (account != null) {
                    TextButton(onClick = { onDelete(account) }) { Text("Delete account") }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val openingMinor = if (opening.isBlank()) 0L else Money.parse(opening)
                val limitMinor = if (creditLimit.isBlank()) null else Money.parse(creditLimit)
                when {
                    name.isBlank() -> error = "Give the account a name"
                    openingMinor == null -> error = "Opening balance isn't a number"
                    else -> onSave(
                        account?.id ?: 0,
                        name,
                        type,
                        hint,
                        openingMinor,
                        openingAt,
                        limitMinor,
                        if (alertAt.isBlank()) null else Money.parse(alertAt),
                        alertAbove,
                        senders,
                    )
                }
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )

    if (showDate) {
        val state = rememberDatePickerState(initialSelectedDateMillis = utcMidnightOf(openingAt))
        DatePickerDialog(
            onDismissRequest = { showDate = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { openingAt = withPickedDate(openingAt, it) }
                    showDate = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { showDate = false }) { Text("Cancel") } },
        ) {
            DatePicker(state = state)
        }
    }
}

/** Adds or removes one `app:<package>` token, keeping the rest of the list as the user typed it. */
private fun toggleSource(current: String, token: String): String {
    val parts = current.split(',', ';').map { it.trim() }.filter { it.isNotEmpty() }
    val without = parts.filterNot { it.equals(token, ignoreCase = true) }
    val next = if (without.size == parts.size) parts + token else without
    return next.joinToString(", ")
}

private fun typeHelp(type: AccountType): String = when (type) {
    AccountType.HUB -> "Salary lands here; saving, card bills and loan payments leave from here."
    AccountType.SPEND -> "Day-to-day spending account."
    AccountType.CARD -> "Credit card. Its balance is what you owe, and goes up when you spend."
    AccountType.CASH -> "Wallet cash. Entered by hand — no SMS for this one."
    AccountType.DEPOSIT -> "An FD, sweep or RD. Counts towards what you own, never towards what you can spend."
}
