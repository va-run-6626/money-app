package com.moneytracker.ui.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.moneytracker.domain.Money
import com.moneytracker.domain.model.AccountType
import com.moneytracker.ui.common.LabelValue
import com.moneytracker.ui.common.container
import com.moneytracker.ui.common.factoryOf
import com.moneytracker.ui.common.label

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(onUncategorised: () -> Unit, onSetUp: () -> Unit) {
    val appContainer = container()
    val vm: HomeViewModel = viewModel(factory = factoryOf { HomeViewModel(appContainer) })
    val state by vm.state.collectAsStateWithLifecycle()
    val report = state.report

    Scaffold(topBar = { TopAppBar(title = { Text("Money") }) }) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
        ) {
            if (!state.hasAccounts || !state.hasPlan) {
                Card(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp).clickable(onClick = onSetUp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    ),
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text("Finish setting up", style = MaterialTheme.typography.titleSmall)
                        Text(
                            buildString {
                                if (!state.hasAccounts) append("Add your accounts and link their SMS senders. ")
                                if (!state.hasPlan) append("Set the plan: salary, daily budgets, fun and bills.")
                            },
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }

            if (state.uncategorised > 0) {
                Card(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)
                        .clickable(onClick = onUncategorised),
                ) {
                    Text(
                        "${state.uncategorised} payment(s) need a category",
                        modifier = Modifier.padding(16.dp),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
            }

            if (report != null) {
                Card(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            "This month, to day ${report.throughDay}",
                            style = MaterialTheme.typography.titleSmall,
                        )
                        LabelValue("Daily", Money.formatSigned(report.daily.drift))
                        LabelValue("Fun", Money.formatSigned(report.fun_.drift))
                        LabelValue("Bills", Money.formatSigned(report.bills.drift))
                        LabelValue("One-off", Money.formatSigned(report.oneOff.drift))
                        LabelValue("Total drift", Money.formatSigned(report.total.drift), emphasis = true)
                        Text(
                            "Plus is over plan. Fun left: ${Money.formatSigned(report.funState.left)}.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                }
            }

            if (state.balances.isNotEmpty()) {
                Card(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text("Expected balances", style = MaterialTheme.typography.titleSmall)
                        state.balances.forEach { (account, balance) ->
                            LabelValue(
                                "${account.name} · ${account.type.label()}",
                                if (account.type == AccountType.CARD) {
                                    "${Money.format(balance)} owed"
                                } else {
                                    Money.format(balance)
                                },
                            )
                        }
                    }
                }
            }

            state.daysToSalary?.let { days ->
                Card(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp, horizontal = 0.dp)) {
                    Text(
                        when (days) {
                            0 -> "Salary lands today"
                            1 -> "1 day to salary"
                            else -> "$days days to salary"
                        },
                        modifier = Modifier.padding(16.dp),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
            }
            Text("", modifier = Modifier.padding(bottom = 24.dp))
        }
    }
}
