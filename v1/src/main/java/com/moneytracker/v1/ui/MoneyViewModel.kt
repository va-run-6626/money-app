package com.moneytracker.v1.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.moneytracker.v1.data.Backup
import com.moneytracker.v1.data.BackupProblem
import com.moneytracker.v1.data.LedgerDao
import com.moneytracker.v1.data.SheetSync
import com.moneytracker.v1.data.Start
import com.moneytracker.v1.data.Store
import com.moneytracker.v1.domain.Account
import com.moneytracker.v1.domain.AccountKind
import com.moneytracker.v1.domain.Budget
import com.moneytracker.v1.domain.ClosedNight
import com.moneytracker.v1.domain.Days
import com.moneytracker.v1.domain.Entry
import com.moneytracker.v1.domain.EntryType
import com.moneytracker.v1.domain.Game
import com.moneytracker.v1.domain.Guess
import com.moneytracker.v1.domain.Ledger
import com.moneytracker.v1.domain.Loan
import com.moneytracker.v1.domain.QuietDay
import com.moneytracker.v1.domain.Row
import com.moneytracker.v1.domain.Rupees
import com.moneytracker.v1.domain.SpendGroup
import com.moneytracker.v1.domain.budgetOn
import com.moneytracker.v1.domain.close
import com.moneytracker.v1.domain.toCheck
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlinx.serialization.json.Json

