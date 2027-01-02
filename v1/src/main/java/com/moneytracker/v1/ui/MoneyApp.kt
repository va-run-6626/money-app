package com.moneytracker.v1.ui

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.moneytracker.v1.data.Backup
import com.moneytracker.v1.data.BackupState
import com.moneytracker.v1.data.SheetState
import com.moneytracker.v1.domain.Account
import com.moneytracker.v1.domain.AccountKind
import com.moneytracker.v1.domain.Days
import com.moneytracker.v1.domain.EntryType
import com.moneytracker.v1.domain.Heat
import com.moneytracker.v1.domain.Ledger
import com.moneytracker.v1.domain.Rupees
import com.moneytracker.v1.domain.SpendGroup
import com.moneytracker.v1.domain.Tally
import com.moneytracker.v1.domain.bossArt
import com.moneytracker.v1.domain.loanAhead
import com.moneytracker.v1.domain.loanArt
import com.moneytracker.v1.domain.standing
import com.moneytracker.v1.domain.target
import com.moneytracker.v1.domain.worthOn
import com.moneytracker.v1.domain.budgetOn
import com.moneytracker.v1.domain.dates
import com.moneytracker.v1.domain.funIn
import com.moneytracker.v1.domain.heat
import com.moneytracker.v1.domain.tally
import com.moneytracker.v1.nudge.Nudge
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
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
                Screen.BALANCES -> Balances(model, nudge)
                Screen.LOANS -> Loans(model)
                Screen.ENTRIES -> Entries(model)
                Screen.ENTRY -> EntryScreen(model)
                Screen.LOAN -> LoanScreen(model)
                Screen.FIX -> FixScreen(model)
                Screen.VALUE -> ValueScreen(model)
                Screen.SHEET -> SheetScreen(model)
                Screen.DAYS -> DaysScreen(model)
                Screen.BUDGET -> BudgetScreen(model)
                Screen.BACKUP -> BackupScreen(model)
                Screen.CLOSE -> CloseScreen(model)
                Screen.DONE -> DoneScreen(model)
                Screen.RESULT -> ResultScreen(model)
                Screen.HIT -> HitScreen(model)
                Screen.NUDGE -> NudgeScreen(model, nudge)
            }
        }
    }
}

// Setup

@Composable
private fun SetupHave(model: MoneyViewModel) = Page(error = model.ui.error, foot = {
    Quiet("1 of 2, total ${Rupees.show(model.setupHave)}", Modifier.weight(1f))
    Go("Next") { model.setupNext() }
}) {
    Title("What you have", "Copy each balance from its app. Leave zero empty.")
    FieldRow("Comes in each month", model.ui.setup.income, { model.setSetup(model.ui.setup.copy(income = it)) }, money = true)
    SetupAccounts(model, AccountKind.BANK, "Bank and cash", "+ Account")
    SetupAccounts(model, AccountKind.INVESTMENT, "Investments and savings", "+ Investment")
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let { uri -> model.restore("$uri") } }
    // Any kind of file, because storage apps don't agree on what kind this one is.
    SideLink("Had this app before? Restore a backup") { pick.launch(arrayOf("*/*")) }
}

@Composable
private fun SetupAccounts(model: MoneyViewModel, kind: AccountKind, title: String, more: String?) = Column {
    val form = model.ui.setup
    Label(title)
    form.accounts.forEachIndexed { i, a ->
        if (a.kind != kind) return@forEachIndexed
        fun set(next: SetupAccount) = model.setSetup(form.copy(accounts = form.accounts.toMutableList().also { it[i] = next }))
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Input(a.name, { set(a.copy(name = it)) }, "Name", Modifier.weight(1f), hint = "Name")
            Input(a.amount, { set(a.copy(amount = it)) }, "Amount for ${a.name.ifBlank { "this" }}", Modifier.weight(1f), money = true, end = true)
        }
    }
    if (more != null) Link(more) { model.setSetup(form.copy(accounts = form.accounts + SetupAccount(kind))) }
}

@Composable
private fun SetupOwe(model: MoneyViewModel) = Page(error = model.ui.error, foot = {
    SideLink("Back", onClick = model::back)
    Quiet("Net worth ${Rupees.show(model.setupNet)}")
    Go("Finish", model::setupDone)
}) {
    val form = model.ui.setup
    Title("What you owe", "Nothing? Just tap Finish.")
    SetupAccounts(model, AccountKind.CARD, "Credit card", null)
    form.loans.forEachIndexed { i, l ->
        fun set(next: SetupLoan) = model.setSetup(form.copy(loans = form.loans.toMutableList().also { it[i] = next }))
        Column {
            Label(if (form.loans.size > 1) "Loan ${i + 1}" else "Loan")
            FieldRow("Who", l.name, { set(l.copy(name = it)) }, "Person or bank")
            FieldRow("Total", l.total, { set(l.copy(total = it)) }, money = true)
            FieldRow("Already paid", l.paid, { set(l.copy(paid = it)) }, money = true)
        }
    }
    Link("+ Loan") { model.setSetup(form.copy(loans = form.loans + SetupLoan())) }
}

// The three tabs

