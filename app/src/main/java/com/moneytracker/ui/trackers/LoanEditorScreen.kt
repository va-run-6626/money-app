package com.moneytracker.ui.trackers

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.moneytracker.domain.Money
import com.moneytracker.domain.model.isSpendable
import com.moneytracker.ui.common.container
import com.moneytracker.ui.design.AmountGrouping
import com.moneytracker.ui.common.factoryOf
import com.moneytracker.ui.design.Caption
import com.moneytracker.ui.design.LocalMoney
import com.moneytracker.ui.design.LocalMoneyType
import com.moneytracker.ui.design.MoneyScreen
import com.moneytracker.ui.design.PickRow
import com.moneytracker.ui.design.PrimaryButton
import com.moneytracker.ui.design.QuietButton
import com.moneytracker.ui.design.Rule
import com.moneytracker.ui.design.SerifInput
import com.moneytracker.ui.design.gutter

/**
 * Adding or changing a loan: the four facts on the sanction letter, the EMI day, and how many
 * EMIs have already gone. The EMI can be left empty, and the bank's formula fills it in.
 */
@Composable
fun LoanEditorScreen(loanId: Long?, onBack: () -> Unit, onSaved: (Long) -> Unit, onDeleted: () -> Unit) {
    val appContainer = container()
    val viewModel: LoanEditorViewModel = viewModel(
        key = "loan-edit-${loanId ?: "new"}",
        factory = factoryOf { LoanEditorViewModel(appContainer, loanId) },
    )
    val form by viewModel.form.collectAsStateWithLifecycle()
    val accounts by viewModel.accounts.collectAsStateWithLifecycle()
    val palette = LocalMoney.current
    val type = LocalMoneyType.current
    val quoted = viewModel.quotedEmiMinor(form)
    val months = form.months.toIntOrNull() ?: 0

    MoneyScreen(washAtX = 0.18f) {
        Column(Modifier.imePadding().verticalScroll(rememberScrollState())) {
            BackBar(
                back = if (loanId == null) "Trackers" else "Loan",
                title = if (loanId == null) "New loan" else "Edit loan",
                onBack = onBack,
            )

            Caption("The loan", Modifier.gutter().padding(top = 24.dp, bottom = 4.dp))
            InputRow("Name", "what you call it", form.name, "Loan name", "Bike loan", numeric = false) { v ->
                viewModel.update { it.copy(name = v) }
            }
            InputRow("Borrowed", "the amount on the sanction letter", form.borrowed, "Amount borrowed", "₹0", grouped = true) { v ->
                viewModel.update { it.copy(borrowed = v.filter { c -> c.isDigit() }) }
            }
            InputRow("Rate", "% a year", form.rate, "Interest rate", "0%") { v ->
                viewModel.update { it.copy(rate = v.filter { c -> c.isDigit() || c == '.' }) }
            }
            InputRow("Term", "months, from first EMI to last", form.months, "Term in months", "0") { v ->
                viewModel.update { it.copy(months = v.filter { c -> c.isDigit() }.take(3)) }
            }
            InputRow(
                "EMI",
                quoted?.let { "leave empty for ${Money.format(it)}" } ?: "as the bank states it",
                form.emi,
                "EMI amount",
                "₹0",
                grouped = true,
            ) { v -> viewModel.update { it.copy(emi = v.filter { c -> c.isDigit() }) } }

            Spacer(Modifier.height(10.dp))
            Rule()
            Caption("Where it stands", Modifier.gutter().padding(top = 16.dp, bottom = 4.dp))
            Stepper(
                label = "EMI leaves on the",
                value = ordinalDay(form.emiDay),
                description = "EMI day",
                onLess = { viewModel.update { it.copy(emiDay = (it.emiDay - 1).coerceAtLeast(1)) } },
                onMore = { viewModel.update { it.copy(emiDay = (it.emiDay + 1).coerceAtMost(31)) } },
            )
            Stepper(
                label = "EMIs paid so far",
                value = if (months > 0) "${form.paymentsMade} of $months" else form.paymentsMade.toString(),
                description = "EMIs paid",
                onLess = { viewModel.update { it.copy(paymentsMade = (it.paymentsMade - 1).coerceAtLeast(0)) } },
                onMore = {
                    viewModel.update {
                        val cap = it.months.toIntOrNull()?.takeIf { m -> m > 0 } ?: 600
                        it.copy(paymentsMade = (it.paymentsMade + 1).coerceAtMost(cap))
                    }
                },
            )

            val payable = accounts.filter { it.type.isSpendable }
            if (payable.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Rule()
                Caption("It leaves from", Modifier.gutter().padding(top = 16.dp, bottom = 4.dp))
                payable.forEachIndexed { index, account ->
                    PickRow(
                        title = account.name,
                        selected = form.fromAccountId == account.id ||
                            (form.fromAccountId == null && index == 0),
                        onClick = { viewModel.update { it.copy(fromAccountId = account.id) } },
                        divider = index > 0,
                    )
                }
            }

            Spacer(Modifier.height(24.dp))
            val ready = (Money.parse(form.borrowed) ?: 0) > 0 && form.rate.toDoubleOrNull() != null && months > 0
            PrimaryButton(
                if (loanId == null) "Save the loan" else "Save the changes",
                onClick = { viewModel.save(onSaved) },
                enabled = ready,
                modifier = Modifier.gutter(),
            )
            if (!ready) {
                Text(
                    "Fill in the amount, the rate and the term to save it.",
                    style = type.caption,
                    color = palette.faint,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().gutter().padding(top = 8.dp),
                )
            }
            if (loanId != null) {
                QuietButton("Remove this loan", onClick = { viewModel.delete(onDeleted) }, modifier = Modifier.gutter())
            }
            Spacer(Modifier.height(40.dp))
        }
    }
}