class MoneyViewModel(
    private val store: Store,
    private val kept: SavedStateHandle,
    val sheet: SheetSync,
    val backup: Backup,
    private val clock: () -> LocalDate = LocalDate::now,
) : ViewModel() {

    /** False until the stored ledger has been read once. */
    var ready by mutableStateOf(false)
        private set
    private var stored: Ledger? by mutableStateOf(null)
    var today: LocalDate by mutableStateOf(clock())
        private set
    var ui: UiState by mutableStateOf(
        kept.get<String>(KEY)?.let { runCatching { Json.decodeFromString<UiState>(it) }.getOrNull() } ?: UiState(),
    )
        private set
    private var saving = false
    private var addWhenReady = false

    /** Empty while setup is running, so no screen has to handle a missing ledger. */
    val ledger: Ledger get() = stored ?: Ledger(today)

    init {
        viewModelScope.launch {
            stored = store.read()?.let { l ->
                // An app from before the game joins it today, at level 1.
                if (l.game != null) l else store.write { put(Game(from = clock(), first = l.copy(entries = emptyList()).netWorth)) }
            }
            val inSetup = ui.screen == Screen.SETUP_HAVE || ui.screen == Screen.SETUP_OWE
            if (stored == null && !inSetup) put(UiState(screen = Screen.SETUP_HAVE))
            if (stored != null && inSetup) put(UiState())
            ready = true
            if (addWhenReady) addFromNudge()
        }
    }

    private fun put(next: UiState) {
        ui = next
        kept[KEY] = Json.encodeToString(UiState.serializer(), next)
    }

    /** Any step clears the last message and a half-done delete. */
    private fun step(change: UiState.() -> UiState) = put(ui.copy(error = null, toast = null, sure = false).change())
    private fun fail(why: String) = put(ui.copy(error = why, toast = null, sure = false))

    fun refreshDay() { today = clock() }

    /** The app came to the front: notice a new day, and send the sheet and the backup whatever they don't have. */
    fun opened(): Job {
        refreshDay()
        backup.save()
        return sheet.send()
    }

    /** Moves on only once the change is stored. A second tap while it is being stored does nothing. */
    private fun save(next: UiState.() -> UiState, change: suspend LedgerDao.() -> Unit) {
        if (saving) return
        saving = true
        viewModelScope.launch {
            try {
                stored = store.write(change)
                step(next)
                sheet.send()
                backup.save()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                fail("It could not be saved. Nothing was changed. Try again.")
            } finally {
                saving = false
            }
        }
    }

    private fun twice(delete: () -> Unit) { if (ui.sure) delete() else step { copy(sure = true) } }

    fun go(screen: Screen) = step { copy(screen = screen) }

    val canGoBack: Boolean get() = ui.screen != Screen.HOME && ui.screen != Screen.SETUP_HAVE

    fun back() = when (ui.screen) {
        Screen.SETUP_OWE -> go(Screen.SETUP_HAVE)
        Screen.DONE -> afterDone()
        Screen.HIT -> go(Screen.LOANS)
        Screen.ENTRY, Screen.LOAN, Screen.FIX, Screen.VALUE, Screen.SHEET, Screen.NUDGE, Screen.BUDGET, Screen.BACKUP -> go(ui.from)
        else -> go(Screen.HOME)
    }

    // Setup

    fun setSetup(form: SetupForm) = step { copy(setup = form) }

    val setupHave: Long
        get() = ui.setup.accounts.filter { it.kind != AccountKind.CARD }.sumOf { Rupees.read(it.amount) }
    val setupNet: Long
        get() = setupHave - ui.setup.accounts.filter { it.kind == AccountKind.CARD }.sumOf { Rupees.read(it.amount) } -
            ui.setup.loans.sumOf { Rupees.read(it.total) - Rupees.read(it.paid) }

    fun setupNext() {
        val unnamed = ui.setup.accounts.any { it.kind != AccountKind.CARD && it.name.isBlank() && Rupees.read(it.amount) > 0 }
        if (unnamed) fail("One amount has no name. Type a name next to it.") else go(Screen.SETUP_OWE)
    }

    fun setupDone() {
        val loans = ui.setup.loans.filter { it.name.isNotBlank() || it.total.isNotEmpty() || it.paid.isNotEmpty() }
        val accounts = ui.setup.accounts.filter { it.name.isNotBlank() }
        when {
            ui.setup.accounts.any { it.name.isBlank() && Rupees.read(it.amount) > 0 } -> return fail("Type a name for the card.")
            loans.any { it.name.isBlank() || Rupees.read(it.total) == 0L } -> return fail("Each loan needs a name and a total.")
            loans.any { Rupees.read(it.paid) > Rupees.read(it.total) } ->
                return fail("Already paid is more than the total. Check the two amounts.")
            accounts.none { it.kind == AccountKind.BANK } ->
                return fail("Add at least one bank account or cash. Go back and name one.")
        }
        val day = clock()
        val net = setupNet
        val income = Rupees.read(ui.setup.income)
        save({ UiState(toast = "Setup done.") }) {
            put(Game(from = day, first = net).withIncome(income))
            add(Start(date = day))
            accounts.forEach {
                val amount = Rupees.read(it.amount)
                add(Account(kind = it.kind, name = it.name.trim(), open = if (it.kind == AccountKind.CARD) -amount else amount))
            }
            loans.forEach {
                add(Loan(name = it.name.trim(), total = Rupees.read(it.total), paid = Rupees.read(it.paid), date = day))
            }
        }
    }

    // Entries

    private val firstBank: Long? get() = ledger.accounts.firstOrNull { it.kind == AccountKind.BANK }?.id
    /** Spending usually comes from where the last of it did; a bill or a loan is paid from the bank. */
    private fun usualFrom(type: EntryType): Long? =
        ledger.entries.lastOrNull { it.type == EntryType.OUT }?.from.takeIf { type == EntryType.OUT } ?: firstBank
    private val openLoan: Long? get() = ledger.loans.firstOrNull { ledger.left(it) > 0 }?.id

    fun newEntry(type: EntryType = EntryType.OUT, loan: Long? = openLoan, day: LocalDate? = null) {
        refreshDay()
        step {
            copy(screen = Screen.ENTRY, from = screen, entry = EntryForm(type = type, from = usualFrom(type), loan = loan, day = (day ?: today).toEpochDay()))
        }
    }

    /** The nudge was tapped. Something already being typed in is left as it is. */
    fun addFromNudge() {
        addWhenReady = !ready
        if (ready && stored != null && !(ui.screen == Screen.ENTRY && ui.entry.id == 0L)) newEntry()
    }

    fun open(row: Row) {
        refreshDay()
        val e = row.entry
        when {
            e == null -> row.borrowed?.let(::editLoan)
            e.type == EntryType.VALUE -> step { copy(screen = Screen.VALUE, from = screen, viewing = e.id) }
            else -> step {
                copy(
                    screen = Screen.ENTRY, from = screen,
                    entry = EntryForm(e.id, e.type, Rupees.forField(e.amount), e.from, e.to, e.loan, e.note, e.date.toEpochDay(), e.group),
                )
            }
        }
    }

    fun setEntry(form: EntryForm) = step { copy(entry = form) }

    fun setType(type: EntryType) = step {
        // A saved entry keeps its account, unless that is an investment, which can't be spent from.
        val keep = entry.id != 0L && entry.from != null &&
            (type == EntryType.MOVE || ledger.account(entry.from)?.kind != AccountKind.INVESTMENT)
        copy(
            entry = entry.copy(
                type = type,
                from = if (keep) entry.from else usualFrom(type),
                to = if (type == EntryType.IN) firstBank else null,
                loan = entry.loan ?: openLoan,
            ),
        )
    }

    /** The form as an entry, holding only the fields its type uses. */
    val draft: Entry
        get() = ui.entry.run {
            Entry(
                id = id, type = type, amount = Rupees.read(amount),
                from = from.takeIf { type != EntryType.IN },
                to = to.takeIf { type == EntryType.IN || type == EntryType.MOVE },
                loan = loan.takeIf { type == EntryType.LOAN },
                note = note.trim(), date = LocalDate.ofEpochDay(day),
                addedAt = ledger.entries.find { it.id == id }?.addedAt ?: System.currentTimeMillis(),
                group = group,
            )
        }

    fun saveEntry() {
        val e = draft
        ledger.problem(e, today)?.let { return fail(it) }
        val next = when {
            e.id != 0L || ui.from in listOf(Screen.DAYS, Screen.BALANCES, Screen.CLOSE) -> ui.from
            e.type == EntryType.LOAN -> Screen.HIT
            else -> Screen.HOME
        }
        // The new repayment is the latest entry once it is stored.
        save({ copy(screen = next, toast = "Saved.", viewing = if (next == Screen.HIT) ledger.entries.maxOf { it.id } else viewing) }) {
            if (e.id == 0L) add(e) else change(e)
        }
    }

    fun deleteEntry() = twice {
        val id = if (ui.screen == Screen.VALUE) ui.viewing else ui.entry.id
        save({ copy(screen = from, toast = "Deleted.") }) { removeEntry(id) }
    }

    // Loans

    fun newLoan() = step { copy(screen = Screen.LOAN, from = screen, loan = LoanForm()) }

    fun editLoan(l: Loan) = step {
        copy(
            screen = Screen.LOAN, from = screen,
            loan = LoanForm(l.id, l.name, Rupees.forField(l.total), Rupees.forField(l.paid), l.into),
        )
    }

    fun setLoan(form: LoanForm) = step { copy(loan = form) }

    /** What was repaid through the app on the loan being edited. */
    val loanRepaid: Long get() = ledger.loan(ui.loan.id)?.let(ledger::repaidInApp) ?: 0
    val loanLeft: Long get() = Rupees.read(ui.loan.total) - Rupees.read(ui.loan.paid) - loanRepaid

    fun saveLoan() {
        val form = ui.loan
        when {
            form.name.isBlank() -> return fail("Type who you owe.")
            Rupees.read(form.total) == 0L -> return fail("Type how much in total.")
            loanLeft < 0 -> return fail("Paid back is more than the total. Check the amounts.")
        }
        val old = ledger.loan(form.id)
        // A loan that now counts as money received is dated today, like any other entry.
        val sameInto = old != null && old.into == form.into
        val loan = Loan(
            id = form.id, name = form.name.trim(), total = Rupees.read(form.total), paid = Rupees.read(form.paid),
            into = form.into, date = if (sameInto) old.date else clock(),
            addedAt = if (sameInto) old.addedAt else System.currentTimeMillis(),
        )
        save({ copy(screen = if (from == Screen.ENTRIES) from else Screen.LOANS, toast = "Loan saved.") }) {
            if (old == null) add(loan) else change(loan)
        }
    }

    fun deleteLoan() = twice {
        val loan = ledger.loan(ui.loan.id) ?: return@twice
        save({ copy(screen = from, toast = "Loan deleted.") }) { remove(loan) }
    }

    // Balances

    fun newAccount() = step { copy(screen = Screen.FIX, from = Screen.BALANCES, fix = FixForm(amountTyped = true)) }

    fun fix(a: Account) = step {
        val now = ledger.balance(a.id).let { if (a.kind == AccountKind.CARD) -it else it }
        copy(
            screen = Screen.FIX, from = if (screen == Screen.CLOSE) screen else Screen.BALANCES,
            // The field can't show a minus, so a balance below zero starts empty rather than wrong.
            fix = FixForm(a.id, a.kind, a.name, if (now == 0L) "0" else if (now < 0) "" else Rupees.forField(now)),
        )
    }

    fun setFix(form: FixForm) = step { copy(fix = form) }

    private val fixAmount: Long
        get() = Rupees.read(ui.fix.amount).let { if (ui.fix.kind == AccountKind.CARD) -it else it }

    /** How far the typed balance is from the app's. Zero until an amount is typed. */
    val fixGap: Long
        get() = if (ui.fix.id == 0L || !ui.fix.amountTyped) 0 else fixAmount - ledger.balance(ui.fix.id)

    val fixGuess: Guess? get() = ledger.guess(ui.fix.id, fixGap)

    /** The person knows what the gap was: opens it as an entry, filled in as far as it can be. */
    fun explainFix(type: EntryType, guess: Guess? = null) {
        val form = ui.fix
        val gap = fixGap
        val old = ledger.account(form.id) ?: return
        if (form.name.isBlank()) return fail("Type a name.")
        refreshDay()
        val entry = EntryForm(
            type = type, amount = Rupees.forField(abs(gap)), day = today.toEpochDay(), loan = guess?.loan ?: openLoan,
            from = if (gap < 0) old.id else guess?.from ?: firstBank?.takeIf { it != old.id },
            to = if (gap > 0) old.id else guess?.to,
        )
        // A new name typed on the same page is kept too.
        save({ copy(screen = Screen.ENTRY, entry = entry) }) { change(old.copy(name = form.name.trim())) }
    }

    fun saveFix() {
        val form = ui.fix
        val gap = fixGap
        if (form.name.isBlank()) return fail("Type a name.")
        if (form.id != 0L && form.amountTyped && form.amount.isBlank()) return fail("Type the amount. If it is zero, type 0.")
        val name = form.name.trim()
        val open = fixAmount
        val old = ledger.account(form.id)
        val day = clock()
        save({ copy(screen = from, toast = if (old == null) "Added." else "Saved.") }) {
            if (old == null) {
                add(Account(kind = form.kind, name = name, open = open))
            } else {
                change(old.copy(name = name))
                val now = System.currentTimeMillis()
                when {
                    gap == 0L -> Unit
                    form.kind == AccountKind.INVESTMENT ->
                        add(Entry(type = EntryType.VALUE, amount = gap, to = old.id, date = day, addedAt = now))
                    gap > 0 -> add(Entry(type = EntryType.IN, amount = gap, to = old.id, note = "Correction", date = day, addedAt = now))
                    // As a bill, because it isn't known to be one day's spending.
                    else -> add(Entry(type = EntryType.OUT, amount = -gap, from = old.id, note = "Correction", date = day, addedAt = now, group = SpendGroup.BILLS))
                }
            }
        }
    }

    /** Only an account nothing points at can go, and never the last bank account. */
    val canDeleteAccount: Boolean
        get() = ledger.account(ui.fix.id)?.let { a ->
            ui.from != Screen.CLOSE && !ledger.isUsed(a.id) &&
                (a.kind != AccountKind.BANK || ledger.accounts.count { it.kind == AccountKind.BANK } > 1)
        } ?: false

    fun deleteAccount() = twice {
        val account = ledger.account(ui.fix.id) ?: return@twice
        save({ copy(screen = Screen.BALANCES, toast = "Deleted.") }) { remove(account) }
    }

    // The daily budget and the days it colours

    fun openDays() {
        refreshDay()
        show(YearMonth.from(today))
    }

    /** Shows [month], with its latest day picked. */
    fun show(month: YearMonth) = step {
        val day = if (month == YearMonth.from(today)) today else month.atEndOfMonth()
        copy(screen = Screen.DAYS, days = DaysView(month.atDay(1).toEpochDay(), day.toEpochDay()))
    }

    fun setDays(view: DaysView) = step { copy(days = view) }

    fun setQuiet(day: LocalDate, quiet: Boolean) = save({ this }) { if (quiet) put(QuietDay(day)) else remove(QuietDay(day)) }

    private val incomeTyped: String get() = ledger.game?.income?.takeIf { it > 0 }?.let(Rupees::forField).orEmpty()

    fun openBudget() = step {
        val now = ledger.budgetOn(today)
        copy(
            screen = Screen.BUDGET, from = screen,
            budget = if (now == null) BudgetForm(income = incomeTyped) else BudgetForm(
                Rupees.forField(now.base), now.days.entries.associate { it.key.value to Rupees.forField(it.value) },
                if (now.forFun == 0L) "" else Rupees.forField(now.forFun), incomeTyped,
            ),
        )
    }

    fun setBudget(form: BudgetForm) = step { copy(budget = form) }

    fun saveBudget() {
        val form = ui.budget
        if (Rupees.read(form.base) == 0L) return fail("Type how much on most days.")
        form.days.entries.find { it.value.isBlank() }?.let {
            return fail("Type an amount for ${Days.name(DayOfWeek.of(it.key))}, or tap it again to remove it.")
        }
        // The first budget colours every day since the start. A later one leaves the past alone.
        val from = if (ledger.budgets.isEmpty()) ledger.since else clock()
        val budget = Budget(from, Rupees.read(form.base), form.days.entries.associate { DayOfWeek.of(it.key) to Rupees.read(it.value) }, Rupees.read(form.forFun))
        val game = ledger.game?.withIncome(Rupees.read(form.income))
        save({ copy(screen = this.from, toast = "Saved.") }) {
            put(budget)
            game?.let { put(it) }
        }
    }

    // Closing the day

    fun openClose() {
        refreshDay()
        step { copy(screen = Screen.CLOSE, from = Screen.HOME, checking = ledger.toCheck(today).map { it.id }) }
    }

    val toCheck: List<Account>
        get() = (ui.checking + ledger.toCheck(today).map { it.id }).let { ids -> ledger.accounts.filter { it.id in ids } }

    /** The bank apps show what the app does. */
    fun closeDay() {
        // Past midnight this would close a day that has hardly begun, so the new day is shown first.
        if (clock() != today) return openClose()
        val game = ledger.game ?: return
        val closing = ledger.close(today) ?: return go(Screen.HOME)
        save({ copy(screen = Screen.DONE, done = DoneView(closing.fresh, game.level, closing.ends.map { it.toEpochDay() })) }) {
            closing.nights.forEach { put(ClosedNight(it)) }
            put(game.copy(level = closing.level))
        }
    }

    fun afterDone() = go(if (ui.done.ends.isEmpty()) Screen.HOME else Screen.RESULT)

    // The backup

    fun openBackup() = step { copy(screen = Screen.BACKUP, from = screen) }

    /** Only from setup, so there is nothing here yet that it could replace. */
    fun restore(uri: String) {
        if (saving || stored != null) return
        saving = true
        viewModelScope.launch {
            try {
                stored = store.restore(backup.open(uri))
                put(UiState(toast = "Everything is back."))
                backup.use(uri)
            } catch (e: CancellationException) {
                throw e
            } catch (e: BackupProblem) {
                fail(e.message!!)
            } catch (_: Exception) {
                fail("That backup could not be read. Nothing was changed.")
            } finally {
                saving = false
            }
        }
    }

    // The Google Sheet

    fun openSheet() = step { copy(screen = Screen.SHEET, from = screen, link = "") }
    fun openNudge() = step { copy(screen = Screen.NUDGE, from = screen) }
    fun setLink(link: String) = step { copy(link = link) }
    fun connect() {
        if (sheet.connect(ui.link)) step { copy(link = "") }
        else fail("That isn\u2019t the link. It starts with https://script.google.com/macros/s/ and ends with /exec.")
    }
    fun disconnect() = twice {
        sheet.disconnect()
        step { this }
    }

    private companion object { const val KEY = "ui" }
}
