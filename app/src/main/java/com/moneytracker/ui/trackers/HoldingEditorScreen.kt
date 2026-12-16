package com.moneytracker.ui.trackers

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.moneytracker.ui.common.container
import com.moneytracker.ui.common.factoryOf
import com.moneytracker.ui.design.Caption
import com.moneytracker.ui.design.LocalMoney
import com.moneytracker.ui.design.LocalMoneyType
import com.moneytracker.ui.design.MoneyScreen
import com.moneytracker.ui.design.PrimaryButton
import com.moneytracker.ui.design.QuietButton
import com.moneytracker.ui.design.Rule
import com.moneytracker.ui.design.gutter

/** Copying a passbook in: the balance, and this year's split the way the passbook shows it. */
@Composable
fun HoldingEditorScreen(holdingId: Long?, onBack: () -> Unit, onSaved: (Long) -> Unit, onDeleted: () -> Unit) {
    val appContainer = container()
    val viewModel: HoldingEditorViewModel = viewModel(
        key = "holding-edit-${holdingId ?: "new"}",
        factory = factoryOf { HoldingEditorViewModel(appContainer, holdingId) },
    )
    val form by viewModel.form.collectAsStateWithLifecycle()
    val loaded by viewModel.loaded.collectAsStateWithLifecycle()
    val palette = LocalMoney.current
    val type = LocalMoneyType.current

    MoneyScreen(washAtX = 0.18f) {
        Column(Modifier.imePadding().verticalScroll(rememberScrollState())) {
            BackBar(
                back = if (holdingId == null) "Trackers" else form.name.ifBlank { "EPF" },
                title = if (holdingId == null) "Add your EPF" else "Update the balance",
                onBack = onBack,
            )

            Caption("From the passbook", Modifier.gutter().padding(top = 24.dp, bottom = 4.dp))
            InputRow("Name", "EPF, or PPF, or what you call it", form.name, "Passbook name", "EPF", numeric = false) { v ->
                viewModel.update { it.copy(name = v.take(30)) }
            }
            InputRow("Balance", "the total the passbook shows", form.balance, "Passbook balance", "₹0", grouped = true) { v ->
                viewModel.update { it.copy(balance = v.filter { c -> c.isDigit() }.take(10)) }
            }

            Spacer(Modifier.height(10.dp))
            Rule()
            Caption("Added this year, April to March", Modifier.gutter().padding(top = 16.dp, bottom = 4.dp))
            InputRow("Your share", "from your salary", form.yourShare, "Your share this year", "₹0", grouped = true) { v ->
                viewModel.update { it.copy(yourShare = v.filter { c -> c.isDigit() }.take(9)) }
            }
            InputRow("What they put in", "your employer’s share", form.theirShare, "Employer share this year", "₹0", grouped = true) { v ->
                viewModel.update { it.copy(theirShare = v.filter { c -> c.isDigit() }.take(9)) }
            }
            InputRow("Interest credited", "once a year, when it comes", form.interest, "Interest this year", "₹0", grouped = true) { v ->
                viewModel.update { it.copy(interest = v.filter { c -> c.isDigit() }.take(9)) }
            }

            Spacer(Modifier.height(24.dp))
            val ready = viewModel.canSave(form)
            PrimaryButton(
                "Save the balance",
                onClick = { viewModel.save(onSaved) },
                enabled = ready && loaded,
                modifier = Modifier.gutter(),
            )
            if (!ready) {
                Text(
                    "Type in the balance to save it.",
                    style = type.caption,
                    color = palette.faint,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().gutter().padding(top = 8.dp),
                )
            }
            if (holdingId != null) {
                QuietButton("Remove this balance", onClick = { viewModel.delete(onDeleted) }, modifier = Modifier.gutter())
            }
            Spacer(Modifier.height(40.dp))
        }
    }
}
