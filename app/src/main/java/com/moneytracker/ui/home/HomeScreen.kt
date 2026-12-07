package com.moneytracker.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.moneytracker.data.local.AccountEntity
import com.moneytracker.domain.GroupFigures
import com.moneytracker.domain.Money
import com.moneytracker.domain.PaydayStatus
import com.moneytracker.domain.SalaryChecklistItem
import com.moneytracker.domain.model.AccountType
import com.moneytracker.ui.common.container
import com.moneytracker.ui.common.factoryOf
import com.moneytracker.ui.common.formatMonth
import com.moneytracker.ui.common.label
import com.moneytracker.ui.theme.LocalFinanceColors
import com.moneytracker.ui.theme.tabular
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onUncategorised: () -> Unit,
    onSetUp: () -> Unit,
    onAdd: () -> Unit,
) {
    val appContainer = container()
    val vm: HomeViewModel = viewModel(factory = factoryOf { HomeViewModel(appContainer) })
    val state by vm.state.collectAsStateWithLifecycle()
    val finance = LocalFinanceColors.current
    val report = state.report

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Money", fontWeight = FontWeight.SemiBold)
                        report?.let {
                            Text(
                                "${formatMonth(it.month)} · Day ${it.throughDay}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = onAdd) {
                Icon(Icons.Filled.Add, contentDescription = "Add transaction")
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!state.hasAccounts || !state.hasPlan) {
                AlertBanner(
                    title = "Finish setting up",
                    body = buildString {
                        if (!state.hasAccounts) append("Add your accounts and link their SMS senders. ")
                        if (!state.hasPlan) append("Set your salary rhythm, daily budgets, and fun pot.")
                    },
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    accentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(horizontal = 16.dp).clickable(onClick = onSetUp),
                )
            }

            if (state.uncategorised > 0) {
                AlertBanner(
                    title = "${state.uncategorised} payment(s) need a category",
                    body = "Tap to review in Activity and teach auto-rules.",
                    containerColor = finance.warningContainer,
                    accentColor = finance.warning,
                    modifier = Modifier.padding(horizontal = 16.dp).clickable(onClick = onUncategorised),
                )
            }

            state.projectedSpendBeforeSalary?.let { projected ->
                if (projected < 0) {
                    AlertBanner(
                        title = "Spend short by ${Money.format(-projected)} before salary",
                        body = "Projected conservatively against your latest payday. Size the gap before transferring.",
                        containerColor = finance.negativeContainer,
                        accentColor = finance.negative,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }
            }

            state.cardLimitAlerts.forEach { alert ->
                AlertBanner(
                    title = "${alert.accountName} at ${Money.format(alert.owedMinor)} / ${Money.format(alert.limitMinor)}",
                    body = "Card owed has reached or exceeded your set limit.",
                    containerColor = finance.negativeContainer,
                    accentColor = finance.negative,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }

            if (state.balances.isNotEmpty()) {
                Text(
                    "Accounts",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(state.balances, key = { it.first.id }) { (account, balance) ->
                        AccountTile(account = account, balanceMinor = balance)
                    }
                }
            }

            if (state.salaryChecklist.isNotEmpty()) {
                SalaryChecklistCard(
                    items = state.salaryChecklist,
                    onLog = vm::logChecklistMove,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }

            if (report != null) {
                MonthlyPulseCard(
                    report = report,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }

            state.paydayStatus?.let { payday ->
                PaydayCard(
                    status = payday,
                    projectedSpend = state.projectedSpendBeforeSalary,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }

            Spacer(modifier = Modifier.height(72.dp))
        }
    }
}

@Composable
private fun AlertBanner(
    title: String,
    body: String,
    containerColor: Color,
    accentColor: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = containerColor,
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                title,
                style = MaterialTheme.typography.titleSmall.tabular(),
                color = accentColor,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                body,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun AccountTile(account: AccountEntity, balanceMinor: Long) {
    val finance = LocalFinanceColors.current
    val isCard = account.type == AccountType.CARD
    val limit = account.creditLimitMinor?.takeIf { it > 0 }

    Card(
        modifier = Modifier.width(172.dp),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = finance.cardSurface),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    account.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                ) {
                    Text(
                        account.type.label(),
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
            Text(
                Money.format(balanceMinor),
                style = MaterialTheme.typography.titleLarge.tabular(),
                fontWeight = FontWeight.Bold,
                color = when {
                    isCard && limit != null && balanceMinor >= limit -> finance.negative
                    !isCard && balanceMinor < 0 -> finance.negative
                    else -> MaterialTheme.colorScheme.onSurface
                },
            )
            if (isCard && limit != null) {
                val ratio = (balanceMinor.toFloat() / limit.toFloat()).coerceIn(0f, 1f)
                ProgressTrack(
                    ratio = ratio,
                    fillColor = if (balanceMinor >= limit) finance.negative else finance.warning,
                )
                Text(
                    "owed · cap ${Money.format(limit)}",
                    style = MaterialTheme.typography.labelSmall.tabular(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Text(
                    if (isCard) "owed" else "expected",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun MonthlyPulseCard(
    report: com.moneytracker.domain.MonthReport,
    modifier: Modifier = Modifier,
) {
    val finance = LocalFinanceColors.current
    val over = report.total.drift > 0

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = finance.cardSurface),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(
                        "Spent to day ${report.throughDay}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        Money.format(report.total.actual),
                        style = MaterialTheme.typography.headlineSmall.tabular(),
                        fontWeight = FontWeight.Bold,
                    )
                }
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (over) finance.negativeContainer else finance.positiveContainer,
                ) {
                    Text(
                        "${Money.formatSigned(report.total.drift)} vs plan",
                        style = MaterialTheme.typography.labelMedium.tabular(),
                        fontWeight = FontWeight.SemiBold,
                        color = if (over) finance.negative else finance.positive,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
            }

            GroupBar("Daily", report.daily)
            GroupBar("Fun", report.fun_)
            GroupBar("Bills", report.bills)
            GroupBar("One-off", report.oneOff)

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("Fun left (carries over)", style = MaterialTheme.typography.bodySmall)
                    Text(
                        Money.formatSigned(report.funState.left),
                        style = MaterialTheme.typography.bodySmall.tabular(),
                        fontWeight = FontWeight.SemiBold,
                        color = if (report.funState.left < 0) finance.negative else finance.positive,
                    )
                }
            }
        }
    }
}

@Composable
private fun GroupBar(label: String, figures: GroupFigures) {
    val finance = LocalFinanceColors.current
    val over = figures.drift > 0
    val ratio = when {
        figures.plan > 0 -> (figures.actual.toFloat() / figures.plan.toFloat()).coerceIn(0f, 1f)
        figures.actual > 0 -> 1f
        else -> 0f
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(
                "${Money.format(figures.actual)} / ${Money.format(figures.plan)}",
                style = MaterialTheme.typography.bodySmall.tabular(),
                color = if (over) finance.negative else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        ProgressTrack(
            ratio = ratio,
            fillColor = if (over) finance.negative else finance.positive,
        )
    }
}

@Composable
private fun ProgressTrack(ratio: Float, fillColor: Color) {
    val finance = LocalFinanceColors.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(6.dp)
            .clip(RoundedCornerShape(3.dp))
            .background(finance.trackBg),
    ) {
        if (ratio > 0f) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(ratio.coerceIn(0.02f, 1f))
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(fillColor),
            )
        }
    }
}

@Composable
private fun SalaryChecklistCard(
    items: List<SalaryChecklistItem>,
    onLog: (SalaryChecklistItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    val finance = LocalFinanceColors.current
    val doneCount = items.count { it.completed }
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = finance.cardSurface),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Salary day checklist", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(
                    "$doneCount / ${items.size} done",
                    style = MaterialTheme.typography.labelMedium.tabular(),
                    color = if (doneCount == items.size) finance.positive else finance.warning,
                )
            }
            items.forEach { item ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(item.label, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            Money.format(item.amountMinor),
                            style = MaterialTheme.typography.bodySmall.tabular(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (item.completed) {
                        Icon(
                            Icons.Filled.Check,
                            contentDescription = "Done",
                            tint = finance.positive,
                        )
                    } else if (item.fromAccountId != null && item.toAccountId != null && item.amountMinor > 0) {
                        FilledTonalButton(onClick = { onLog(item) }) {
                            Text("Log")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PaydayCard(
    status: PaydayStatus,
    projectedSpend: Long?,
    modifier: Modifier = Modifier,
) {
    val finance = LocalFinanceColors.current
    val fmt = DateTimeFormatter.ofPattern("d MMM")
    val headline = when (status) {
        is PaydayStatus.Arrived -> "Salary arrived ${status.onDate.format(fmt)}"
        is PaydayStatus.InWindow ->
            "In salary window (${status.windowStart.format(fmt)} – ${status.windowEnd.format(fmt)})"
        is PaydayStatus.FixedCountdown -> when (status.daysRemaining) {
            0 -> "Salary lands today"
            1 -> "1 day to salary (${status.nextDate.format(fmt)})"
            else -> "${status.daysRemaining} days to salary (${status.nextDate.format(fmt)})"
        }
        is PaydayStatus.WindowCountdown ->
            "Salary in ${status.minDays}–${status.maxDays} days (${status.windowStart.format(fmt)} – ${status.windowEnd.format(fmt)})"
    }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = finance.cardSurface),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(headline, style = MaterialTheme.typography.titleSmall.tabular(), fontWeight = FontWeight.SemiBold)
            projectedSpend?.let { proj ->
                val color = if (proj < 0) finance.negative else finance.positive
                Text(
                    "Projected Spend before salary: ${Money.format(proj)}",
                    style = MaterialTheme.typography.bodySmall.tabular(),
                    color = color,
                )
            }
        }
    }
}
