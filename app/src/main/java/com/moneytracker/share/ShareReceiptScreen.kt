package com.moneytracker.share

import android.net.Uri
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.moneytracker.BuildConfig
import com.moneytracker.capture.IngestResult
import com.moneytracker.data.local.AccountEntity
import com.moneytracker.domain.Money
import com.moneytracker.domain.MoneyClock
import com.moneytracker.domain.model.AccountType
import com.moneytracker.domain.model.Direction
import com.moneytracker.domain.receipt.OcrSnapshot
import com.moneytracker.domain.receipt.ReceiptReader
import com.moneytracker.domain.receipt.ReceiptReading
import com.moneytracker.ui.common.LabelValue
import com.moneytracker.ui.common.SectionTitle
import com.moneytracker.ui.common.container
import com.moneytracker.ui.common.label
import kotlinx.coroutines.launch

private sealed interface ShareState {
    data object Reading : ShareState
    data object Editing : ShareState
    data class Saved(val amountMinor: Long) : ShareState
    data class AlreadyHave(val txId: Long) : ShareState
    data class FilledIn(val txId: Long) : ShareState
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShareReceiptScreen(sharedText: String, sharedImage: Uri?, onClose: () -> Unit) {
    val appContainer = container()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val accounts by produceState(initialValue = emptyList<AccountEntity>()) {
        value = appContainer.accounts.activeNow()
    }

    var snapshot by remember { mutableStateOf<OcrSnapshot?>(null) }
    var reading by remember { mutableStateOf<ReceiptReading?>(null) }
    var state by remember { mutableStateOf<ShareState>(ShareState.Reading) }

    var amount by remember { mutableStateOf("") }
    var payee by remember { mutableStateOf("") }
    var inflow by remember { mutableStateOf(false) }
    var accountId by remember { mutableStateOf<Long?>(null) }
    var fixtureNote by remember { mutableStateOf<String?>(null) }
    var working by remember { mutableStateOf(false) }

    LaunchedEffect(sharedText, sharedImage) {
        val read = when {
            sharedImage != null -> ReceiptOcr.read(context, sharedImage)
            sharedText.isNotBlank() -> OcrSnapshot(
                listOf(
                    com.moneytracker.domain.receipt.OcrLine(sharedText, 0f, 0f, 1f, 1f),
                ),
            )
            else -> OcrSnapshot(emptyList())
        }
        snapshot = read
        val result = ReceiptReader.read(read, appContainer.capture.activeRules())
        reading = result
        amount = result.amountMinor?.let { Money.format(it, withSymbol = false).replace(",", "") }.orEmpty()
        payee = result.payee.orEmpty()
        inflow = result.direction == Direction.CREDIT
        state = ShareState.Editing
    }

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
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            when (val current = state) {
                ShareState.Reading -> Text(
                    "Reading the receipt…",
                    modifier = Modifier.padding(top = 24.dp),
                    style = MaterialTheme.typography.bodyLarge,
                )

                is ShareState.Saved -> Outcome(
                    title = "Captured",
                    body = "${Money.format(current.amountMinor)} added.",
                    onClose = onClose,
                )

                is ShareState.AlreadyHave -> Outcome(
                    title = "Already recorded",
                    body = "This payment is already in the app. Nothing was added twice.",
                    onClose = onClose,
                )

                is ShareState.FilledIn -> Outcome(
                    title = "Filled in what you typed",
                    body = "You had already recorded this one, so the receipt's details were " +
                        "added to it rather than a second row.",
                    onClose = onClose,
                )

                ShareState.Editing -> {
                    val result = reading
                    val missing = result?.missing.orEmpty()

                    result?.let {
                        Text(
                            if (it.templateId == ReceiptReading.GENERIC) {
                                "Read as a plain receipt"
                            } else {
                                "Read as a ${it.appLabel} receipt"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }

                    if (result != null && missing.contains("amount")) {
                        Card(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.errorContainer,
                            ),
                        ) {
                            Text(
                                "No amount in this picture. Share the part of the receipt that " +
                                    "shows the ₹ figure, or type it below.",
                                modifier = Modifier.padding(16.dp),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }

                    OutlinedTextField(
                        value = amount,
                        onValueChange = { amount = it },
                        label = { Text("Amount (₹)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    )

                    result?.alternativeAmountMinor?.let { other ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            FilterChip(
                                selected = false,
                                onClick = {
                                    amount = Money.format(other, withSymbol = false).replace(",", "")
                                },
                                label = { Text("or ${Money.format(other)}") },
                            )
                        }
                        Text(
                            "The ₹ sign is easily misread as a digit, so this receipt could say " +
                                "either amount. Check it against the receipt.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FilterChip(
                            selected = !inflow,
                            onClick = { inflow = false },
                            label = { Text("I paid") },
                        )
                        FilterChip(
                            selected = inflow,
                            onClick = { inflow = true },
                            label = { Text("I received") },
                        )
                    }

                    OutlinedTextField(
                        value = payee,
                        onValueChange = { payee = it },
                        label = { Text("Who / where") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    )

                    result?.reference?.let { LabelValue("Reference", it) }

                    SectionTitle("Which account paid")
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

                    Button(
                        enabled = !working && accountId != null,
                        onClick = {
                            val minor = Money.parse(amount)
                            val account = accountId
                            if (minor == null || minor <= 0 || account == null) return@Button
                            working = true
                            scope.launch {
                                val outcome = appContainer.paymentIngest.saveReceipt(
                                    amountMinor = minor,
                                    inflow = inflow,
                                    payee = payee.trim().ifEmpty { null },
                                    reference = result?.reference,
                                    accountId = account,
                                    occurredAt = result?.occurredAt ?: MoneyClock.now(),
                                    sourceLabel = "receipt",
                                )
                                state = when (outcome) {
                                    is IngestResult.Captured -> ShareState.Saved(outcome.amountMinor)
                                    is IngestResult.Duplicate -> ShareState.AlreadyHave(outcome.existingId)
                                    is IngestResult.MergedIntoManual -> ShareState.FilledIn(outcome.txId)
                                    else -> ShareState.Editing
                                }
                                working = false
                            }
                        },
                        modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                    ) { Text(if (working) "Adding…" else "Add payment") }

                    OutlinedButton(
                        onClick = onClose,
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    ) { Text("Cancel") }

                    if (BuildConfig.DEBUG) {
                        TextButton(
                            onClick = {
                                scope.launch {
                                    fixtureNote = snapshot?.let {
                                        ReceiptFixtures.save(context, it)
                                    } ?: "nothing to save"
                                }
                            },
                            modifier = Modifier.padding(top = 16.dp),
                        ) { Text("Save this reading for tuning") }
                        fixtureNote?.let {
                            Text(it, style = MaterialTheme.typography.labelSmall)
                        }
                        Text(
                            "Recognised: " + (snapshot?.lines?.size ?: 0) + " lines",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 32.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Outcome(title: String, body: String, onClose: () -> Unit) {
    SectionTitle(title)
    Text(body, style = MaterialTheme.typography.bodyMedium)
    Button(
        onClick = onClose,
        modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
    ) { Text("Done") }
}
