package com.moneytracker.ui.trackers

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.room.withTransaction
import com.moneytracker.data.local.AccountEntity
import com.moneytracker.data.local.LendingEntity
import com.moneytracker.data.local.TransactionEntity
import com.moneytracker.di.AppContainer
import com.moneytracker.domain.Money
import com.moneytracker.domain.MoneyClock
import com.moneytracker.domain.model.AccountType
import com.moneytracker.domain.model.TxKind
import com.moneytracker.domain.model.TxSource
import com.moneytracker.domain.model.isSpendable
import com.moneytracker.domain.track.Lending
import com.moneytracker.domain.track.LendingEntry
import com.moneytracker.domain.track.LendingStanding
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class LendingState(
    val owedToYou: List<LendingLine> = emptyList(),
    val youOwe: List<LendingLine> = emptyList(),
    /** What people still owe you, all together. */
    val outMinor: Long = 0,
    val oldestDays: Long? = null,
    val cardOwes: Boolean = false,
    val hasLoan: Boolean = false,
    val loaded: Boolean = false,
) {
    val people: Int get() = owedToYou.filter { !it.standing.cleared }.map { it.lending.person.trim().lowercase() }.distinct().size
}

/** The account a lending's money moves through when none was picked: the hub, else any spendable. */
internal fun lendingAccount(lending: LendingEntity, accounts: List<AccountEntity>): AccountEntity? =
    accounts.firstOrNull { it.id == lending.accountId }
        ?: accounts.firstOrNull { it.type == AccountType.HUB }
        ?: accounts.firstOrNull { it.type.isSpendable }

/**
 * A pass-through entry for a lending. Pass-through is the kind the ledger already has for money
 * that is not yours to spend, so balances move and the month's spending never does.
 */
internal fun lendingEntry(lending: LendingEntity, accountId: Long, amountMinor: Long, inflow: Boolean, at: Long) =
    TransactionEntity(
        kind = TxKind.PASS_THROUGH,
        amountMinor = amountMinor,
        accountId = accountId,
        inflow = inflow,
        occurredAt = at,
        counterparty = lending.person,
        note = lending.what,
        source = TxSource.MANUAL,
        createdAt = at,
        lendingId = lending.id,
    )

/** Who owes you, and whom you owe. */
class LendingViewModel(private val container: AppContainer) : ViewModel() {

    val state: StateFlow<LendingState> = combine(
        container.trackers.openLendings,
        container.transactions.all,
        container.accounts.active,
        container.trackers.loans,
    ) { lendings, transactions, accounts, loans ->
        val lines = lendingLines(lendings, transactions)
        val owed = lines.filter { it.lending.theyOwe }
        val today = MoneyClock.dateOf(MoneyClock.now())
        val balances = balancesOf(accounts, transactions)
        LendingState(
            owedToYou = owed,
            youOwe = lines.filter { !it.lending.theyOwe },
            outMinor = owed.sumOf { it.standing.outstandingMinor },
            oldestDays = Lending.oldestDays(
                owed.filter { !it.standing.cleared }.map { MoneyClock.dateOf(it.lending.startedAt) },
                today,
            ),
            cardOwes = accounts.any { it.type == AccountType.CARD && (balances[it.id] ?: 0) > 0 },
            hasLoan = loans.any { standingOf(it).outstandingMinor > 0 },
            loaded = true,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LendingState())

    /** The rest came back (or you paid the rest): log it, and close the lending. */
    fun settle(line: LendingLine) {
        viewModelScope.launch { settleLending(container, line.lending.id) }
    }
}

/**
 * Every write that logs money against a lending goes through this lock, and reads the lending
 * fresh from the database first, so a second tap before the screen updates logs nothing twice.
 */
private val lendingWrites = Mutex()

private suspend fun standingNow(container: AppContainer, lending: LendingEntity): LendingStanding =
    Lending.standing(
        amountMinor = lending.amountMinor,
        theyOwe = lending.theyOwe,
        entries = container.transactions.byLending(lending.id).map { LendingEntry(it.inflow, it.amountMinor) },
    )

/** Logs whatever is still out as having come back, then marks the lending settled. */
internal suspend fun settleLending(container: AppContainer, lendingId: Long): Unit = lendingWrites.withLock {
    val lending = container.trackers.lending(lendingId)?.takeIf { it.settledAt == null } ?: return@withLock
    val standing = standingNow(container, lending)
    val now = MoneyClock.now()
    val account = lendingAccount(lending, container.accounts.activeNow())
    container.db.withTransaction {
        if (standing.outstandingMinor > 0 && account != null) {
            container.transactions.save(
                lendingEntry(lending, account.id, standing.outstandingMinor, inflow = lending.theyOwe, at = now),
            )
        }
        container.trackers.save(lending.copy(settledAt = now))
    }
    Unit
}

/** The message a nudge offers to send, in the user's own share sheet. */
internal fun nudgeText(line: LendingLine): String {
    val what = line.lending.what?.takeIf { it.isNotBlank() }?.let { " for $it" }.orEmpty()
    return "Hi ${line.lending.person}, just a reminder about the ${Money.format(line.standing.outstandingMinor)}$what."
}

data class LendingForm(
    val person: String = "",
    val what: String = "",
    val amount: String = "",
    val theyOwe: Boolean = true,
    /** Null: the payment is already in activity, so nothing new is logged. */
    val accountId: Long? = null,
    val alreadyLogged: Boolean = false,
    val cameBack: String = "",
)

data class LendingEditorState(
    val form: LendingForm = LendingForm(),
    val existing: LendingEntity? = null,
    val standing: LendingStanding? = null,
    val accounts: List<AccountEntity> = emptyList(),
    val loaded: Boolean = false,
)

/** Adding a lending, or changing one: what was agreed, and logging money as it comes back. */
class LendingEditorViewModel(private val container: AppContainer, private val lendingId: Long?) : ViewModel() {

