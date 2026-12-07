package com.moneytracker.ui.month

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.moneytracker.domain.GroupFigures
import com.moneytracker.domain.Money
import com.moneytracker.ui.common.LabelValue
import com.moneytracker.ui.common.container
import com.moneytracker.ui.common.factoryOf
import com.moneytracker.ui.common.formatMonth
import com.moneytracker.ui.theme.LocalFinanceColors
import com.moneytracker.ui.theme.tabular

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MonthScreen() {
    val appContainer = container()
    val vm: MonthViewModel = viewModel(factory = factoryOf { MonthViewModel(appContainer) })
    val state by vm.state.collectAsStateWithLifecycle()
    val finance = LocalFinanceColors.current
    val report = state.report

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(formatMonth(state.month), fontWeight = FontWeight.SemiBold) },
                navigationIcon = { TextButton(onClick = vm::previousMonth) { Text("‹") } },
                actions = { TextButton(onClick = vm::nextMonth) { Text("›") } },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (report == null) {
                Text("Loading…", modifier = Modifier.padding(16.dp))
                return@Column
            }

            if (state.isCurrentMonth) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = state.toDate,
                        onClick = { vm.setToDate(true) },
                        label = { Text("To date (day ${report.throughDay})") },
                    )
                    FilterChip(
                        selected = !state.toDate,
                        onClick = { vm.setToDate(false) },
                        label = { Text("Whole month") },
                    )
                }
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = finance.cardSurface),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    HeaderRow()
                    HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
                    FigureRow("Daily", report.daily)
                    FigureRow("Fun", report.fun_)
                    FigureRow("Bills", report.bills)
                    FigureRow("One-off", report.oneOff)
                    HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
                    FigureRow("Total", report.total, emphasis = true)
                }
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = finance.cardSurface),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Fun pot", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    LabelValue("Carried in from last month", Money.formatSigned(report.funState.carryIn))
                    LabelValue("This month", Money.format(report.funState.perMonth))
                    LabelValue("Available", Money.format(report.funState.available), emphasis = true)
                    LabelValue("Spent", Money.format(report.funState.actual))
                    LabelValue("Left", Money.formatSigned(report.funState.left), emphasis = true)
                    Text(
                        "What is left rolls into next month; an overspend carries as a negative " +
                            "and reduces it.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = finance.cardSurface),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Pass-through", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    LabelValue("Paid for others", Money.format(report.passThroughOut))
                    LabelValue("Paid back to me", Money.format(report.passThroughIn))
                    LabelValue(
                        "Still owed to me",
                        Money.format(report.passThroughOut - report.passThroughIn),
                        emphasis = true,
                    )
                    Text(
                        "Never counted as your own spending.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
            Text("", modifier = Modifier.padding(bottom = 24.dp))
        }
    }
}

@Composable
private fun HeaderRow() {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text("", modifier = Modifier.weight(1.1f))
        Cell("Plan", style = MaterialTheme.typography.labelMedium)
        Cell("Actual", style = MaterialTheme.typography.labelMedium)
        Cell("Drift", style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun FigureRow(label: String, figures: GroupFigures, emphasis: Boolean = false) {
    val finance = LocalFinanceColors.current
    val style = (if (emphasis) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium).tabular()
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, modifier = Modifier.weight(1.1f), style = style)
        Cell(Money.format(figures.plan), style = style)
        Cell(Money.format(figures.actual), style = style)
        Cell(
            Money.formatSigned(figures.drift),
            style = style,
            color = if (figures.drift > 0) finance.negative else finance.positive,
        )
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.Cell(
    text: String,
    style: androidx.compose.ui.text.TextStyle = MaterialTheme.typography.bodyMedium,
    color: androidx.compose.ui.graphics.Color = androidx.compose.ui.graphics.Color.Unspecified,
) {
    Text(
        text,
        modifier = Modifier.weight(1f),
        style = style.tabular(),
        color = color,
        textAlign = TextAlign.End,
    )
}
