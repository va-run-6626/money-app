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
import com.moneytracker.domain.Money
import com.moneytracker.domain.model.isSpendable
import com.moneytracker.ui.common.container
import com.moneytracker.ui.common.factoryOf
import com.moneytracker.ui.design.Caption
import com.moneytracker.ui.design.LocalMoney
import com.moneytracker.ui.design.LocalMoneyType
import com.moneytracker.ui.design.MoneyScreen
import com.moneytracker.ui.design.PickRow
import com.moneytracker.ui.design.PrimaryButton
import com.moneytracker.ui.design.QuietButton
import com.moneytracker.ui.design.Rule
import com.moneytracker.ui.design.gutter

/**
 * Adding or changing a SIP: what goes in each month and when, how many months were planned
 * and paid, and, for one that was running before the app, what has gone in and what it is worth.
 */
@Composable
fun SipEditorScreen(sipId: Long?, onBack: () -> Unit, onSaved: (Long) -> Unit, onDeleted: () -> Unit) {
    val appContainer = container()
    val viewModel: SipEditorViewModel = viewModel(
        key = "sip-edit-${sipId ?: "new"}",
        factory = factoryOf { SipEditorViewModel(appContainer, sipId) },
    )
    val form by viewModel.form.collectAsStateWithLifecycle()
    val loaded by viewModel.loaded.collectAsStateWithLifecycle()
    val accounts by viewModel.accounts.collectAsStateWithLifecycle()
    val taken by viewModel.otherNames.collectAsStateWithLifecycle()
    val palette = LocalMoney.current
    val type = LocalMoneyType.current
    val implied = viewModel.impliedInvestedMinor(form)

    MoneyScreen(washAtX = 0.18f) {
        Column(Modifier.imePadding().verticalScroll(rememberScrollState())) {
            BackBar(
                back = if (sipId == null) "Trackers" else "SIP",
                title = if (sipId == null) "New SIP" else "Edit SIP",
                onBack = onBack,
            )

            Caption("The SIP", Modifier.gutter().padding(top = 24.dp, bottom = 4.dp))
            InputRow("Name", "the fund, or what you call it", form.name, "SIP name", "Index fund", numeric = false) { v ->
                viewModel.update { it.copy(name = v.take(40)) }
            }
            InputRow("Every month", "what you said you would put in", form.monthly, "Monthly amount", "₹0", grouped = true) { v ->
                viewModel.update { it.copy(monthly = v.filter { c -> c.isDigit() }.take(9)) }
            }
            Stepper(
                label = "It goes in on the",
                value = ordinalDay(form.onDay),
                description = "SIP day",
                onLess = { viewModel.update { it.copy(onDay = (it.onDay - 1).coerceAtLeast(1)) } },
                onMore = { viewModel.update { it.copy(onDay = (it.onDay + 1).coerceAtMost(31)) } },
            )
            Stepper(
                label = "Months planned",
                value = form.monthsPlanned.toString(),
                description = "Months planned",
                onLess = {
                    viewModel.update { it.copy(monthsPlanned = (it.monthsPlanned - 1).coerceAtLeast(maxOf(1, it.monthsPaid))) }
                },
                onMore = { viewModel.update { it.copy(monthsPlanned = (it.monthsPlanned + 1).coerceAtMost(600)) } },
            )

            Spacer(Modifier.height(10.dp))
            Rule()
            Caption("Where it stands", Modifier.gutter().padding(top = 16.dp, bottom = 4.dp))
            Stepper(
                label = "Months paid so far",
                value = "${form.monthsPaid} of ${form.monthsPlanned}",
                description = "Months paid",
                onLess = { viewModel.update { it.copy(monthsPaid = (it.monthsPaid - 1).coerceAtLeast(0)) } },
                onMore = { viewModel.update { it.copy(monthsPaid = (it.monthsPaid + 1).coerceAtMost(it.monthsPlanned)) } },
            )
            InputRow(
                "Put in so far",
                if (implied > 0) "leave empty for ${Money.format(implied)}" else "what has gone in",
                form.invested,
                "Amount put in so far",
                "₹0",
                grouped = true,
            ) { v -> viewModel.update { it.copy(invested = v.filter { c -> c.isDigit() }.take(10)) } }
            InputRow("Worth today", "as the fund shows it, if you know", form.worth, "Value today", "₹0", grouped = true) { v ->
                viewModel.update { it.copy(worth = v.filter { c -> c.isDigit() }.take(10)) }
            }

            val payable = accounts.filter { it.type.isSpendable }
            if (payable.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Rule()
                Caption("It goes out of", Modifier.gutter().padding(top = 16.dp, bottom = 4.dp))
                payable.forEachIndexed { index, account ->
                    PickRow(
                        title = account.name,
                        selected = form.fromAccountId == account.id || (form.fromAccountId == null && index == 0),
                        onClick = { viewModel.update { it.copy(fromAccountId = account.id) } },
                        divider = index > 0,
                    )
                }
            }

            Spacer(Modifier.height(24.dp))
            val ready = viewModel.canSave(form, taken)
            val nameTaken = form.name.trim().ifEmpty { "SIP" }.lowercase() in taken
            PrimaryButton(
                if (sipId == null) "Save the SIP" else "Save the changes",
                onClick = { viewModel.save(onSaved) },
                enabled = ready && loaded,
                modifier = Modifier.gutter(),
            )
            if (!ready) {
                Text(
                    if (nameTaken) "Another SIP already has that name." else "Fill in what goes in each month to save it.",
                    style = type.caption,
                    color = palette.faint,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().gutter().padding(top = 8.dp),
                )
            }
            if (sipId != null) {
                QuietButton(
                    "Remove this SIP. Its value leaves net worth, and what went in stays in activity",
                    onClick = { viewModel.delete(onDeleted) },
                    modifier = Modifier.gutter(),
                )
            }
            Spacer(Modifier.height(40.dp))
        }
    }
}