@Composable
private fun TabPage(model: MoneyViewModel, gap: Dp = 28.dp, content: @Composable ColumnScope.() -> Unit) = Page(gap, foot = {
    Row(Modifier.selectableGroup(), Arrangement.spacedBy(22.dp)) {
        listOf(Screen.HOME to "Home", Screen.BALANCES to "Balances", Screen.LOANS to "Loans").forEach { (screen, name) ->
            Choice(name, model.ui.screen == screen, role = Role.Tab) { model.go(screen) }
        }
    }
    Toast(model)
    Box(
        Modifier.size(48.dp).clip(CircleShape).background(Ink.gold).clickable(role = Role.Button) { model.newEntry() }
            .semantics { contentDescription = "Add" },
        Alignment.Center,
    ) {
        Canvas(Modifier.size(18.dp)) {
            val (near, far, mid) = Triple(3.dp.toPx(), 15.dp.toPx(), 9.dp.toPx())
            drawLine(Ink.page, Offset(mid, near), Offset(mid, far), 1.8.dp.toPx(), StrokeCap.Round)
            drawLine(Ink.page, Offset(near, mid), Offset(far, mid), 1.8.dp.toPx(), StrokeCap.Round)
        }
    }
}, content = content)

@Composable
private fun Toast(model: MoneyViewModel) {
    model.ui.toast?.let { Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = words(13.sp, Ink.good)) }
}

@Composable
private fun Home(model: MoneyViewModel, nudge: Nudge) = TabPage(model, 32.dp) {
    val ledger = model.ledger
    val today = model.today
    val month = YearMonth.from(today)
    Column {
        Label("Net worth")
        // Ten digits and a minus still fit on one line.
        val net = Rupees.show(ledger.netWorth)
        Text(
            net, Modifier.padding(top = 4.dp, bottom = 8.dp).semantics { heading() },
            style = words(if (net.length > 12) 36.sp else 44.sp, bold = true).copy(letterSpacing = (-0.02).em, lineHeight = 48.sp), maxLines = 1,
        )
        val gain = ledger.gain
        val since = "since ${Days.brief(ledger.since)}"
        Body(
            if (ledger.entries.isEmpty()) "Your starting point" else if (gain == 0L) "No change $since" else "${Rupees.signed(gain)} $since",
            color = if (gain > 0) Ink.good else if (gain < 0) Ink.bad else Ink.text,
        )
        val market = ledger.sum(EntryType.VALUE)
        if (market != 0L) Label("Market ${Rupees.signed(market)}, counted separately")
        MonthBoss(model)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(36.dp)) {
        listOf("In, ${Days.name(month)}" to EntryType.IN, "Out" to EntryType.OUT).forEach { (name, type) ->
            Column(Modifier.semantics(mergeDescendants = true) {}) {
                Label(name)
                Body(Rupees.show(ledger.sum(type, month)))
            }
        }
    }
    ClosedRow(model)
    if (ledger.budgets.isEmpty()) Link("Set a daily budget") { model.openBudget() }
    else Column(Modifier.clickable(role = Role.Button) { model.openDays() }.padding(vertical = 8.dp), Arrangement.spacedBy(8.dp)) {
        val tally = ledger.tally(month, today)
        Figure("Days within budget", if (tally.all == 0) "None yet" else tally.count)
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            for (i in 1..31) if (i <= month.lengthOfMonth()) DaySquare(ledger.heat(month.atDay(i), today), Modifier.weight(1f)) else Spacer(Modifier.weight(1f))
        }
    }
    if (ledger.loans.isNotEmpty()) Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Figure("Loans cleared", clearedText(ledger))
        Bar(ledger.cleared, ledger.borrowed)
    }
    if (ledger.rows.isNotEmpty()) Column {
        ledger.rows.take(2).forEach { r -> ListRow(r.title, r.amount) { model.open(r) } }
        SideLink("All entries") { model.go(Screen.ENTRIES) }
    }
    // Said here only when something is wrong. Balances shows them otherwise.
    val sheet by model.sheet.state.collectAsStateWithLifecycle()
    val backup by model.backup.state.collectAsStateWithLifecycle()
    if (backup.wrong) Link(if (backup.uri == null) "No backup yet" else "Backup: ${backup.said}", color = Ink.bad) { model.openBackup() }
    if (sheet.wrong) Link("Sheet: ${sheet.said}", color = Ink.bad) { model.openSheet() }
    if (nudge.wanted && !nudge.working) Link("Payment nudge needs a permission", color = Ink.bad) { model.openNudge() }
}

private fun squares(n: Int) = "$n ${if (n == 1) "square" else "squares"} left"

@Composable
private fun MonthBoss(model: MoneyViewModel) {
    val ledger = model.ledger
    val game = ledger.game ?: return
    val now = ledger.standing(model.today) ?: return
    val next = game.next
    val reached = game.levelAt(ledger.netWorth)
    Row(Modifier.padding(top = 24.dp), Arrangement.spacedBy(22.dp), Alignment.CenterVertically) {
        Boss(bossArt(game.level, now.month, now.gone), 10.dp, 3.dp)
        Column(Modifier.semantics(mergeDescendants = true) {}) {
            Body("Level ${game.level}")
            Text(squares(now.left), style = words(20.sp, bold = true))
            Label(
                if (next == null) "The last level"
                else if (reached > game.level) "Stay above ${Rupees.show(game.steps[reached - 2])} to reach level $reached"
                else "${Rupees.show(next - ledger.netWorth)} more to reach level ${game.level + 1}",
            )
        }
    }
}

