package com.moneytracker.v1.ui

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.moneytracker.v1.domain.Account
import com.moneytracker.v1.domain.AccountKind
import com.moneytracker.v1.domain.Days
import com.moneytracker.v1.domain.EntryType
import com.moneytracker.v1.domain.Ledger
import com.moneytracker.v1.domain.Rupees
import com.moneytracker.v1.domain.SpendGroup
import com.moneytracker.v1.nudge.Nudge
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.abs

private const val DAY_MILLIS = 86_400_000L

@Composable
fun MoneyApp(model: MoneyViewModel, nudge: Nudge) = MoneyTheme {
    Box(Modifier.fillMaxSize().background(Ink.page).systemBarsPadding().imePadding()) {
        if (!model.ready) return@Box
        BackHandler(model.canGoBack) { model.back() }
        // A new screen starts at its top.
        key(model.ui.screen) {
            when (model.ui.screen) {
                Screen.SETUP_HAVE -> SetupHave(model)
                Screen.SETUP_OWE -> SetupOwe(model)
                Screen.HOME -> Home(model, nudge)
                Screen.BALANCES -> Balances(model)
                Screen.LOANS -> Loans(model)
                Screen.ENTRIES -> Entries(model)
                Screen.ENTRY -> EntryScreen(model)
                Screen.LOAN -> LoanScreen(model)
                Screen.FIX -> FixScreen(model)
                Screen.VALUE -> ValueScreen(model)
                Screen.SHEET -> SheetScreen(model)
                Screen.NUDGE -> NudgeScreen(model, nudge)
            }
        }
    }
}

// Setup

@Composable
private fun SetupHave(model: MoneyViewModel) = Page(foot = {
    Problem(model.ui.error)
    Total("You have", model.setupHave)
    MainButton("Next: what you owe") { model.setupNext() }
}) {
    Group {
        Label("Setup, 1 of 2")
        Title("What do you have right now?")
        Label("Copy each balance from its app. Leave a box empty if it is zero.")
    }
    SetupAccounts(model, AccountKind.BANK, "Bank and cash", "+ Add another account")
    SetupAccounts(model, AccountKind.INVESTMENT, "Investments and savings", "+ Add another investment")
}

@Composable
private fun SetupAccounts(model: MoneyViewModel, kind: AccountKind, title: String, more: String?) = Group {
    val form = model.ui.setup
    Body(title, bold = true)
    form.accounts.forEachIndexed { i, a ->
        if (a.kind != kind) return@forEachIndexed
        fun set(next: SetupAccount) = model.setSetup(form.copy(accounts = form.accounts.toMutableList().also { it[i] = next }))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Field(a.name, { set(a.copy(name = it)) }, Modifier.weight(1f), name = "Name", hint = "Name")
            Field(a.amount, { set(a.copy(amount = it)) }, Modifier.width(140.dp), name = "Amount for ${a.name.ifBlank { "this" }}", money = true)
        }
    }
    if (more != null) Link(more) { model.setSetup(form.copy(accounts = form.accounts + SetupAccount(kind))) }
}

@Composable
private fun SetupOwe(model: MoneyViewModel) = Page(foot = {
    Total("Your net worth", model.setupNet)
    FormFoot(model.ui.error, "Back", model::back, "Finish", model::setupDone)
}) {
    val form = model.ui.setup
    Group {
        Label("Setup, 2 of 2")
        Title("What do you owe right now?")
        Label("Nothing to add? Leave it all empty and tap Finish.")
    }
    SetupAccounts(model, AccountKind.CARD, "Credit card", null)
    form.loans.forEachIndexed { i, l ->
        fun set(next: SetupLoan) = model.setSetup(form.copy(loans = form.loans.toMutableList().also { it[i] = next }))
        Group {
            Body(if (form.loans.size > 1) "Loan ${i + 1}" else "Loan", bold = true)
            Field(l.name, { set(l.copy(name = it)) }, label = "Who do you owe?", hint = "Name of person or bank")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Field(l.total, { set(l.copy(total = it)) }, Modifier.weight(1f), label = "How much in total?", money = true)
                Field(l.paid, { set(l.copy(paid = it)) }, Modifier.weight(1f), label = "Already paid back?", money = true)
            }
            val total = Rupees.read(l.total)
            Label(
                if (total == 0L) "The app works out what is left."
                else "${Rupees.show((total - Rupees.read(l.paid)).coerceAtLeast(0))} left to pay back",
            )
        }
    }
    Link("+ Add another loan") { model.setSetup(form.copy(loans = form.loans + SetupLoan())) }
}

