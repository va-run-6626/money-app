package com.moneytracker.ui.activity

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.moneytracker.domain.model.CategoryGroup
import com.moneytracker.domain.model.IncomeKind
import com.moneytracker.domain.model.MoveKind
import com.moneytracker.domain.model.TxKind
import com.moneytracker.ui.common.SectionTitle
import com.moneytracker.ui.common.container
import com.moneytracker.ui.common.factoryOf
import com.moneytracker.ui.common.formatDate
import com.moneytracker.ui.common.label
import com.moneytracker.ui.common.utcMidnightOf
import com.moneytracker.ui.common.withPickedDate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ManualEntryScreen(editId: Long?, onDone: () -> Unit) {
    val appContainer = container()
    val vm: ManualEntryViewModel =
        viewModel(key = "entry-$editId", factory = factoryOf { ManualEntryViewModel(appContainer, editId) })
    val accounts by vm.accounts.collectAsState()
    val categories by vm.categories.collectAsState()
    val form = vm.form
    var showDatePicker by remember { mutableStateOf(false) }

    LaunchedEffect(vm.finished) { if (vm.finished) onDone() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (vm.editing) "Edit transaction" else "New transaction") },
                navigationIcon = {
                    IconButton(onClick = onDone) {
                        Icon(Icons.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (vm.editing) {
                        IconButton(onClick = vm::deleteExisting) {
                            Icon(Icons.Filled.Delete, contentDescription = "Delete")
                        }
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            SectionTitle("What kind")
            ChipRow(
                options = TxKind.entries.filter { it != TxKind.ADJUSTMENT },
                selected = form.kind,
                labelOf = { it.label() },
                onSelect = { kind -> vm.update { it.copy(kind = kind) } },
            )

            OutlinedTextField(
                value = form.amountText,
                onValueChange = { text -> vm.update { it.copy(amountText = text) } },
                label = { Text("Amount (₹)") },
                singleLine = true,
                isError = vm.error != null,
                supportingText = vm.error?.let { message -> { Text(message) } },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
            )

            SectionTitle(if (form.kind == TxKind.MOVE) "From account" else "Account")
            if (accounts.isEmpty()) {
                Text(
                    "No accounts yet — add one on the Accounts tab first.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            ChipRow(
                options = accounts,
                selected = accounts.firstOrNull { it.id == form.accountId },
                labelOf = { "${it.name} · ${it.type.label()}" },
                onSelect = { account -> vm.update { it.copy(accountId = account.id) } },
            )

            when (form.kind) {
                TxKind.SPENDING -> {
                    SectionTitle("Group")
                    ChipRow(
                        options = CategoryGroup.entries,
                        selected = form.categoryGroup,
                        labelOf = { it.label() },
                        onSelect = { group ->
                            vm.update { it.copy(categoryGroup = group, categoryId = null) }
                        },
                    )
                    val inGroup = categories.filter { it.group == form.categoryGroup }
                    if (inGroup.isNotEmpty()) {
                        SectionTitle("Category")
                        ChipRow(
                            options = inGroup,
                            selected = inGroup.firstOrNull { it.id == form.categoryId },
                            labelOf = { it.name },
                            onSelect = { category -> vm.update { it.copy(categoryId = category.id) } },
                        )
                    }
                }

                TxKind.MOVE -> {
                    SectionTitle("Move kind")
                    ChipRow(
                        options = MoveKind.entries,
                        selected = form.moveKind,
                        labelOf = { it.label() },
                        onSelect = { move -> vm.update { it.copy(moveKind = move) } },
                    )
                    SectionTitle("To account")
                    ChipRow(
                        options = accounts.filter { it.id != form.accountId },
                        selected = accounts.firstOrNull { it.id == form.counterAccountId },
                        labelOf = { "${it.name} · ${it.type.label()}" },
                        onSelect = { account -> vm.update { it.copy(counterAccountId = account.id) } },
                    )
                }

                TxKind.MONEY_IN -> {
                    SectionTitle("Money in")
                    ChipRow(
                        options = IncomeKind.entries,
                        selected = form.incomeKind,
                        labelOf = { it.label() },
                        onSelect = { income -> vm.update { it.copy(incomeKind = income) } },
                    )
                }

                TxKind.PASS_THROUGH -> {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Money came back to me", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                "Off = I paid for someone. Either way this never counts as my spending.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = form.repaid,
                            onCheckedChange = { repaid -> vm.update { it.copy(repaid = repaid) } },
                        )
                    }
                }

                TxKind.ADJUSTMENT -> Unit
            }

            SectionTitle("When")
            OutlinedButton(
                onClick = { showDatePicker = true },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(formatDate(form.occurredAt))
            }

            OutlinedTextField(
                value = form.counterparty,
                onValueChange = { text -> vm.update { it.copy(counterparty = text) } },
                label = { Text("Who / where (optional)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
            )

            if (form.counterparty.isNotBlank() &&
                (form.kind == TxKind.SPENDING || form.kind == TxKind.MONEY_IN || form.kind == TxKind.PASS_THROUGH)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Remember for \"${form.counterparty.trim()}\"",
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        Text(
                            "Auto-categorize future SMS from this payee without asking.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = form.rememberMerchant,
                        onCheckedChange = { checked -> vm.update { it.copy(rememberMerchant = checked) } },
                    )
                }
            }

            OutlinedTextField(
                value = form.note,
                onValueChange = { text -> vm.update { it.copy(note = text) } },
                label = { Text("Note (optional)") },
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            )

            Button(
                onClick = vm::save,
                modifier = Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 32.dp),
            ) {
                Text(if (vm.editing) "Save changes" else "Add transaction")
            }
        }
    }

    if (showDatePicker) {
        val state = rememberDatePickerState(initialSelectedDateMillis = utcMidnightOf(form.occurredAt))
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { picked ->
                        vm.update { it.copy(occurredAt = withPickedDate(it.occurredAt, picked)) }
                    }
                    showDatePicker = false
                }) { Text("OK") }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) { Text("Cancel") }
            },
        ) {
            DatePicker(state = state)
        }
    }
}

/** Horizontally scrolling single-choice chips — fewer moving parts than a dropdown. */
@Composable
private fun <T> ChipRow(
    options: List<T>,
    selected: T?,
    labelOf: (T) -> String,
    onSelect: (T) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEach { option ->
            FilterChip(
                selected = option == selected,
                onClick = { onSelect(option) },
                label = { Text(labelOf(option)) },
            )
        }
    }
}