@Composable
private fun ClosedRow(model: MoneyViewModel) {
    val now = model.ledger.standing(model.today) ?: return
    Column {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Column(Modifier.semantics(mergeDescendants = true) {}) {
                Label("Days closed in a row")
                Row {
                    Body("${now.streak}")
                    Quiet(", ${ahead(now.streak)}")
                }
            }
            if (now.closed) Quiet("Today is closed") else Link("Close today") { model.openClose() }
        }
        when {
            now.open == 0 -> Unit
            now.month < YearMonth.from(model.today) -> Label("${Days.name(now.month)} isn\u2019t finished. Your next check ends it.")
            now.open == 1 -> Label("Yesterday is still open. Tonight\u2019s check covers both.")
            else -> Label("${now.open} nights are open. One check covers them all.")
        }
    }
}

private fun ahead(streak: Int) = "${target(streak) - streak} more to ${target(streak)}"

/** A small label and its figure, on one line. */
@Composable
private fun Figure(label: String, figure: String) = Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
    Label(label)
    Body(figure)
}

private val SheetState.off: Int get() = checks.count { it.app != it.sheet }
private val SheetState.wrong: Boolean get() = url != null && (error != null || off > 0)
private val SheetState.said: String
    get() = when {
        url == null -> "Off"
        error != null -> "not up to date"
        off > 0 -> "$off to check"
        sentAt == null -> "Sending\u2026"
        else -> "All match, $sentAt"
    }

private val BackupState.wrong: Boolean get() = uri == null || error != null || onPhone
private val BackupState.said: String
    get() = when {
        uri == null -> "Off"
        error != null -> "not up to date"
        onPhone -> "only on this phone"
        else -> savedAt ?: "Saving\u2026"
    }

private fun clearedText(ledger: Ledger) = "${Rupees.show(ledger.cleared)} of ${Rupees.show(ledger.borrowed)}"

@Composable
private fun Balances(model: MoneyViewModel, nudge: Nudge) = TabPage(model) {
    val ledger = model.ledger
    val sheet by model.sheet.state.collectAsStateWithLifecycle()
    Title("Balances", "Tap one that\u2019s wrong.")
    Column {
        ledger.accounts.forEach { a -> ListRow(a.name, Ledger.balanceText(a, ledger.balance(a.id))) { model.fix(a) } }
        ListRow("Loans", "${Rupees.show(ledger.borrowed - ledger.cleared)} owed") { model.go(Screen.LOANS) }
        ListRow("Net worth", Rupees.show(ledger.netWorth), Modifier.padding(top = 12.dp), color = Ink.label, endColor = Ink.text, bold = true)
        Link("+ Account") { model.newAccount() }
    }
    val backup by model.backup.state.collectAsStateWithLifecycle()
    Column {
        ListRow("Backup", backup.said.replaceFirstChar(Char::uppercase), color = Ink.label, endColor = if (backup.wrong) Ink.bad else Ink.label) { model.openBackup() }
        ListRow("Google Sheet", sheet.said.replaceFirstChar(Char::uppercase), color = Ink.label, endColor = if (sheet.wrong) Ink.bad else Ink.label) { model.openSheet() }
        ListRow(
            "Payment nudge", if (!nudge.wanted) "Off" else if (nudge.working) "On" else "Needs a permission",
            color = Ink.label, endColor = if (nudge.wanted && !nudge.working) Ink.bad else Ink.label,
        ) { model.openNudge() }
    }
}

@Composable
private fun Loans(model: MoneyViewModel) = TabPage(model) {
    val ledger = model.ledger
    Title("Loans", if (ledger.loans.isEmpty()) "You have no loans." else "Extra bosses, made by borrowing.\n${clearedText(ledger)} cleared")
    ledger.loans.forEach { l ->
        val left = ledger.left(l)
        Row(horizontalArrangement = Arrangement.spacedBy(22.dp)) {
            Box(Modifier.width(86.dp), Alignment.TopCenter) { Boss(ledger.loanArt(l), 6.dp, 2.dp) }
            Column {
                Body(l.name)
                Text(if (left > 0) "${Rupees.show(left)} left" else "Cleared", style = words(20.sp, bold = true))
                Label(ledger.loanAhead(l))
                Row(horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                    if (left > 0) Link("Repay") { model.newEntry(EntryType.LOAN, l.id) }
                    SideLink("Edit") { model.editLoan(l) }
                }
            }
        }
    }
    Link("+ Loan") { model.newLoan() }
}

@Composable
private fun Entries(model: MoneyViewModel) {
    val days = model.ledger.rows.groupBy { it.date }
    // A list that only draws what is on screen: this one grows every day.
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(24.dp, 18.dp, 24.dp, 24.dp)) {
        item {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                SideLink("\u2039 Home") { model.go(Screen.HOME) }
                Toast(model)
            }
        }
        days.forEach { (day, rows) ->
            item { Label(Days.show(day, model.today), Modifier.padding(top = 12.dp)) }
            items(rows) { r -> ListRow(r.title, r.amount) { model.open(r) } }
        }
    }
}

// Closing the day

@Composable
private fun CloseScreen(model: MoneyViewModel) {
    val ledger = model.ledger
    val today = model.today
    val list = model.toCheck
    val many = list.size > 1
    Page(foot = {
        SideLink("Later") { model.go(Screen.HOME) }
        Go(if (many) "All match" else "It matches", model::closeDay)
    }) {
        Title("Close ${Days.name(today.dayOfWeek)} ${Days.show(today, today)}", if (many) "Open your bank apps. Do they show this?" else "Does your bank app show this?")
        Column {
            list.forEach { a ->
                Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(role = Role.Button) { model.fix(a) }, Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    Body(a.name)
                    Text(Ledger.balanceText(a, ledger.balance(a.id)), style = words(20.sp, bold = true))
                }
            }
        }
        Quiet(if (many) "Tap one that\u2019s different." else "Tap it if it\u2019s different.")
    }
}

