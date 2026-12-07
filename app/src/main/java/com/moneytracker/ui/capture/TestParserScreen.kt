package com.moneytracker.ui.capture

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.moneytracker.data.local.ParserRuleEntity
import com.moneytracker.domain.Money
import com.moneytracker.domain.sms.ParsedSms
import com.moneytracker.domain.sms.SmsParser
import com.moneytracker.ui.common.LabelValue
import com.moneytracker.ui.common.SectionTitle
import com.moneytracker.ui.common.container
import kotlinx.coroutines.launch

/** Paste a real SMS, see exactly what the app reads out of it, and save a rule for that sender. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TestParserScreen(
    initialSender: String,
    initialBody: String,
    onBack: () -> Unit,
) {
    val appContainer = container()
    val scope = rememberCoroutineScope()
    val rules by appContainer.capture.rules.collectAsState(initial = emptyList())

    var sender by remember { mutableStateOf(initialSender) }
    var body by remember { mutableStateOf(initialBody) }
    var parsed by remember { mutableStateOf<ParsedSms?>(null) }
    var verdict by remember { mutableStateOf<String?>(null) }
    var regex by remember { mutableStateOf("") }
    var label by remember { mutableStateOf("") }
    var saved by remember { mutableStateOf<String?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Test parser") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = sender,
                onValueChange = { sender = it },
                label = { Text("Sender id (e.g. VM-HDFCBK)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = body,
                onValueChange = { body = it },
                label = { Text("Paste the SMS") },
                minLines = 4,
                modifier = Modifier.fillMaxWidth(),
            )
            Button(
                onClick = {
                    scope.launch {
                        val active = appContainer.capture.activeRules()
                        val result = SmsParser.parse(sender.ifBlank { "TEST" }, body, active)
                        parsed = result
                        verdict = when {
                            result != null -> "Matched: ${result.ruleLabel}"
                            SmsParser.looksFinancial(body) ->
                                "No rule matched. This looks financial, so it would go to Needs review — never dropped."
                            else -> "No rule matched, and it does not look financial, so it would be ignored."
                        }
                        regex = active.firstOrNull { it.label == result?.ruleLabel }?.regex ?: regex
                        if (label.isBlank()) label = "Rule for ${sender.ifBlank { "this sender" }}"
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Test") }

            verdict?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }

            parsed?.let { result ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        LabelValue("Amount", Money.format(result.amountMinor), emphasis = true)
                        LabelValue("Direction", result.direction.name)
                        LabelValue("Account hint", result.accountHint ?: "—")
                        LabelValue("Counterparty", result.counterparty ?: "—")
                        LabelValue("UPI reference", result.upiRef ?: "—")
                        LabelValue(
                            "Available balance",
                            result.availableBalanceMinor?.let { Money.format(it) } ?: "—",
                        )
                    }
                }
            }

            SectionTitle("Save a rule for this sender")
            Text(
                "A rule is a regex with named groups. amount is required; dir, hint, party, ref and " +
                    "bal are optional and filled in generically when missing.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedTextField(
                value = label,
                onValueChange = { label = it },
                label = { Text("Rule name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = regex,
                onValueChange = { regex = it },
                label = { Text("Regex") },
                minLines = 2,
                modifier = Modifier.fillMaxWidth(),
            )
            Button(
                onClick = {
                    val test = runCatching { Regex(regex) }
                    if (regex.isBlank() || test.isFailure) {
                        saved = "That regex does not compile — fix it before saving."
                        return@Button
                    }
                    if (!regex.contains("?<amount>")) {
                        saved = "A rule must capture an (?<amount>…) group."
                        return@Button
                    }
                    scope.launch {
                        appContainer.capture.saveRule(
                            ParserRuleEntity(
                                label = label.ifBlank { "Custom rule" },
                                sender = sender.ifBlank { null },
                                regex = regex,
                                priority = 5,
                                builtIn = false,
                            ),
                        )
                        saved = "Saved. It will be tried before the built-in patterns."
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Save rule") }
            saved?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }

            SectionTitle("Rules in use")
            rules.forEach { rule ->
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f).padding(vertical = 6.dp)) {
                        Text(
                            "${rule.label}${if (rule.builtIn) " (built-in)" else ""}",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Text(
                            "${rule.sender ?: "any sender"} · priority ${rule.priority}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    TextButton(onClick = { scope.launch { appContainer.capture.deleteRule(rule) } }) {
                        Text("Delete")
                    }
                }
            }
            Text("", modifier = Modifier.padding(bottom = 24.dp))
        }
    }
}
