package com.moneytracker.ui.onboarding

import android.app.Activity
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.moneytracker.domain.Money
import com.moneytracker.domain.model.isSpendable
import com.moneytracker.ui.design.AmountGrouping
import com.moneytracker.ui.design.Caption
import com.moneytracker.ui.design.LocalMoney
import com.moneytracker.ui.design.LocalMoneyType
import com.moneytracker.ui.design.OutlineButton
import com.moneytracker.ui.design.PickRow
import com.moneytracker.ui.design.PrimaryButton
import com.moneytracker.ui.design.QuietButton
import com.moneytracker.ui.design.Rule
import com.moneytracker.ui.design.SerifInput
import com.moneytracker.ui.design.MoneySwitch
import com.moneytracker.ui.design.TextTabs
import com.moneytracker.ui.design.gutter

/* ----------------------------------------------------------------- 1. sign in */

@Composable
internal fun SignInStep(state: SetupState, viewModel: OnboardingViewModel, activity: Activity?) {
    val palette = LocalMoney.current
    val type = LocalMoneyType.current
    StepScaffold(
        step = STEP_SIGN_IN,
        caption = "Step one of six",
        question = "Let us set this up\nonce, properly.",
        blurb = "Six questions, one to a screen. Two minutes. After that the app mostly leaves " +
            "you alone and waits for your payments.",
        content = {
            Spacer(Modifier.height(34.dp))
            OutlineButton(
                label = if (state.signingIn) "Opening Google…" else "Continue with Google",
                onClick = { activity?.let(viewModel::signInWithGoogle) },
                modifier = Modifier.gutter(),
                leading = {
                    Box(
                        Modifier.size(20.dp).border(1.dp, palette.outline, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("G", style = type.footnote, color = palette.ink)
                    }
                },
            )
            Spacer(Modifier.height(11.dp))
            Text(
                state.signInNote ?: "for your name and picture, nothing else",
                style = type.footnote,
                color = if (state.signInNote != null) palette.accentQuiet else palette.faint,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().gutter(),
            )

            Spacer(Modifier.height(26.dp))
            Row(Modifier.gutter(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f).height(1.dp).background(palette.hairline))
                Caption("or", Modifier.padding(horizontal = 14.dp))
                Box(Modifier.weight(1f).height(1.dp).background(palette.hairline))
            }

            Spacer(Modifier.height(24.dp))
            Caption("Just tell me your name", Modifier.gutter())
            Spacer(Modifier.height(12.dp))
            Column(Modifier.gutter()) {
                SerifInput(
                    value = state.name,
                    onValueChange = viewModel::setName,
                    placeholder = "Your name",
                    fill = true,
                    prefix = null,
                    style = type.sectionQuestion,
                    numeric = false,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(11.dp))
                Box(Modifier.fillMaxWidth().height(1.dp).background(palette.ink.copy(alpha = 0.14f)))
            }
        },
        footer = {
            Rule()
            Spacer(Modifier.height(16.dp))
            Text(
                "Signing in is the only thing this app ever sends. Your ledger is a file on this " +
                    "phone — no server, no sync, no analytics.",
                style = type.footnote,
                color = palette.dim,
            )
            Spacer(Modifier.height(18.dp))
            PrimaryButton("Continue", viewModel::next, enabled = state.canContinue)
        },
    )
}

/* ---------------------------------------------------------------- 2. accounts */