@Composable
private fun DoneScreen(model: MoneyViewModel) {
    val ledger = model.ledger
    val today = model.today
    val done = model.ui.done
    val game = ledger.game ?: return
    val now = ledger.standing(today) ?: return
    val end = done.ends.lastOrNull()?.let(LocalDate::ofEpochDay)
    Page(foot = {
        Spacer(Modifier)
        Go(if (end == null) "Done" else "See ${Days.name(YearMonth.from(end))}", model::afterDone)
    }) {
        Column(Modifier.padding(top = 56.dp), Arrangement.spacedBy(12.dp)) {
            if (end == today) {
                // The last square waits for the month's result.
                val gone = end.dayOfMonth - 1
                Boss(bossArt(done.was, YearMonth.from(end), gone, done.fresh.coerceAtMost(gone)), 20.dp, 4.dp)
                Quiet(squares(1))
            } else {
                Boss(bossArt(game.level, now.month, now.gone, done.fresh.coerceAtMost(now.gone)), 20.dp, 4.dp)
                Quiet(squares(now.left))
            }
        }
        Column {
            val n = now.streak
            Text("$n", Modifier.semantics { heading() }, style = words(72.sp, bold = true).copy(lineHeight = 79.sp))
            Body(if (n == 1) "day closed" else "days closed in a row")
            val words = mapOf(3 to "First target reached", 7 to "One full week", 14 to "Two full weeks", 21 to "Three full weeks", 30 to "A full month")
            Quiet(if (target(n - 1) == n) "${words[n] ?: "Target reached"}. Next, ${target(n)}." else ahead(n))
        }
        Column {
            val spent = ledger.daily[today]
            val budget = ledger.budgetOn(today)?.on(today)
            if (spent == null && today !in ledger.quiet) {
                Quiet("Nothing entered today.")
                Link("I spent nothing") { model.setQuiet(today, true) }
            } else if (budget != null) {
                val s = spent ?: 0
                Quiet("${Rupees.show(s)} of ${Rupees.show(budget)} today. ${if (s <= budget) "Within budget." else "Over, but you entered it, so the day counts."}")
            }
        }
    }
}

@Composable
private fun ResultScreen(model: MoneyViewModel) {
    val ledger = model.ledger
    val done = model.ui.done
    val game = ledger.game ?: return
    val ends = done.ends.map(LocalDate::ofEpochDay)
    val end = ends.lastOrNull() ?: return
    val months = ends.map { YearMonth.from(it) }
    val month = months.last()
    val won = game.level - done.was
    Page(foot = {
        Spacer(Modifier)
        Go(if (won > 0) "Next boss" else "Done") { model.go(Screen.HOME) }
    }) {
        val size = month.lengthOfMonth()
        Boss(if (won > 0) bossArt(done.was, month, size, size) else bossArt(game.level, month, size - 1), 20.dp, 4.dp, Modifier.padding(top = 56.dp))
        Column {
            val many = months.size > 1
            val worth = ledger.worthOn(end)
            val gain = worth - ledger.worthOn(months.first().atDay(1).minusDays(1))
            val next = game.next
            Quiet(if (many) "${Days.name(months.first())} to ${Days.name(month)} are closed" else "${Days.name(month)} is closed")
            Text(if (won > 0) "Level ${game.level}" else squares(1), Modifier.padding(vertical = 4.dp).semantics { heading() }, style = words(44.sp, bold = true).copy(lineHeight = 48.sp))
            Body(
                if (won > 0) "Boss beaten${if (won > 1) ", up $won levels" else ""}." else if (next == null) "The last level."
                else "${Rupees.show(next - worth)} short of level ${game.level + 1}. The boss comes back in ${Days.name(month.plusMonths(1))}.",
            )
            Quiet("Net worth ${Rupees.signed(gain)} in ${if (many) "that time" else Days.name(month)}")
        }
    }
}

/** What a repayment did to its loan. */
@Composable
private fun HitScreen(model: MoneyViewModel) = Page(foot = {
    Spacer(Modifier)
    Go("Done") { model.go(Screen.LOANS) }
}) {
    val ledger = model.ledger
    val e = ledger.entries.find { it.id == model.ui.viewing } ?: return@Page
    val loan = ledger.loan(e.loan) ?: return@Page
    val left = ledger.left(loan)
    Boss(ledger.loanArt(loan, e.amount), 14.dp, 3.dp, Modifier.padding(top = 56.dp))
    Column {
        Quiet("Loan from ${loan.name}")
        Text(if (left > 0) Rupees.show(-e.amount) else "Beaten", Modifier.padding(vertical = 4.dp).semantics { heading() }, style = words(44.sp, bold = true).copy(lineHeight = 48.sp))
        Body(if (left > 0) "${Rupees.show(left)} left" else "All ${Rupees.show(loan.total)} paid back.")
        if (left > 0) Quiet(ledger.loanAhead(loan))
    }
}

// The days in colour

@Composable
private fun DaysScreen(model: MoneyViewModel) = Page(20.dp) {
    val view = model.ui.days
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        SideLink("\u2039 Home") { model.go(Screen.HOME) }
        Toast(model)
        SideLink("Budget") { model.openBudget() }
    }
    Choices(listOf(false to "Month", true to "Year"), view.year) { model.setDays(view.copy(year = it)) }
    if (view.year) YearOfDays(model) else MonthOfDays(model)
    Row(Modifier.align(Alignment.End), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
        Label("Within budget", Modifier.padding(end = 4.dp))
        Heat.entries.filter { it.counts }.forEach { DaySquare(it, Modifier.size(10.dp)) }
        Label("Far over", Modifier.padding(start = 4.dp))
    }
}