@Composable
private fun Total(name: String, amount: Long) = Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
    Body(name)
    Body(Rupees.show(amount), bold = true)
}

// The three tabs

@Composable
private fun TabPage(model: MoneyViewModel, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) = Page(foot = {
    model.ui.toast?.let { Body(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = Ink.good) }
    MainButton("+ Add") { model.newEntry() }
    Row(Modifier.selectableGroup()) {
        listOf(Screen.HOME to "Home", Screen.BALANCES to "Balances", Screen.LOANS to "Loans").forEach { (screen, name) ->
            val on = model.ui.screen == screen
            Column(
                Modifier.weight(1f).heightIn(min = 48.dp).selectable(on, role = Role.Tab) { model.go(screen) },
                Arrangement.Center, Alignment.CenterHorizontally,
            ) {
                Body(name, bold = on, color = if (on) Ink.text else Ink.label)
                Box(Modifier.width(32.dp).heightIn(min = 2.dp).background(if (on) Ink.gold else Ink.page))
            }
        }
    }
}, content = content)

@Composable
private fun Home(model: MoneyViewModel, nudge: Nudge) = TabPage(model) {
    val ledger = model.ledger
    val today = model.today
    val gain = ledger.gain
    Group {
        Label("Net worth, ${Days.show(today, today)}")
        // Ten digits and a minus still fit on one line.
        val net = Rupees.show(ledger.netWorth)
        Text(net, Modifier.semantics { heading() }, style = words(if (net.length > 11) 36.sp else 48.sp, bold = true), maxLines = 1)
        val since = "since ${Days.show(ledger.since, today)}"
        Text(
            when {
                ledger.entries.isEmpty() -> "This is your starting point."
                gain > 0 -> "Up ${Rupees.show(gain)} $since"
                gain < 0 -> "Down ${Rupees.show(-gain)} $since"
                else -> "No change $since"
            },
            style = words(17.sp, if (gain > 0) Ink.good else if (gain < 0) Ink.bad else Ink.text, bold = true),
        )
        val market = ledger.sum(EntryType.VALUE)
        if (market != 0L) Label("Investments moved ${Rupees.signed(market)}, not counted in the line above")
    }
    Group {
        val month = YearMonth.from(today)
        Body(month.month.getDisplayName(TextStyle.FULL, Locale.ENGLISH), bold = true)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            listOf("Came in" to EntryType.IN, "Went out" to EntryType.OUT).forEach { (name, type) ->
                Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}) {
                    Label(name)
                    Text(Rupees.show(ledger.sum(type, month)), style = words(22.sp, bold = true))
                }
            }
        }
    }
    if (ledger.loans.isNotEmpty()) Group {
        Body("Loans cleared", bold = true)
        Bar(ledger.cleared, ledger.borrowed)
        Body(clearedText(ledger))
    }
    Column {
        val rows = ledger.rows(today)
        Body("Latest", bold = true)
        rows.take(3).forEach { r -> ListRow(r.title, r.amount, r.sub) { model.open(r) } }
        if (rows.isEmpty()) Label("Nothing yet. Tap Add whenever money comes in or goes out.", Modifier.padding(top = 8.dp))
        else Link("See all") { model.go(Screen.ENTRIES) }
    }
    if (nudge.wanted && !nudge.working) Link("Payment nudge: needs a permission. Tap to fix", Ink.bad) { model.openNudge() }
    val sheet by model.sheet.state.collectAsStateWithLifecycle()
    val sending by model.sheet.sending.collectAsStateWithLifecycle()
    if (sheet.url != null) {
        val off = sheet.checks.count { it.app != it.sheet }
        Link(
            when {
                sending -> "Sheet: sending\u2026"
                sheet.error != null -> "Sheet: not up to date. Tap to see why"
                off > 0 -> "Sheet: updated ${sheet.sentAt}, $off to check"
                else -> "Sheet: updated ${sheet.sentAt}, all match"
            },
            if (sheet.error != null || off > 0) Ink.bad else Ink.label,
        ) { model.openSheet() }
    }
}

