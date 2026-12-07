package com.moneytracker.ui.accounts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.moneytracker.domain.Money
import com.moneytracker.domain.model.AccountType
import com.moneytracker.ui.common.EmptyNote
import com.moneytracker.ui.common.LabelValue
import com.moneytracker.ui.common.container
import com.moneytracker.ui.common.factoryOf
import com.moneytracker.ui.common.label

/**
 * The 11:15 pm check: type what the bank app says, see the difference against what this app
 * expects, and either accept it as an adjustment or go and fix the entries.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReconcileScreen(onBack: () -> Unit) {
    val appContainer = container()
    val vm: AccountsViewModel = viewModel(factory = factoryOf { AccountsViewModel(appContainer) })
    val accounts by vm.accounts.collectAsState()
    val balances by vm.balances.collectAsState()
    val typed = remember { mutableStateMapOf<Long, String>() }
    val notes by vm.reconcileNotes.collectAsState()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Nightly reconcile") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
    ) { padding ->
        if (accounts.isEmpty()) {
            EmptyNote("Add an account first.", Modifier.padding(padding))
            return@Scaffold
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                "Type each real balance from your bank app. Nothing is written until you accept a " +
                    "difference.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp),
            )

            accounts.filter { !it.archived }.forEach { account ->
                val expected = balances[account.id] ?: account.openingMinor
                val entered = typed[account.id].orEmpty()
                val actual = Money.parse(entered)
                val diff = actual?.minus(expected)

                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            "${account.name} · ${account.type.label()}",
                            style = MaterialTheme.typography.titleSmall,
                        )
                        LabelValue(
                            if (account.type == AccountType.CARD) "Expected owed" else "Expected",
                            Money.format(expected),
                        )
                        OutlinedTextField(
                            value = entered,
                            onValueChange = { typed[account.id] = it },
                            label = {
                                Text(
                                    if (account.type == AccountType.CARD) {
                                        "Actual owed from the bank app"
                                    } else {
                                        "Actual balance from the bank app"
                                    },
                                )
                            },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        )
                        if (diff != null) {
                            LabelValue("Difference", Money.formatSigned(diff), emphasis = true)
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Button(
                                    onClick = {
                                        vm.reconcile(account.id, expected, actual)
                                        typed[account.id] = ""
                                    },
                                ) {
                                    Text(if (diff == 0L) "Record match" else "Accept as adjustment")
                                }
                            }
                            if (diff != 0L) {
                                Text(
                                    "Accepting writes an adjustment of ${Money.formatSigned(diff)} " +
                                        "so the app agrees with your bank. Fixing the entries " +
                                        "instead is always the better answer when you know what is wrong.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(top = 4.dp),
                                )
                            }
                        }
                    }
                }
            }

            if (notes.isNotEmpty()) {
                Text("Recent checks", style = MaterialTheme.typography.titleMedium)
                notes.take(10).forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
            }
            Text("", modifier = Modifier.padding(bottom = 24.dp))
        }
    }
}