@Composable
private fun MonthOfDays(model: MoneyViewModel) {
    val ledger = model.ledger
    val today = model.today
    val view = model.ui.days
    val picked = LocalDate.ofEpochDay(view.day)
    val month = YearMonth.from(LocalDate.ofEpochDay(view.month))
    val tally = ledger.tally(month, today)
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Body("${Days.name(month)} ${month.year}")
                Label((if (tally.all == 0) "No days yet" else "${tally.count} within budget") + if (tally.empty > 0) ", ${tally.empty} empty" else "")
            }
            Arrow("\u2039", "Month before", month > YearMonth.from(ledger.since)) { model.show(month.minusMonths(1)) }
            Arrow("\u203A", "Month after", month < YearMonth.from(today)) { model.show(month.plusMonths(1)) }
        }
        Row(Modifier.padding(top = 12.dp)) {
            DayOfWeek.entries.forEach { Text(Days.name(it).take(1), Modifier.weight(1f).clearAndSetSemantics {}, style = words(13.sp, Ink.label, align = TextAlign.Center)) }
        }
        // Weeks start on Monday.
        val cells = List<LocalDate?>(month.atDay(1).dayOfWeek.value - 1) { null } + month.dates()
        cells.chunked(7).forEach { week ->
            Row {
                for (i in 0..6) Box(Modifier.weight(1f)) {
                    val day = week.getOrNull(i) ?: return@Box
                    val heat = ledger.heat(day, today)
                    val say = Days.show(day, today) + if (heat.words.isEmpty()) "" else ", ${Rupees.show(ledger.daily[day] ?: 0)}, ${heat.words}"
                    DayCell(day.dayOfMonth, heat, day == picked, say, if (day in ledger.since..today) ({ model.setDays(view.copy(day = day.toEpochDay())) }) else null)
                }
            }
        }
    }
    Column {
        val spent = ledger.daily[picked]
        val fun_ = ledger.entries.filter { it.type == EntryType.OUT && it.group == SpendGroup.FUN && it.date == picked }.sumOf { it.amount }
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            Body("${Days.name(picked.dayOfWeek).take(3)} ${picked.dayOfMonth}")
            val budget = ledger.budgetOn(picked)?.on(picked) ?: 0
            Body(
                (if (ledger.heat(picked, today) == Heat.EMPTY) "Nothing entered" else "${Rupees.show(spent ?: 0)} of ${Rupees.show(budget)}") +
                    if (fun_ > 0) ", plus ${Rupees.show(fun_)} Fun" else "",
            )
        }
        ledger.rows.filter { it.date == picked && it.entry?.isDaily == true }.forEach { r -> ListRow(r.title, r.amount, color = Ink.label) { model.open(r) } }
        Row(horizontalArrangement = Arrangement.spacedBy(22.dp)) {
            Link("+ Spending") { model.newEntry(day = picked) }
            if (spent == null) {
                if (picked in ledger.quiet) SideLink("Undo") { model.setQuiet(picked, false) }
                else SideLink("I spent nothing") { model.setQuiet(picked, true) }
            }
        }
    }
    val fund = ledger.funIn(month)
    if (fund.free != 0L || fund.used > 0) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val over = fund.used - fund.free
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            Quiet("Fun")
            Body("${Rupees.show(fund.used)} of ${Rupees.show(fund.free)}${if (over > 0) ", ${Rupees.show(over)} over" else ""}")
        }
        Bar(fund.used.coerceAtLeast(if (over > 0) 1 else 0), fund.free, if (over > 0) Ink.far else Ink.gold)
        val before = Days.name(month.minusMonths(1))
        if (fund.carried > 0) Label("Includes ${Rupees.show(fund.carried)} left from $before.")
        if (fund.carried < 0) Label("${Rupees.show(-fund.carried)} overspent in $before is taken off.")
    }
}

@Composable
private fun Arrow(text: String, name: String, on: Boolean, onClick: () -> Unit) = Box(
    Modifier.size(44.dp).clickable(on, role = Role.Button, onClick = onClick).clearAndSetSemantics { contentDescription = name }, Alignment.Center,
) { Text(text, style = words(20.sp, if (on) Ink.text else Ink.empty)) }