private fun clearedText(ledger: Ledger) =
    if (ledger.loans.isEmpty()) "You have no loans."
    else "${Rupees.show(ledger.cleared)} of ${Rupees.show(ledger.borrowed)} cleared"

@Composable
private fun Balances(model: MoneyViewModel) = TabPage(model) {
    val ledger = model.ledger
    Group {
        Title("Balances")
        Label("Each one should match its own app. If it doesn\u2019t, tap it and fix it.")
    }
    Column {
        ledger.accounts.forEach { a -> ListRow(a.name, Ledger.balanceText(a, ledger.balance(a.id))) { model.fix(a) } }
        ListRow("Loans left", "${Rupees.show(ledger.borrowed - ledger.cleared)} owed")
        ListRow("Net worth", Rupees.show(ledger.netWorth), bold = true)
        Link("+ Add account or investment") { model.newAccount() }
        Link("Google Sheet") { model.openSheet() }
        Link("Payment nudge") { model.openNudge() }
    }
}

@Composable
private fun Loans(model: MoneyViewModel) = TabPage(model) {
    val ledger = model.ledger
    Group {
        Title("Loans")
        Body(clearedText(ledger))
    }
    ledger.loans.forEach { l ->
        val left = ledger.left(l)
        Group {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Body(l.name, Modifier.weight(1f), bold = true)
                Body(if (left > 0) "${Rupees.show(left)} left" else "Cleared", bold = true)
            }
            Bar(ledger.repaid(l), l.total)
            Label("${Rupees.show(ledger.repaid(l))} of ${Rupees.show(l.total)} paid back")
            Row(Modifier.padding(top = 4.dp, bottom = 14.dp), Arrangement.spacedBy(8.dp)) {
                if (left > 0) SideButton("I repaid some", Modifier.width(150.dp)) { model.newEntry(EntryType.LOAN, l.id) }
                SideButton("Edit", Modifier.width(80.dp)) { model.editLoan(l) }
            }
            Line()
        }
    }
    Link("+ Add a loan") { model.newLoan() }
}

@Composable
private fun Entries(model: MoneyViewModel) = Column {
    val rows = model.ledger.rows(model.today)
    // A list that only draws what is on screen: this one grows every day.
    LazyColumn(Modifier.weight(1f).padding(horizontal = 20.dp)) {
        item {
            Group(Modifier.padding(top = 20.dp, bottom = 12.dp)) {
                Title("All entries")
                Label(if (rows.isEmpty()) "Nothing here yet." else "Tap one to change or delete it.")
            }
        }
        items(rows) { r -> ListRow(r.title, r.amount, r.sub) { model.open(r) } }
    }
    Foot {
        model.ui.toast?.let { Body(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = Ink.good) }
        SideButton("Back to Home", Modifier.fillMaxWidth()) { model.go(Screen.HOME) }
    }
}

// Forms

@Composable
private fun DeleteLink(model: MoneyViewModel, onDelete: () -> Unit) =
    Link(if (model.ui.sure) "Tap again to delete" else "Delete", Ink.bad, onDelete)

private val typeNames = listOf(
    listOf(EntryType.OUT to "Went out", EntryType.IN to "Came in"),
    listOf(EntryType.LOAN to "Loan repaid", EntryType.MOVE to "Moved"),
)

