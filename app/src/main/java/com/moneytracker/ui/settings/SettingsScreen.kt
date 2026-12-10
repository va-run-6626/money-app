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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.moneytracker.ui.common.container
import kotlinx.coroutines.flow.first

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onPermissions: () -> Unit,
    onMerchantRules: () -> Unit,
    onPlan: () -> Unit,
    onBackup: () -> Unit,
    onHelp: () -> Unit,
) {
    val appContainer = container()
    val reviewCount by produceState(initialValue = 0) {
        appContainer.capture.openReviewCount.collect { value = it }
    }
    val uncategorised by appContainer.transactions.needsCategoryCount.collectAsState(initial = 0)
    val scope = rememberCoroutineScope()
    var confirmWipe by remember { mutableStateOf(false) }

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
                title = "Auto-categorize rules",
                subtitle = "Learned merchants that file themselves without asking",
                onClick = onMerchantRules,
            )
            SettingsRow(
                title = "Backup & restore",
                subtitle = "Daily JSON + CSV export to a folder you pick, or restore",
                onClick = onBackup,
            )
            SettingsRow(
                title = "How this works",
                subtitle = "What the app expects of you, and what it does on its own",
                onClick = onHelp,
            )
            SettingsRow(
                title = "Start fresh",
                subtitle = "Delete every account, payment, plan and tracker on this phone",
                onClick = { confirmWipe = true },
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

    if (confirmWipe) {
        AlertDialog(
            onDismissRequest = { confirmWipe = false },
            title = { Text("Delete everything?") },
            text = {
                Text(
                    "Every account, payment, plan and tracker on this phone goes. It cannot be " +
                        "undone, and the app starts again at the first setup screen. If you want " +
                        "a copy, back up first.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmWipe = false
                    scope.launch { appContainer.backup.startFresh() }
                }) { Text("Delete everything") }
            },
            dismissButton = {
                TextButton(onClick = { confirmWipe = false }) { Text("Keep it") }
            },
        )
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