@Composable
internal fun InputRow(
    label: String,
    note: String,
    value: String,
    description: String,
    placeholder: String,
    numeric: Boolean = true,
    grouped: Boolean = false,
    onChange: (String) -> Unit,
) {
    val palette = LocalMoney.current
    val type = LocalMoneyType.current
    Column {
        Rule(faint = true)
        Row(
            Modifier.fillMaxWidth().gutter().padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(label, style = type.row, color = palette.ink)
                Text(note, style = type.footnote, color = palette.faint)
            }
            SerifInput(
                value = value,
                onValueChange = onChange,
                modifier = Modifier.width(150.dp).semantics { contentDescription = description },
                placeholder = placeholder,
                prefix = null,
                style = type.amount.copy(color = palette.ink, textAlign = TextAlign.End),
                numeric = numeric,
                fill = true,
                visualTransformation = if (grouped) AmountGrouping() else androidx.compose.ui.text.input.VisualTransformation.None,
            )
        }
    }
}

@Composable
internal fun Stepper(label: String, value: String, description: String, onLess: () -> Unit, onMore: () -> Unit) {
    val palette = LocalMoney.current
    val type = LocalMoneyType.current
    Column {
        Rule(faint = true)
        Row(
            Modifier.fillMaxWidth().gutter().padding(vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, style = type.secondary, color = palette.dim, modifier = Modifier.weight(1f))
            Step("−", "Fewer: $description", onLess)
            Text(value, style = type.row, color = palette.ink, textAlign = TextAlign.Center, modifier = Modifier.width(80.dp))
            Step("+", "More: $description", onMore)
        }
    }
}

@Composable
private fun Step(glyph: String, description: String, onClick: () -> Unit) {
    val palette = LocalMoney.current
    Box(
        Modifier
            .size(30.dp)
            .border(1.dp, palette.outline, CircleShape)
            .clickable(onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Text(glyph, style = LocalMoneyType.current.row, color = palette.muted)
    }
}