@Composable
private fun EntryScreen(model: MoneyViewModel) = Page(foot = {
    FormFoot(model.ui.error, "Cancel", model::back, "Save", model::saveEntry)
}) {
    val form = model.ui.entry
    val ledger = model.ledger
    val moved = form.type == EntryType.MOVE
    fun names(picked: Long?, show: (Account) -> Boolean) =
        ledger.accounts.filter { show(it) || it.id == picked }.map { it.id to it.name }

    Title(if (form.id == 0L) "Add" else "Change entry")
    Field(form.amount, { model.setEntry(form.copy(amount = it)) }, label = "How much?", money = true, big = true)
    Group {
        Label("What happened?")
        Column(Modifier.selectableGroup(), Arrangement.spacedBy(8.dp)) {
            typeNames.forEach { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    pair.forEach { (type, name) -> Choice(name, form.type == type, Modifier.weight(1f)) { model.setType(type) } }
                }
            }
        }
        Label(
            when (form.type) {
                EntryType.OUT -> "You spent it."
                EntryType.IN -> "Salary, freelance, a gift."
                EntryType.LOAN -> "You paid back part of a loan."
                else -> "Still yours: card bill, SIP, savings, one bank to another."
            },
        )
    }
    if (form.type == EntryType.OUT) {
        Choices("What kind?", SpendGroup.entries.map { it to it.label }, form.group) { model.setEntry(form.copy(group = it)) }
    }
    if (form.type == EntryType.LOAN) {
        val loans = ledger.loans.filter { it.id == form.loan || ledger.left(it) > 0 }.map { it.id to it.name }
        if (loans.isEmpty()) Message("There is no loan to repay. Add one on the Loans page.")
        else Choices("Which loan?", loans, form.loan) { model.setEntry(form.copy(loan = it)) }
    }
    if (form.type != EntryType.IN) {
        Choices(if (moved) "From" else "Paid from", names(form.from) { moved || it.kind != AccountKind.INVESTMENT }, form.from) {
            model.setEntry(form.copy(from = it, to = form.to.takeIf { to -> to != it }))
        }
    }
    if (form.type == EntryType.IN || moved) {
        Choices(
            if (moved) "To" else "Into",
            if (moved) names(null) { it.id != form.from } else names(form.to) { it.kind == AccountKind.BANK },
            form.to,
        ) { model.setEntry(form.copy(to = it)) }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Field(form.note, { model.setEntry(form.copy(note = it)) }, Modifier.weight(1f), label = "Note, if you want", hint = "Lunch, rent, salary")
        DayField(form.day, ledger.since, model.today, Modifier.width(130.dp)) { model.setEntry(form.copy(day = it)) }
    }
    ledger.preview(model.draft, model.today)?.let { Message(it) }
    if (form.id != 0L) DeleteLink(model, model::deleteEntry)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DayField(day: Long, since: LocalDate, today: LocalDate, modifier: Modifier, onPick: (Long) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    val shown = LocalDate.ofEpochDay(day)
    val text = if (shown == today) "Today" else Days.show(shown, today)
    Column(modifier, Arrangement.spacedBy(6.dp)) {
        Label("Day", Modifier.clearAndSetSemantics {})
        FieldBox(48.dp, Modifier.clickable(role = Role.Button) { open = true }.semantics(mergeDescendants = true) { contentDescription = "Day" }) { Body(text) }
    }
    if (!open) return
    val state = rememberDatePickerState(
        initialSelectedDateMillis = day * DAY_MILLIS,
        yearRange = minOf(since.year, shown.year)..maxOf(today.year, shown.year),
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) =
                utcTimeMillis / DAY_MILLIS in since.toEpochDay()..today.toEpochDay()
        },
    )
    DatePickerDialog(
        onDismissRequest = { open = false },
        confirmButton = {
            TextButton({
                state.selectedDateMillis?.let { onPick(it / DAY_MILLIS) }
                open = false
            }) { Text("OK") }
        },
        dismissButton = { TextButton({ open = false }) { Text("Cancel") } },
    ) { DatePicker(state, showModeToggle = false) }
}