@Composable
private fun YearOfDays(model: MoneyViewModel) {
    val ledger = model.ledger
    val today = model.today
    val now = YearMonth.from(today)
    val months = (1..12).map { YearMonth.of(today.year, it) }
    val tallies = months.map { ledger.tally(it, today) }
    Column {
        Body("${today.year}")
        val all = Tally(tallies.sumOf { it.good }, tallies.sumOf { it.all }, 0)
        Label("${if (all.all == 0) "No days yet" else "${all.count} days within budget"}. Tap a month.")
    }
    months.zip(tallies).chunked(3).forEach { three ->
        Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            three.forEach { (month, tally) ->
                val open = month <= now && month >= YearMonth.from(ledger.since)
                val count = if (tally.all > 0) " ${tally.good}/${tally.all}" else ""
                Column(
                    Modifier.weight(1f).clickable(open, role = Role.Button) { model.show(month) }
                        .clearAndSetSemantics { contentDescription = "${Days.name(month)}, ${if (tally.all == 0) "no days yet" else "${tally.count} days within budget"}" },
                    Arrangement.spacedBy(6.dp),
                ) {
                    Label(Days.name(month).take(3) + count)
                    // A column is a week, Monday at the top.
                    Canvas(Modifier.size(69.dp, 81.dp)) {
                        val blanks = month.atDay(1).dayOfWeek.value - 1
                        month.dates().forEachIndexed { i, day ->
                            val heat = ledger.heat(day, today)
                            val side = 9.dp.toPx()
                            val at = Offset((i + blanks) / 7 * 12.dp.toPx(), (i + blanks) % 7 * 12.dp.toPx())
                            val line = 1.dp.toPx()
                            if (heat == Heat.EMPTY) drawRoundRect(heat.shade, at + Offset(line / 2, line / 2), Size(side - line, side - line), CornerRadius(2.dp.toPx()), Stroke(line))
                            else drawRoundRect(heat.shade, at, Size(side, side), CornerRadius(2.dp.toPx()))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BudgetScreen(model: MoneyViewModel) = Page(error = model.ui.error, foot = {
    SideLink("Cancel", onClick = model::back)
    Go("Save", model::saveBudget)
}) {
    val form = model.ui.budget
    Title("Daily budget", "Food, travel, small buys. Not bills.")
    BigAmount(form.base, { model.setBudget(form.copy(base = it)) }, "Budget on most days")
    Column {
        Label("Tap any day that\u2019s different")
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            DayOfWeek.entries.forEach { d ->
                val on = d.value in form.days
                WeekdayDot(Days.name(d).take(1), Days.name(d), on) {
                    model.setBudget(form.copy(days = if (on) form.days - d.value else form.days + (d.value to "")))
                }
            }
        }
        form.days.toSortedMap().forEach { (d, amount) ->
            FieldRow(Days.name(DayOfWeek.of(d)), amount, { model.setBudget(form.copy(days = form.days + (d to it))) }, money = true)
        }
    }
    FieldRow("Fun, per month", form.forFun, { model.setBudget(form.copy(forFun = it)) }, "Optional", money = true)
    Column {
        FieldRow("Comes in each month", form.income, { model.setBudget(form.copy(income = it)) }, "Optional", money = true)
        Label("Sets how far apart the levels are.")
    }
    if (model.ledger.budgets.isNotEmpty()) Label("Past days keep their colour.")
}

// Forms

@Composable
private fun DeleteLink(model: MoneyViewModel, onDelete: () -> Unit) =
    Link(if (model.ui.sure) "Tap again to delete" else "Delete", color = Ink.bad, onClick = onDelete)

@Composable
private fun EntryScreen(model: MoneyViewModel) = Page(20.dp, model.ui.error, {
    SideLink("Cancel", onClick = model::back)
    Go("Save", model::saveEntry)
}) {
    val form = model.ui.entry
    val ledger = model.ledger
    val moved = form.type == EntryType.MOVE
    var open by rememberSaveable { mutableStateOf("") }
    fun names(picked: Long?, show: (Account) -> Boolean) =
        ledger.accounts.filter { show(it) || it.id == picked }.map { it.id to it.name }

    BigAmount(form.amount, { model.setEntry(form.copy(amount = it)) }, "Amount", start = form.id == 0L && form.amount.isEmpty())
    Column {
        Choices(listOf(EntryType.OUT to "Went out", EntryType.IN to "Came in", EntryType.LOAN to "Loan repaid", EntryType.MOVE to "Moved"), form.type) { model.setType(it) }
        if (moved) Label("Card bill, SIP, savings, bank to bank")
        if (form.type == EntryType.OUT) Choices(SpendGroup.entries.map { it to it.label }, form.group) { model.setEntry(form.copy(group = it)) }
    }
    Column {
        @Composable
        fun pick(label: String, options: List<Pair<Long, String>>, picked: Long?, onPick: (Long) -> Unit) {
            val name = options.find { it.first == picked }?.second
            ListRow(label, name ?: "Choose", color = Ink.label, endColor = if (name == null) Ink.gold else Ink.text) { open = if (open == label) "" else label }
            if (open == label) Choices(options, picked, end = true, gold = true) {
                open = ""
                onPick(it)
            }
        }
        if (form.type == EntryType.LOAN) {
            pick("Loan", ledger.loans.filter { it.id == form.loan || ledger.left(it) > 0 }.map { it.id to it.name }, form.loan) { model.setEntry(form.copy(loan = it)) }
        }
        if (form.type != EntryType.IN) {
            pick("From", names(form.from) { moved || it.kind != AccountKind.INVESTMENT }, form.from) {
                model.setEntry(form.copy(from = it, to = form.to.takeIf { to -> to != it }))
            }
        }
        if (form.type == EntryType.IN || moved) {
            pick("To", if (moved) names(null) { it.id != form.from } else names(form.to) { it.kind == AccountKind.BANK }, form.to) { model.setEntry(form.copy(to = it)) }
        }
        DayRow(form.day, ledger.since, model.today, open == "Day", { open = if (open == "Day") "" else "Day" }) {
            open = ""
            model.setEntry(form.copy(day = it))
        }
        FieldRow("Note", form.note, { model.setEntry(form.copy(note = it)) }, "Optional", quiet = true)
    }
    ledger.preview(model.draft, model.today)?.let {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ledger.heatAfter(model.draft, model.today)?.let { heat -> DaySquare(heat, Modifier.padding(top = 6.dp).size(10.dp)) }
            Quiet(it)
        }
    }
    if (form.id != 0L) DeleteLink(model, model::deleteEntry)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DayRow(day: Long, since: LocalDate, today: LocalDate, open: Boolean, onOpen: () -> Unit, onPick: (Long) -> Unit) {
    var calendar by rememberSaveable { mutableStateOf(false) }
    val shown = LocalDate.ofEpochDay(day)
    val now = today.toEpochDay()
    ListRow("Day", if (shown == today) "Today" else Days.show(shown, today), color = Ink.label, endColor = Ink.text, onClick = onOpen)
    if (open) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(20.dp, Alignment.End)) {
        Choice("Today", day == now, gold = true) { onPick(now) }
        if (today > since) Choice("Yesterday", day == now - 1, gold = true) { onPick(now - 1) }
        SideLink("Another day") { calendar = true }
    }
    if (!calendar) return
    val state = rememberDatePickerState(
        initialSelectedDateMillis = day * DAY_MILLIS,
        yearRange = minOf(since.year, shown.year)..maxOf(today.year, shown.year),
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) =
                utcTimeMillis / DAY_MILLIS in since.toEpochDay()..today.toEpochDay()
        },
    )
    DatePickerDialog(
        onDismissRequest = { calendar = false },
        confirmButton = {
            TextButton({
                calendar = false
                state.selectedDateMillis?.let { onPick(it / DAY_MILLIS) }
            }) { Text("OK") }
        },
        dismissButton = { TextButton({ calendar = false }) { Text("Cancel") } },
    ) { DatePicker(state, showModeToggle = false) }
}

@Composable
private fun LoanScreen(model: MoneyViewModel) = Page(error = model.ui.error, foot = {
    SideLink("Cancel", onClick = model::back)
    Go("Save", model::saveLoan)
}) {
    val form = model.ui.loan
    val ledger = model.ledger
    val repaid = model.loanRepaid
    Title(if (form.id == 0L) "Add a loan" else "Edit loan")
    Column {
        FieldRow("Who", form.name, { model.setLoan(form.copy(name = it)) }, "Person or bank")
        FieldRow("Total", form.total, { model.setLoan(form.copy(total = it)) }, money = true)
        FieldRow(if (repaid > 0) "Paid before this app" else "Already paid", form.paid, { model.setLoan(form.copy(paid = it)) }, money = true)
        Body("Got this money today?", Modifier.padding(top = 12.dp))
        val banks = ledger.accounts.filter { it.kind == AccountKind.BANK }.map { it.id to "Into ${it.name}" }
        Choices(listOf<Pair<Long, String>>(0L to "No") + banks, form.into ?: 0L) { model.setLoan(form.copy(into = it.takeIf { id -> id != 0L })) }
    }
    val total = Rupees.read(form.total)
    val left = model.loanLeft
    val into = ledger.account(form.into)?.let { " ${it.name} goes up by ${Rupees.show(total)}. Not counted as income." }.orEmpty()
    if (total > 0) Quiet(if (left < 0) "Paid back is more than the total." else "${Rupees.show(left)} left to pay back.$into")
    if (form.id != 0L) {
        if (repaid == 0L) DeleteLink(model, model::deleteLoan) else Label("To delete it, delete its repayments first.")
    }
}

@Composable
private fun FixScreen(model: MoneyViewModel) = Page(error = model.ui.error, foot = {
    SideLink("Cancel", onClick = model::back)
    // A bank or card that is off is asked about below instead: a move saved as spending would be wrong.
    if (model.fixGap == 0L || model.ui.fix.kind == AccountKind.INVESTMENT || model.ui.fix.amount.isBlank()) Go("Save", model::saveFix)
}) {
    val form = model.ui.fix
    val account = model.ledger.account(form.id)
    val ask = when (form.kind) {
        AccountKind.CARD -> "Owed on it now"
        AccountKind.INVESTMENT -> "Worth now"
        AccountKind.BANK -> "What the bank shows now"
    }
    Title(account?.name ?: "New account", ask)
    BigAmount(form.amount, { model.setFix(form.copy(amount = it, amountTyped = true)) }, ask)
    Column {
        if (account == null) {
            val kinds = listOf(AccountKind.BANK to "Bank or cash", AccountKind.INVESTMENT to "Savings", AccountKind.CARD to "Card")
            Choices(kinds, form.kind) { model.setFix(form.copy(kind = it)) }
        }
        FieldRow("Name", form.name, { model.setFix(form.copy(name = it)) }, "Name", quiet = true)
    }
    val gap = model.fixGap
    if (account != null && gap != 0L && form.kind != AccountKind.INVESTMENT && form.amount.isNotBlank()) {
        Column {
            Body("${Rupees.show(abs(gap))} ${if (gap < 0) "more went out than the app has. Spent, or moved?" else "more than the app has. Earned, or moved?"}")
            model.fixGuess?.let { guess -> Link(guess.words) { model.explainFix(guess.type, guess) } }
            if (gap < 0) Link("Spent") { model.explainFix(EntryType.OUT) } else Link("Came in") { model.explainFix(EntryType.IN) }
            Link("Moved") { model.explainFix(EntryType.MOVE) }
            if (gap < 0 && model.ledger.loans.any { model.ledger.left(it) > 0 }) Link("Loan repaid") { model.explainFix(EntryType.LOAN) }
            SideLink("I don\u2019t know", onClick = model::saveFix)
            Label("Not knowing counts it as ${if (gap < 0) "spent" else "earned"}, marked Correction.")
        }
        if (model.canDeleteAccount) DeleteLink(model, model::deleteAccount)
        return@Page
    }
    Quiet(
        when {
            account == null -> "Not counted as earned or spent."
            form.amount.isBlank() -> "The app has ${Ledger.balanceText(account, model.ledger.balance(account.id))}. Type the right amount."
            gap == 0L -> "Matches the app."
            else -> "Changed by ${Rupees.signed(gap)}. Not counted as earned or spent."
        },
    )
    if (model.canDeleteAccount) DeleteLink(model, model::deleteAccount)
}

@Composable
private fun ValueScreen(model: MoneyViewModel) = Page(error = model.ui.error, foot = { SideLink("Back", onClick = model::back) }) {
    val e = model.ledger.entries.find { it.id == model.ui.viewing } ?: return@Page
    Title(
        "${model.ledger.account(e.to)?.name.orEmpty()} value changed",
        "${if (e.amount > 0) "Up" else "Down"} ${Rupees.show(abs(e.amount))} on ${Days.show(e.date, model.today)}. Deleting this puts the old value back.",
    )
    DeleteLink(model, model::deleteEntry)
}

@Composable
private fun BackupScreen(model: MoneyViewModel) {
    val backup by model.backup.state.collectAsStateWithLifecycle()
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { it?.let { uri -> model.backup.use("$uri") } }
    val on = backup.uri != null
    Page(foot = {
        SideLink("Back", onClick = model::back)
        if (on && !backup.onPhone) Go("Save now") { model.backup.save(evenIfSame = true) } else Go("Choose a place") { pick.launch(Backup.NAME) }
    }) {
        Title("Backup", "Everything in the app goes into one file, updated each time you save. On a new phone, install the app and pick that file.")
        backup.error?.let { Problem(it) }
        if (!on) Body("Choose Google Drive, so that it isn\u2019t lost with the phone.")
        else Column {
            // All the app can know: the Drive app took the file. It uploads on its own time and doesn't say when.
            ListRow(if (backup.inDrive) "Given to Drive" else "Last saved", backup.savedAt ?: if (backup.error == null) "Saving\u2026" else "Never")
            ListRow("Kept in", if (backup.inDrive) "Google Drive" else if (backup.onPhone) "This phone" else "The place you chose")
            if (backup.onPhone) Problem("If you lose this phone, this file goes with it. Choose Google Drive instead.")
            else SideLink("Choose another place") { pick.launch(Backup.NAME) }
        }
        if (backup.inDrive) Quiet("Drive uploads it from here. If its settings say Wi\u2011Fi only, the upload waits for Wi\u2011Fi.")
    }
}

@Composable
private fun SheetScreen(model: MoneyViewModel) {
    val sheet by model.sheet.state.collectAsStateWithLifecycle()
    val sending by model.sheet.sending.collectAsStateWithLifecycle()
    val on = sheet.url != null
    Page(error = model.ui.error, foot = {
        SideLink("Back", onClick = model::back)
        if (on) Go(if (sending) "Sending\u2026" else "Send now") { model.sheet.send(evenIfSame = true) } else Go("Connect", model::connect)
    }) {
        Title("Google Sheet", "The app fills in your sheet each time you save. Changes made in the sheet don\u2019t come back to the app.")
        if (!on) {
            Column {
                Label("Link from the sheet\u2019s script")
                Input(model.ui.link, model::setLink, "Link from the sheet\u2019s script", Modifier.fillMaxWidth(), "https://script.google.com/\u2026", link = true)
            }
            return@Page
        }
        sheet.error?.let { Problem(it) }
        if (sheet.checks.isNotEmpty()) Column {
            Label("Last updated ${sheet.sentAt}")
            sheet.checks.forEach { c ->
                if (c.app == c.sheet) ListRow(c.name, "${Rupees.show(c.app)}, match")
                else ListRow(c.name, "App ${Rupees.show(c.app)}, sheet ${Rupees.show(c.sheet)}", endColor = Ink.bad)
            }
        }
        if (sheet.skipped.isNotEmpty()) Column {
            Body("The sheet has no column for these")
            sheet.skipped.forEach { Label(it) }
        }
        Link(if (model.ui.sure) "Tap again to disconnect" else "Disconnect", color = Ink.bad) { model.disconnect() }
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
        SideLink("Back", onClick = model::back)
        when {
            !nudge.wanted -> Go("Turn on") { nudge.want(true) }
            !nudge.canNotify -> Go("Allow notifications") {
                if (Build.VERSION.SDK_INT >= 33) askToNotify.launch(Manifest.permission.POST_NOTIFICATIONS)
                else openSettings(Settings.ACTION_APP_NOTIFICATION_SETTINGS, app = true)
            }
            !nudge.canSee -> Go("Allow usage access") { openSettings(Settings.ACTION_USAGE_ACCESS_SETTINGS, app = false) }
            else -> SideLink("Turn off") { nudge.want(false) }
        }
    }) {
        Title("Payment nudge", "8 seconds after you open Google Pay, PhonePe or Slice, a notification asks if you made a payment. Tap it to enter the payment.")
        when {
            !nudge.wanted -> Body("Off")
            !nudge.canNotify -> Body("It needs to be allowed to show notifications.")
            !nudge.canSee -> Column {
                Body("It needs usage access, to see when a payment app opens.")
                Label("Choose Money V1 in the list and switch it on. It shows which app is open, never what you do in it.")
            }
            else -> Body("On")
        }
    }
}