@Composable
internal fun AccountsStep(state: SetupState, viewModel: OnboardingViewModel) {
    val palette = LocalMoney.current
    val type = LocalMoneyType.current
    val kinds = AccountKind.entries
    StepScaffold(
        step = STEP_ACCOUNTS,
        caption = "Step two of six",
        question = "Where does your\nmoney actually sit?",
        blurb = "Name each one the way you think of it, not the way the bank writes it. " +
            "You can add more later.",
        content = {
            Spacer(Modifier.height(22.dp))
            state.accounts.forEachIndexed { index, account ->
                if (index > 0) Rule(faint = true)
                Row(
                    Modifier.fillMaxWidth().gutter().padding(vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(account.name, style = type.row, color = palette.ink)
                        Text(
                            account.kind.label.lowercase() +
                                if (account.kind == AccountKind.DEPOSIT) " · not spendable" else "",
                            style = type.footnote,
                            color = palette.faint,
                        )
                    }
                    Text(
                        "Remove",
                        style = type.footnote,
                        color = palette.dim,
                        modifier = Modifier.clickable { viewModel.removeAccount(account.key) },
                    )
                }
            }

            if (state.accounts.isNotEmpty()) Spacer(Modifier.height(8.dp))
            Rule()
            Spacer(Modifier.height(17.dp))

            Column(Modifier.gutter()) {
                SerifInput(
                    value = state.draftName,
                    onValueChange = viewModel::setDraftName,
                    placeholder = "What do you call it?",
                    fill = true,
                    prefix = null,
                    style = type.row,
                    numeric = false,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(11.dp))
                Box(Modifier.fillMaxWidth().height(1.dp).background(palette.ink.copy(alpha = 0.14f)))
                Spacer(Modifier.height(14.dp))
                TextTabs(
                    labels = kinds.map { it.label },
                    selected = kinds.indexOf(state.draftKind),
                    onSelect = { viewModel.setDraftKind(kinds[it]) },
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    when (state.draftKind) {
                        AccountKind.BANK -> "A bank account. One of these will be your hub."
                        AccountKind.WALLET -> "A wallet or a neobank you spend out of."
                        AccountKind.CASH -> "Cash in hand. You count this one yourself."
                        AccountKind.DEPOSIT ->
                            "Deposits count towards what you own, never towards what you can spend."
                    },
                    style = type.footnote,
                    color = palette.faint,
                )
                Spacer(Modifier.height(18.dp))
                Text(
                    "+  Add" + if (state.draftName.isBlank()) "" else " ${state.draftName.trim()}",
                    style = type.secondary,
                    color = if (state.draftName.isBlank()) palette.faint else palette.accent,
                    modifier = Modifier.clickable(enabled = state.draftName.isNotBlank()) {
                        viewModel.addDraftAccount()
                    },
                )
            }
        },
        footer = {
            PrimaryButton(
                label = when (state.accounts.size) {
                    0 -> "Add at least one account"
                    1 -> "Continue with one account"
                    else -> "Continue with ${state.accounts.size} accounts"
                },
                onClick = viewModel::next,
                enabled = state.canContinue,
            )
            QuietButton("A credit card comes later — skip it here", viewModel::next)
        },
    )
}

/* ------------------------------------------------------------------- 3. roles */

@Composable
internal fun RolesStep(state: SetupState, viewModel: OnboardingViewModel) {
    val palette = LocalMoney.current
    val type = LocalMoneyType.current
    val spendable = state.accounts.filter { it.kind.canHoldRole || it.kind == AccountKind.CASH }
    StepScaffold(
        step = STEP_ROLES,
        caption = "Step three of six",
        question = "Which one does your\nsalary land in?",
        blurb = "That one becomes the hub. The app watches it around the first so it knows a " +
            "new month has really started.",
        content = {
            Spacer(Modifier.height(20.dp))
            state.roleCandidates.forEachIndexed { index, account ->
                PickRow(
                    title = account.name,
                    selected = account.key == state.hubKey,
                    onClick = { viewModel.chooseHub(account.key) },
                    divider = index > 0,
                    trailing = if (account.key == state.hubKey) {
                        { Caption("Hub", color = palette.accentQuiet) }
                    } else {
                        null
                    },
                )
            }

            Spacer(Modifier.height(22.dp))
            Rule()
            Spacer(Modifier.height(20.dp))
            Text(
                "And which do you\nspend from, day to day?",
                style = type.sectionQuestion,
                color = palette.ink,
                modifier = Modifier.gutter(),
            )
            Spacer(Modifier.height(10.dp))
            Text(
                "Pick as many as you like — quick add offers these first.",
                style = type.secondary,
                color = palette.dim,
                modifier = Modifier.gutter(),
            )
            Spacer(Modifier.height(16.dp))

            spendable.forEachIndexed { index, account ->
                PickRow(
                    title = account.name,
                    selected = account.key in state.spendKeys,
                    onClick = { viewModel.toggleSpend(account.key) },
                    sub = if (account.key == state.hubKey) "the hub can be a spend account too" else null,
                    divider = index > 0,
                )
            }
            state.accounts.filter { it.kind == AccountKind.DEPOSIT }.forEach { account ->
                PickRow(
                    title = account.name,
                    selected = false,
                    onClick = {},
                    sub = "a deposit cannot be a spend account",
                    enabled = false,
                )
            }
        },
        footer = { PrimaryButton("Continue", viewModel::next, enabled = state.canContinue) },
    )
}