@Composable
private fun LoanScreen(model: MoneyViewModel) = Page(foot = {
    FormFoot(model.ui.error, "Cancel", model::back, "Save loan", model::saveLoan)
}) {
    val form = model.ui.loan
    val ledger = model.ledger
    val repaid = model.loanRepaid
    Title(if (form.id == 0L) "Add a loan" else "Edit loan")
    Field(form.name, { model.setLoan(form.copy(name = it)) }, label = "Who do you owe?", hint = "Name of person or bank")
    Field(form.total, { model.setLoan(form.copy(total = it)) }, label = "How much in total?", money = true)
    Field(
        form.paid, { model.setLoan(form.copy(paid = it)) },
        label = if (repaid > 0) "Paid back before you used this app?" else "Already paid back?", money = true,
    )
    val banks = ledger.accounts.filter { it.kind == AccountKind.BANK }.map { it.id to "Yes, into ${it.name}" }
    Choices("Did you get this money just now?", listOf<Pair<Long, String>>(0L to "No, it is older") + banks, form.into ?: 0L) {
        model.setLoan(form.copy(into = it.takeIf { id -> id != 0L }))
    }
    val total = Rupees.read(form.total)
    val left = model.loanLeft
    val into = ledger.account(form.into)?.let {
        " ${it.name} goes up by ${Rupees.show(total)}. It is not counted as money you earned."
    }.orEmpty()
    Message(
        when {
            total == 0L -> "The app works out what is left."
            left < 0 -> "Paid back is more than the total."
            else -> "${Rupees.show(left)} left to pay back.$into"
        },
    )
    if (form.id != 0L) {
        if (repaid == 0L) DeleteLink(model, model::deleteLoan)
        else Label("To delete this loan, first delete its repayments in All entries.")
    }
}

@Composable
private fun FixScreen(model: MoneyViewModel) = Page(foot = {
    FormFoot(model.ui.error, "Cancel", model::back, "Save", model::saveFix)
}) {
    val form = model.ui.fix
    val account = model.ledger.account(form.id)
    Title(if (account == null) "Add account or investment" else "Fix ${account.name}")
    if (account == null) {
        val kinds = listOf(
            AccountKind.BANK to "Bank or cash", AccountKind.INVESTMENT to "Investment or savings", AccountKind.CARD to "Credit card",
        )
        Choices("What is it?", kinds, form.kind) { model.setFix(form.copy(kind = it)) }
    }
    Field(form.name, { model.setFix(form.copy(name = it)) }, label = "Name", hint = "Name")
    Field(
        form.amount, { model.setFix(form.copy(amount = it, amountTyped = true)) }, money = true, big = true,
        label = when (form.kind) {
            AccountKind.CARD -> "How much do you owe on it now?"
            AccountKind.INVESTMENT -> "What is it worth now?"
            AccountKind.BANK -> "What does the bank show now?"
        },
    )
    val gap = model.fixGap
    Message(
        when {
            account == null -> "This is its starting amount. It is not counted as money you earned or spent."
            !form.amountTyped || form.amount.isBlank() ->
                "The app has ${Ledger.balanceText(account, model.ledger.balance(account.id))}. If that is wrong, type the right amount."
            gap == 0L -> "This matches the app. Nothing to fix."
            form.kind == AccountKind.INVESTMENT ->
                "Value changed by ${Rupees.signed(gap)}. It changes your net worth, but is not counted as earned or spent."
            else -> "The app has ${Ledger.balanceText(account, model.ledger.balance(account.id))}. The ${Rupees.show(abs(gap))} " +
                "difference will be added as money that ${if (gap > 0) "came in" else "went out"}. " +
                "If you remember what it was, tap Cancel and add that instead."
        },
    )
    if (model.canDeleteAccount) DeleteLink(model, model::deleteAccount)
}

