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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.moneytracker.domain.Money
import com.moneytracker.domain.track.Lending
import com.moneytracker.ui.common.container
import com.moneytracker.ui.common.factoryOf
import com.moneytracker.ui.design.Caption
import com.moneytracker.ui.design.FieldRow
import com.moneytracker.ui.design.LocalMoney
import com.moneytracker.ui.design.LocalMoneyType
import com.moneytracker.ui.design.MoneyScreen
import com.moneytracker.ui.design.PickRow
import com.moneytracker.ui.design.PrimaryButton
import com.moneytracker.ui.design.QuietButton
import com.moneytracker.ui.design.Rule
import com.moneytracker.ui.design.gutter

/**
 * Adding money lent or borrowed, or changing one: who, what for, how much, and which account
 * it moved through. On an existing one, money coming back is logged here a part at a time.
 */
@Composable
fun LendingEditorScreen(lendingId: Long?, onBack: () -> Unit, onDone: () -> Unit) {
    val appContainer = container()
    val viewModel: LendingEditorViewModel = viewModel(
        key = "lending-edit-${lendingId ?: "new"}",
        factory = factoryOf { LendingEditorViewModel(appContainer, lendingId) },
    )
    val state by viewModel.state.collectAsStateWithLifecycle()
    // Several things can close this screen at once (a save, a settle, the lending leaving the
    // open list); leave only once so the screen behind it stays.
    var left by remember { mutableStateOf(false) }
    val leave: () -> Unit = { if (!left) { left = true; onDone() } }
    // A lending that was settled or removed elsewhere is no longer open: leave rather than show it as new.
    LaunchedEffect(state.loaded, state.existing == null) {
        if (lendingId != null && state.loaded && state.existing == null) leave()
    }
    val form = state.form
    val palette = LocalMoney.current
    val type = LocalMoneyType.current
    val existing = state.existing

    MoneyScreen(washAtX = 0.18f) {
        Column(Modifier.imePadding().verticalScroll(rememberScrollState())) {
            BackBar(back = "Lending", title = if (lendingId == null) "New lending" else "Lending", onBack = onBack)

            if (existing == null) {
                Caption("Which way", Modifier.gutter().padding(top = 24.dp, bottom = 4.dp))
                PickRow(
                    title = "They owe me",
                    sub = "I lent it, or paid for them",
                    selected = form.theyOwe,
                    onClick = { viewModel.update { it.copy(theyOwe = true) } },
                    divider = false,
                )
                PickRow(
                    title = "I owe them",
                    sub = "they lent it, or paid for me",
                    selected = !form.theyOwe,
                    onClick = { viewModel.update { it.copy(theyOwe = false) } },
                )
                Spacer(Modifier.height(10.dp))
                Rule()
            }

            Caption("The details", Modifier.gutter().padding(top = 16.dp, bottom = 4.dp))
            InputRow("Who", "a name, or what it was for", form.person, "Person", "Name", numeric = false) { v ->
                viewModel.update { it.copy(person = v.take(40)) }
            }
            InputRow("What for", "optional", form.what, "What it was for", "Train ticket", numeric = false) { v ->
                viewModel.update { it.copy(what = v.take(60)) }
            }
            InputRow("Amount", "the whole amount owed", form.amount, "Amount owed", "₹0", grouped = true) { v ->
                viewModel.update { it.copy(amount = v.filter { c -> c.isDigit() }.take(9)) }
            }

            if (existing == null && state.accounts.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Rule()
                Caption(if (form.theyOwe) "It left from" else "It came into", Modifier.gutter().padding(top = 16.dp, bottom = 4.dp))
                state.accounts.forEachIndexed { index, account ->
                    PickRow(
                        title = account.name,
                        selected = !form.alreadyLogged && form.accountId == account.id,
                        onClick = { viewModel.update { it.copy(accountId = account.id, alreadyLogged = false) } },
                        divider = index > 0,
                    )
                }
                PickRow(
                    title = "It's already in my activity",
                    sub = "change that payment to Paid for someone else, so it isn't counted as spending",
                    selected = form.alreadyLogged,
                    onClick = { viewModel.update { it.copy(alreadyLogged = true) } },
                )
            }

            if (existing != null && state.standing != null) {
                val standing = state.standing!!
                Spacer(Modifier.height(10.dp))
                Rule()
                Caption(if (existing.theyOwe) "Coming back" else "Paying back", Modifier.gutter().padding(top = 16.dp, bottom = 4.dp))
                FieldRow(if (existing.theyOwe) "Came back so far" else "Paid back so far", Money.format(standing.backMinor), divider = false)
                FieldRow("Still out", Money.format(standing.outstandingMinor))
                InputRow(
                    if (existing.theyOwe) "Some came back" else "I paid some back",
                    "logged as money ${if (existing.theyOwe) "in" else "out"}, never as income or spending",
                    form.cameBack,
                    "Amount back",
                    "₹0",
                    grouped = true,
                ) { v -> viewModel.update { it.copy(cameBack = v.filter { c -> c.isDigit() }.take(9)) } }
                Spacer(Modifier.height(12.dp))
                PrimaryButton(
                    if (existing.theyOwe) "Log what came back" else "Log what I paid",
                    onClick = { viewModel.logCameBack(leave) },
                    enabled = (Money.parse(form.cameBack) ?: 0) > 0,
                    modifier = Modifier.gutter(),
                )
                QuietButton(
                    if (existing.theyOwe) "All of it came back" else "I paid all of it back",
                    onClick = { viewModel.settle(leave) },
                    modifier = Modifier.gutter(),
                )
                Text(
                    Lending.progress(standing, { Money.format(it) }, existing.theyOwe),
                    style = type.caption,
                    color = palette.faint,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().gutter(),
                )
            }

            Spacer(Modifier.height(24.dp))
            val ready = viewModel.canSave(form)
            PrimaryButton(
                if (existing == null) "Save it" else "Save the changes",
                onClick = { viewModel.save(leave) },
                enabled = ready,
                modifier = Modifier.gutter(),
            )
            if (!ready && existing == null) {
                Text(
                    "Add who it is with and how much to save it.",
                    style = type.caption,
                    color = palette.faint,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().gutter().padding(top = 8.dp),
                )
            }
            if (existing != null) {
                QuietButton(
                    "Remove it, and the payments it logged",
                    onClick = { viewModel.delete(leave) },
                    modifier = Modifier.gutter(),
                )
            }
            Spacer(Modifier.height(40.dp))
        }
    }
}