    private val form = MutableStateFlow(LendingForm())
    private var formLoaded = false

    val state: StateFlow<LendingEditorState> = combine(
        form.asStateFlow(),
        container.trackers.openLendings,
        container.transactions.all,
        container.accounts.active,
    ) { f, lendings, transactions, accounts ->
        val spendable = accounts.filter { it.type.isSpendable }
        val existing = lendingId?.let { id -> lendings.firstOrNull { it.id == id } }
        if (!formLoaded) {
            formLoaded = true
            if (existing != null) {
                form.value = LendingForm(
                    person = existing.person,
                    what = existing.what.orEmpty(),
                    amount = (existing.amountMinor / 100).toString(),
                    theyOwe = existing.theyOwe,
                    accountId = existing.accountId,
                )
            } else {
                val hub = spendable.firstOrNull { it.type == AccountType.HUB } ?: spendable.firstOrNull()
                form.value = f.copy(accountId = hub?.id)
            }
        }
        LendingEditorState(
            form = form.value,
            existing = existing,
            standing = existing?.let { lendingLines(listOf(it), transactions).single().standing },
            accounts = spendable,
            loaded = true,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LendingEditorState())

    fun update(transform: (LendingForm) -> LendingForm) {
        form.value = transform(form.value)
    }

    fun canSave(f: LendingForm): Boolean =
        f.person.isNotBlank() && (Money.parse(f.amount) ?: 0) > 0 &&
            if (lendingId != null) state.value.existing != null else (f.alreadyLogged || f.accountId != null)

    /** Saves the lending and, for a new one, the payment that opened it. */
    fun save(onSaved: () -> Unit) {
        val f = form.value
        if (!canSave(f)) return
        val amount = Money.parse(f.amount) ?: return
        viewModelScope.launch {
            val now = MoneyClock.now()
            val existing = lendingId?.let { container.trackers.lending(it) }
            if (lendingId != null && existing == null) return@launch
            if (existing == null) {
                val draft = LendingEntity(
                    person = f.person.trim(),
                    what = f.what.trim().ifBlank { null },
                    theyOwe = f.theyOwe,
                    amountMinor = amount,
                    startedAt = now,
                    accountId = if (f.alreadyLogged) null else f.accountId,
                )
                val id = container.trackers.save(draft)
                val saved = draft.copy(id = id)
                if (!f.alreadyLogged) {
                    f.accountId?.let { account ->
                        // Lending money out is money leaving; borrowing is money arriving.
                        container.transactions.save(lendingEntry(saved, account, amount, inflow = !f.theyOwe, at = now))
                    }
                }
            } else {
                lendingWrites.withLock {
                    container.db.withTransaction {
                        // Read it again under the lock, so a settle that just ran is not undone.
                        val current = container.trackers.lending(existing.id) ?: return@withTransaction
                        val updated = current.copy(person = f.person.trim(), what = f.what.trim().ifBlank { null }, amountMinor = amount)
                        container.trackers.save(updated)
                        // Keep the payment that opened it in step, when there is exactly one.
                        val opening = container.transactions.byLending(current.id).filter { it.inflow != current.theyOwe }
                        opening.singleOrNull()?.let { tx ->
                            container.transactions.save(tx.copy(amountMinor = amount, counterparty = updated.person, note = updated.what))
                        }
                        Unit
                    }
                }
            }
            onSaved()
        }
    }

    /**
     * Logs part of it coming back. When that clears it, the lending is closed and [onSettled]
     * leaves the editor, since a settled lending is no longer on the list.
     */
    fun logCameBack(onSettled: () -> Unit) {
        val id = state.value.existing?.id ?: return
        val amount = Money.parse(form.value.cameBack)?.takeIf { it > 0 } ?: return
        viewModelScope.launch {
            val settled = lendingWrites.withLock {
                val existing = container.trackers.lending(id)?.takeIf { it.settledAt == null } ?: return@withLock false
                val account = lendingAccount(existing, container.accounts.activeNow()) ?: return@withLock false
                form.value = form.value.copy(cameBack = "")
                val before = standingNow(container, existing)
                val now = MoneyClock.now()
                container.db.withTransaction {
                    container.transactions.save(lendingEntry(existing, account.id, amount, inflow = existing.theyOwe, at = now))
                    if (before.backMinor + amount >= before.amountMinor) {
                        container.trackers.save(existing.copy(settledAt = now))
                    }
                }
                before.backMinor + amount >= before.amountMinor
            }
            if (settled) onSettled()
        }
    }

    fun settle(onDone: () -> Unit) {
        val id = state.value.existing?.id ?: return
        viewModelScope.launch {
            settleLending(container, id)
            onDone()
        }
    }

    /** Removes the lending and the entries it added, so balances go back to how they were. */
    fun delete(onDone: () -> Unit) {
        val existing = state.value.existing ?: return
        viewModelScope.launch {
            lendingWrites.withLock {
                container.db.withTransaction {
                    container.transactions.byLending(existing.id).forEach { container.transactions.delete(it) }
                    container.trackers.delete(existing)
                }
            }
            onDone()
        }
    }
}