/* -------------------------------------------------------------------- 4. card */

@Composable
internal fun CardStep(state: SetupState, viewModel: OnboardingViewModel) {
    val palette = LocalMoney.current
    val type = LocalMoneyType.current
    StepScaffold(
        step = STEP_CARD,
        caption = "Step four of six",
        question = "Do you have a\ncredit card?",
        blurb = "Its balance is the one figure in this app that means money you owe, not money " +
            "you have. Worth getting right.",
        content = {
            Spacer(Modifier.height(20.dp))
            PickRow(
                title = "Yes, one",
                selected = state.hasCard == true,
                onClick = { viewModel.setHasCard(true) },
                divider = false,
            )
            PickRow(
                title = "No, none at all",
                selected = state.hasCard == false,
                onClick = { viewModel.setHasCard(false) },
            )

            if (state.hasCard == true) {
                Spacer(Modifier.height(20.dp))
                Rule()
                Spacer(Modifier.height(18.dp))
                Caption("Its details", Modifier.gutter())
                Spacer(Modifier.height(14.dp))

                Column(Modifier.gutter()) {
                    SerifInput(
                        value = state.card.name,
                        onValueChange = { value -> viewModel.editCard { it.copy(name = value) } },
                        placeholder = "What you call it",
                    fill = true,
                        prefix = null,
                        style = type.row,
                        numeric = false,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(10.dp))
                    Box(Modifier.fillMaxWidth().height(1.dp).background(palette.ink.copy(alpha = 0.14f)))

                    Spacer(Modifier.height(20.dp))
                    Caption("Limit")
                    Spacer(Modifier.height(8.dp))
                    SerifInput(
                        value = state.card.limit,
                        onValueChange = { value -> viewModel.editCard { it.copy(limit = value) } },
                        placeholder = "30,000",
                    fill = true,
                    )
                    Spacer(Modifier.height(10.dp))
                    Box(Modifier.fillMaxWidth().height(1.dp).background(palette.ink.copy(alpha = 0.14f)))
                }

                Spacer(Modifier.height(22.dp))
                DayStepper(
                    label = "Statement is cut on",
                    day = state.card.statementDay,
                    onChange = { day -> viewModel.editCard { it.copy(statementDay = day) } },
                )
                DayStepper(
                    label = "Bill is due on",
                    day = state.card.dueDay,
                    onChange = { day -> viewModel.editCard { it.copy(dueDay = day) } },
                )

                Spacer(Modifier.height(20.dp))
                Text(
                    "From these the app can tell you what the bill will be before it arrives, and " +
                        "whether the money for it is actually there. What you owe right now comes " +
                        "on the next screen, with the other balances.",
                    style = type.footnote,
                    color = palette.faint,
                    modifier = Modifier.gutter(),
                )
            }
        },
        footer = {
            PrimaryButton("Continue", viewModel::next, enabled = state.canContinue)
            QuietButton(
                label = "I will add it later",
                onClick = {
                    viewModel.setHasCard(false)
                    viewModel.next()
                },
            )
        },
    )
}