@Composable
private fun ValueScreen(model: MoneyViewModel) = Page(foot = {
    Problem(model.ui.error)
    SideButton("Back", Modifier.fillMaxWidth()) { model.back() }
}) {
    val e = model.ledger.entries.find { it.id == model.ui.viewing } ?: return@Page
    Title("${model.ledger.account(e.to)?.name.orEmpty()} value changed")
    Message(
        "${if (e.amount > 0) "Up" else "Down"} ${Rupees.show(abs(e.amount))} on ${Days.show(e.date, model.today)}. " +
            "Deleting this puts the old value back.",
    )
    DeleteLink(model, model::deleteEntry)
}

@Composable
private fun SheetScreen(model: MoneyViewModel) {
    val sheet by model.sheet.state.collectAsStateWithLifecycle()
    val sending by model.sheet.sending.collectAsStateWithLifecycle()
    val on = sheet.url != null
    Page(foot = {
        if (on) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SideButton("Back", Modifier.width(100.dp)) { model.back() }
                MainButton(if (sending) "Sending\u2026" else "Send now", Modifier.weight(1f)) { model.sheet.send(evenIfSame = true) }
            }
        } else FormFoot(model.ui.error, "Back", model::back, "Connect", model::connect)
    }) {
        Group {
            Title("Google Sheet")
            Label("The app fills in your sheet each time you save. Changes made in the sheet don\u2019t come back to the app.")
        }
        if (!on) {
            Field(model.ui.link, model::setLink, label = "Paste the link from the sheet\u2019s script", hint = "https://script.google.com/\u2026", link = true)
            return@Page
        }
        if (sheet.error != null) Problem(sheet.error)
        sheet.sentAt?.let { Body("Last updated $it") }
        if (sheet.checks.isNotEmpty()) Column {
            Body("Does it match?", bold = true)
            sheet.checks.forEach { c ->
                ListRow(
                    c.name, if (c.app == c.sheet) "Match" else "Off by ${Rupees.show(abs(c.app - c.sheet))}",
                    "App ${Rupees.show(c.app)}, sheet ${Rupees.show(c.sheet)}",
                )
            }
        }
        if (sheet.skipped.isNotEmpty()) Group {
            Body("The sheet has no column for these", bold = true)
            sheet.skipped.forEach { Label(it) }
        }
        Link(if (model.ui.sure) "Tap again to disconnect" else "Disconnect", Ink.bad) { model.disconnect() }
    }
}

@Composable
private fun NudgeScreen(model: MoneyViewModel, nudge: Nudge) {
    val context = LocalContext.current
    fun openSettings(action: String, app: Boolean) = context.startActivity(
        Intent(action).apply { if (app) putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName) },
    )
    val askToNotify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        nudge.refresh()
        // Once refused, Android no longer shows the question, so its settings page is the way.
        if (!allowed) openSettings(Settings.ACTION_APP_NOTIFICATION_SETTINGS, app = true)
    }
    Page(foot = {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SideButton("Back", Modifier.width(100.dp)) { model.back() }
            val wide = Modifier.weight(1f)
            when {
                !nudge.wanted -> MainButton("Turn on", wide) { nudge.want(true) }
                !nudge.canNotify -> MainButton("Allow notifications", wide) {
                    if (Build.VERSION.SDK_INT >= 33) askToNotify.launch(Manifest.permission.POST_NOTIFICATIONS)
                    else openSettings(Settings.ACTION_APP_NOTIFICATION_SETTINGS, app = true)
                }
                !nudge.canSee -> MainButton("Allow usage access", wide) { openSettings(Settings.ACTION_USAGE_ACCESS_SETTINGS, app = false) }
                else -> SideButton("Turn off", wide) { nudge.want(false) }
            }
        }
    }) {
        Group {
            Title("Payment nudge")
            Label("8 seconds after you open Google Pay, PhonePe or Slice, a notification asks if you made a payment. Tap it to enter the payment.")
        }
        when {
            !nudge.wanted -> Body("Off")
            !nudge.canNotify -> Body("It needs to be allowed to show notifications.")
            !nudge.canSee -> Group {
                Body("It needs usage access, to see when a payment app opens.")
                Label("Choose Money V1 in the list and switch it on. It shows which app is open, never what you do in it.")
            }
            else -> Body("On")
        }
    }
}
