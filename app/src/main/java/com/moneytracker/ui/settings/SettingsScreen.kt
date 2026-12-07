package com.moneytracker.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.moneytracker.ui.common.container
import kotlinx.coroutines.flow.first

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onPermissions: () -> Unit,
    onNeedsReview: () -> Unit,
    onTestParser: () -> Unit,
    onMerchantRules: () -> Unit,
    onPlan: () -> Unit,
    onBackup: () -> Unit,
) {
    val appContainer = container()
    val reviewCount by produceState(initialValue = 0) {
        appContainer.capture.openReviewCount.collect { value = it }
    }
    val uncategorised by appContainer.transactions.needsCategoryCount.collectAsState(initial = 0)

    Scaffold(topBar = { TopAppBar(title = { Text("Settings") }) }) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState()),
        ) {
            SettingsRow(
                title = "Plan",
                subtitle = "Salary, daily budgets by day type, fun per month, bills, planned moves",
                onClick = onPlan,
            )
            SettingsRow(
                title = "Capture & permissions",
                subtitle = "SMS senders, notification access, catch-up scan",
                onClick = onPermissions,
            )
            SettingsRow(
                title = "Needs review",
                subtitle = if (reviewCount == 0) {
                    "Nothing waiting"
                } else {
                    "$reviewCount message(s) looked financial but could not be read"
                },
                onClick = onNeedsReview,
            )
            SettingsRow(
                title = "Test parser",
                subtitle = "Paste a bank SMS, see what the app reads, save a rule",
                onClick = onTestParser,
            )
            SettingsRow(
                title = "Auto-categorize rules",
                subtitle = "Learned merchants that file themselves without asking",
                onClick = onMerchantRules,
            )
            SettingsRow(
                title = "Backup & restore",
                subtitle = "Daily JSON + CSV export to a folder you pick, or restore",
                onClick = onBackup,
            )
            if (uncategorised > 0) {
                Text(
                    "$uncategorised captured payment(s) still need a category — see Activity.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp),
                )
            }
        }
    }
}

@Composable
private fun SettingsRow(title: String, subtitle: String, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        Text(
            subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    HorizontalDivider()
}