@Composable
private fun DayStepper(label: String, day: Int, onChange: (Int) -> Unit) {
    val palette = LocalMoney.current
    val type = LocalMoneyType.current
    Column {
        Rule(faint = true)
        Row(
            Modifier.fillMaxWidth().gutter().padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, style = type.secondary, color = palette.dim, modifier = Modifier.weight(1f))
            RoundStep("−") { onChange((day - 1).coerceAtLeast(1)) }
            Text(
                ordinal(day),
                style = type.row,
                color = palette.ink,
                textAlign = TextAlign.Center,
                modifier = Modifier.width(62.dp),
            )
            RoundStep("+") { onChange((day + 1).coerceAtMost(31)) }
        }
    }
}

@Composable
private fun RoundStep(glyph: String, onClick: () -> Unit) {
    val palette = LocalMoney.current
    Box(
        Modifier
            .size(30.dp)
            .border(1.dp, palette.outline, CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(glyph, style = LocalMoneyType.current.row, color = palette.muted)
    }
}

private fun ordinal(day: Int): String {
    val suffix = when {
        day % 100 in 11..13 -> "th"
        day % 10 == 1 -> "st"
        day % 10 == 2 -> "nd"
        day % 10 == 3 -> "rd"
        else -> "th"
    }
    return "the $day$suffix"
}

/* ---------------------------------------------------------------- 5. balances */

@Composable
internal fun BalancesStep(state: SetupState, viewModel: OnboardingViewModel) {
    val palette = LocalMoney.current
    val type = LocalMoneyType.current
    StepScaffold(
        step = STEP_BALANCES,
        caption = "Step five of six",
        question = "What does each one\nsay right now?",
        blurb = "Open your bank app and copy the figure across. This is the one time it really " +
            "matters — everything after today is arithmetic.",
        content = {
            Spacer(Modifier.height(20.dp))
            state.accounts.forEachIndexed { index, account ->
                if (index > 0) Rule(faint = true)
                BalanceRow(
                    name = account.name,
                    note = when {
                        account.key == state.hubKey -> "hub"
                        account.kind == AccountKind.DEPOSIT -> "not spendable"
                        account.kind == AccountKind.CASH -> "count your wallet"
                        account.key in state.spendKeys -> "spend"
                        else -> account.kind.label.lowercase()
                    },
                    value = account.opening,
                    dim = !state.typeFor(account).isSpendable,
                    onValueChange = { viewModel.setOpening(account.key, it) },
                )
            }

            if (state.hasCard == true) {
                Rule(faint = true)
                BalanceRow(
                    name = state.card.name.ifBlank { "Your card" },
                    note = "what you owe on it",
                    value = state.card.owed,
                    owed = true,
                    onValueChange = { value -> viewModel.editCard { it.copy(owed = value) } },
                )
            }

            Spacer(Modifier.height(14.dp))
            Rule()
            Spacer(Modifier.height(18.dp))

            Row(Modifier.gutter()) {
                Column {
                    Caption("Spendable from today")
                    Spacer(Modifier.height(6.dp))
                    Text(
                        Money.format(state.spendableMinor),
                        style = type.amount,
                        color = palette.ink,
                    )
                }
                if (state.hasCard == true) {
                    Spacer(Modifier.width(34.dp))
                    Column {
                        Caption("Owed")
                        Spacer(Modifier.height(6.dp))
                        Text(
                            Money.format(state.owedMinor),
                            style = type.amount,
                            color = palette.owed,
                        )
                    }
                }
            }
        },
        footer = {
            PrimaryButton(
                "These are right, continue",
                viewModel::next,
                enabled = state.canContinue,
            )
        },
    )
}

@Composable
private fun BalanceRow(
    name: String,
    note: String,
    value: String,
    onValueChange: (String) -> Unit,
    dim: Boolean = false,
    owed: Boolean = false,
) {
    val palette = LocalMoney.current
    val type = LocalMoneyType.current
    val ink = when {
        owed -> palette.owed
        dim -> palette.muted
        else -> palette.ink
    }
    Row(
        Modifier.fillMaxWidth().gutter().padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(name, style = type.row, color = ink)
            Text(note, style = type.footnote, color = palette.faint)
        }
        // The symbol and the commas come from the display, so the figure sits flush right
        // and reads the way the app prints money, while the field keeps only what was typed.
        SerifInput(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier.width(BALANCE_FIELD_WIDTH),
            placeholder = "₹0",
            prefix = null,
            style = type.amount.copy(color = ink, textAlign = TextAlign.End),
            fill = true,
            visualTransformation = AmountGrouping(),
        )
    }
}

