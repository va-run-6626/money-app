package com.moneytracker.share

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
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
import androidx.compose.ui.unit.dp
import com.moneytracker.data.local.AccountEntity
import com.moneytracker.domain.Money
import com.moneytracker.domain.MoneyClock
import com.moneytracker.domain.model.AccountType
import com.moneytracker.domain.sms.ParsedSms
import com.moneytracker.domain.sms.SmsParser
import com.moneytracker.sms.IngestResult
import com.moneytracker.sms.Notifier
import com.moneytracker.ui.MainActivity
import com.moneytracker.ui.common.LabelValue
import com.moneytracker.ui.common.SectionTitle
import com.moneytracker.ui.common.container
import com.moneytracker.ui.common.label
import com.moneytracker.ui.theme.MoneyTheme
import kotlinx.coroutines.launch

/**
 * Capture a payment the app never saw, by sharing the payment app's own receipt into it.
 *
 * This is the channel that needs no permission at all: Slice, GPay and PhonePe can all share a
 * receipt as text, and that text goes through the same parser, dedupe and merchant rules as a bank
 * SMS — so sharing a receipt for a payment the bank already texted about will not double count it.
 */
class ShareCaptureActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        val shared = extractText(intent)
        setContent {
            MoneyTheme {
                ShareCaptureScreen(
                    sharedText = shared,
                    onClose = { finish() },
                    onOpenTransaction = { id ->
                        startActivity(
                            Intent(this, MainActivity::class.java)
                                .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                                .putExtra(Notifier.EXTRA_TX_ID, id),
                        )
                        finish()
                    },
                )
            }
        }
    }

    private fun extractText(intent: Intent?): String {
        if (intent == null) return ""
        val parts = listOfNotNull(
            intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString(),
            intent.getStringExtra(Intent.EXTRA_TEXT),
            intent.getStringExtra(Intent.EXTRA_SUBJECT),
        )
        return parts.distinct().joinToString(" · ").trim()
    }
}

private sealed interface ShareState {
    data object Editing : ShareState
    data class Saved(val txId: Long, val amountMinor: Long) : ShareState
    data class AlreadyHave(val txId: Long) : ShareState
    data object Unreadable : ShareState
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ShareCaptureScreen(
    sharedText: String,
    onClose: () -> Unit,
    onOpenTransaction: (Long) -> Unit,
) {
    val appContainer = container()
    val scope = rememberCoroutineScope()

    val accounts by produceState(initialValue = emptyList<AccountEntity>()) {
        value = appContainer.accounts.activeNow()
    }
    val preview by produceState<ParsedSms?>(initialValue = null, sharedText) {
        value = SmsParser.parse("share", sharedText, appContainer.capture.activeRules())
    }
    var accountId by remember { mutableStateOf<Long?>(null) }
    var state by remember { mutableStateOf<ShareState>(ShareState.Editing) }
    var working by remember { mutableStateOf(false) }

    LaunchedEffect(accounts) {
        if (accountId == null) {
            accountId = (accounts.firstOrNull { it.type == AccountType.SPEND } ?: accounts.firstOrNull())?.id
        }
    }

    Scaffold(topBar = { TopAppBar(title = { Text("Add from receipt") }) }) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
        ) {
            when (val current = state) {
                is ShareState.Saved -> {
                    SectionTitle("Captured")
                    Text(
                        "${Money.format(current.amountMinor)} added. Tell it what the payment was " +
                            "for, or leave it in the uncategorised list for later.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Button(
                        onClick = { onOpenTransaction(current.txId) },
                        modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                    ) { Text("Categorise now") }
                    OutlinedButton(
                        onClick = onClose,
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    ) { Text("Done") }
                }

                is ShareState.AlreadyHave -> {
                    SectionTitle("Already captured")
                    Text(
                        "This payment is already in the app — the bank's SMS or the app's own " +
                            "notification got there first. Nothing was added twice.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Button(
                        onClick = { onOpenTransaction(current.txId) },
                        modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                    ) { Text("Open it") }
                    OutlinedButton(
                        onClick = onClose,
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    ) { Text("Done") }
                }

                ShareState.Unreadable -> {
                    SectionTitle("No amount found")
                    Text(
                        "Nothing in that text looked like an amount, so nothing was added. " +
                            "Add it by hand, or share the receipt itself rather than a link.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    OutlinedButton(
                        onClick = onClose,
                        modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                    ) { Text("Close") }
                }

                ShareState.Editing -> {
                    val parsed = preview
                    Card(modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            if (parsed == null) {
                                Text(
                                    "No amount found in the shared text yet.",
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                            } else {
                                LabelValue("Amount", Money.format(parsed.amountMinor), emphasis = true)
                                LabelValue("Direction", parsed.direction.name)
                                LabelValue("Payee", parsed.counterparty ?: "—")
                                LabelValue("Reference", parsed.upiRef ?: "—")
                            }
                        }
                    }

                    SectionTitle("Which account paid")
                    if (accounts.isEmpty()) {
                        Text(
                            "No accounts yet — add one on the Accounts tab first.",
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

                    SectionTitle("Shared text")
                    Text(
                        sharedText.ifBlank { "(nothing was shared)" },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    Button(
                        enabled = !working && accountId != null && sharedText.isNotBlank(),
                        onClick = {
                            working = true
                            scope.launch {
                                val result = appContainer.smsIngest.handleShared(
                                    text = sharedText,
                                    sharedAt = MoneyClock.now(),
                                    accountId = accountId!!,
                                )
                                state = when (result) {
                                    is IngestResult.Captured ->
                                        ShareState.Saved(result.txId, result.amountMinor)
                                    is IngestResult.Duplicate -> ShareState.AlreadyHave(result.existingId)
                                    else -> ShareState.Unreadable
                                }
                                working = false
                            }
                        },
                        modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                    ) { Text(if (working) "Adding…" else "Add payment") }

                    OutlinedButton(
                        onClick = onClose,
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 24.dp),
                    ) { Text("Cancel") }
                }
            }
        }
    }
}