/** Wide enough for ₹10,00,000 at the row's figure size. */
private val BALANCE_FIELD_WIDTH = 168.dp

/* ------------------------------------------------------------------- 6. ready */

@Composable
internal fun ReadyStep(state: SetupState, viewModel: OnboardingViewModel) {
    val palette = LocalMoney.current
    val type = LocalMoneyType.current
    val context = LocalContext.current
    StepScaffold(
        step = STEP_READY,
        caption = "Last step",
        question = "That is the ledger set.\nNow, how should I\nremind you?",
        blurb = "Nobody logs every payment from memory. These two are how the app stays true " +
            "without nagging.",
        content = {
            Spacer(Modifier.height(20.dp))
            ToggleRow(
                title = "Nudge me after a payment app",
                sub = "Four minutes after you close GPay or Slice, one question: “spend anything " +
                    "just now?” Asked once per visit, never twice, and never after 23:30.",
                checked = state.nudgeAfterPayment,
                onCheckedChange = viewModel::setNudgeAfterPayment,
                divider = false,
            )
            ToggleRow(
                title = "Ask at the end of the day",
                sub = "At 21:30, for money that came in. You never log that in the moment.",
                checked = state.nudgeEndOfDay,
                onCheckedChange = viewModel::setNudgeEndOfDay,
            )

            Spacer(Modifier.height(18.dp))
            Rule()
            Spacer(Modifier.height(17.dp))
            Row(Modifier.gutter(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("One permission needed", style = type.row, color = palette.ink)
                    Text(
                        "Usage access lets the app see which app you opened and when — never what " +
                            "you did in it. It is the only way to time the nudge without reading " +
                            "your screen.",
                        style = type.footnote,
                        color = palette.faint,
                    )
                }
                Spacer(Modifier.width(12.dp))
                Text(
                    "Grant",
                    style = type.secondary,
                    color = palette.accent,
                    modifier = Modifier.clickable {
                        runCatching {
                            context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
                        }
                    },
                )
            }

            Spacer(Modifier.height(18.dp))
            Rule()
            Spacer(Modifier.height(18.dp))
            Caption("And the plan — what a day costs, your bills, your pots", Modifier.gutter())
            Spacer(Modifier.height(13.dp))
            TextTabs(
                labels = listOf("Set it up now", "Later, just start logging"),
                selected = if (state.planNow) 0 else 1,
                onSelect = { viewModel.setPlanNow(it == 0) },
                modifier = Modifier.gutter(),
            )
            Spacer(Modifier.height(9.dp))
            Text(
                "Until the plan exists, Home shows what you spent without a line to beat.",
                style = type.footnote,
                color = palette.faint,
                modifier = Modifier.gutter(),
            )
        },
        footer = {
            PrimaryButton(
                label = if (state.saving) "Saving…" else "Start logging",
                onClick = viewModel::finish,
                enabled = !state.saving,
            )
        },
    )
}

@Composable
private fun ToggleRow(
    title: String,
    sub: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    divider: Boolean = true,
) {
    val palette = LocalMoney.current
    val type = LocalMoneyType.current
    Column {
        if (divider) Rule(faint = true)
        Row(
            Modifier.fillMaxWidth().gutter().padding(vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, style = type.row, color = palette.ink)
                Text(sub, style = type.footnote, color = palette.faint)
            }
            MoneySwitch(checked = checked, onCheckedChange = onCheckedChange)
        }
    }
}
