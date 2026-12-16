package com.moneytracker.ui.trackers

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.room.withTransaction
import com.moneytracker.data.local.AccountEntity
import com.moneytracker.data.local.SipEntity
import com.moneytracker.data.local.TransactionEntity
import com.moneytracker.di.AppContainer
import com.moneytracker.domain.Money
import com.moneytracker.domain.MoneyClock
import com.moneytracker.domain.model.AccountType
import com.moneytracker.domain.model.MoveKind
import com.moneytracker.domain.model.TxKind
import com.moneytracker.domain.model.TxSource
import com.moneytracker.domain.model.isSpendable
import com.moneytracker.domain.track.Sip
import com.moneytracker.domain.track.SipMonth
import com.moneytracker.domain.track.SipPayment
import java.time.YearMonth
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Whether [tx] is one of the SIP called [name]'s instalments: money saved out of an account to
 * nowhere the app holds, named after the SIP. It lowers the balance without counting as spending.
 */
internal fun isSipInstalment(tx: TransactionEntity, name: String): Boolean =
    tx.kind == TxKind.MOVE && tx.moveKind == MoveKind.SAVED && tx.counterAccountId == null && tx.counterparty == name

/** A SIP's instalments, read from the ledger. */
internal fun sipPayments(sip: SipEntity, transactions: List<TransactionEntity>): List<SipPayment> =
    transactions.filter { isSipInstalment(it, sip.name) }
        .map { SipPayment(MoneyClock.monthOf(it.occurredAt), it.amountMinor) }

/** Months still to go in the plan; a SIP with none left can't miss a month. */
internal val SipEntity.monthsLeft: Int get() = (monthsPlanned - monthsPaid).coerceAtLeast(0)

/** The name a removed SIP's instalments are given, so a new SIP of the same name starts afresh. */
internal fun removedSipName(name: String): String = "$name (SIP removed)"

/** The account a SIP's instalments leave from. */
internal fun sipPayFrom(sip: SipEntity, accounts: List<AccountEntity>): AccountEntity? =
    accounts.firstOrNull { it.id == sip.fromAccountId }
        ?: accounts.firstOrNull { it.type == AccountType.HUB }
        ?: accounts.firstOrNull { it.type.isSpendable }

/** Every write to a SIP and its instalments, so two taps can't log the same month twice. */
private val sipWrites = Mutex()

/**
 * Writes an edit ([after] set) or a delete ([after] null) made in Activity, and keeps any SIP whose
 * instalment the row was, or now is, in step with the ledger: its paid months, what went in and
 * its value follow the change. Without this, deleting an instalment would put the money back in
 * the account while the SIP still counted it, and net worth would hold it twice.
 */
internal suspend fun writeKeepingSipsInStep(
    container: AppContainer,
    before: TransactionEntity?,
    after: TransactionEntity?,
) {
    sipWrites.withLock {
        container.db.withTransaction {
            val sips = container.trackers.allSips().filter { !it.archived }
            val months = mutableMapOf<Long, Int>()
            val amounts = mutableMapOf<Long, Long>()
            fun count(tx: TransactionEntity?, sign: Int) {
                if (tx == null) return
                val sip = sips.firstOrNull { isSipInstalment(tx, it.name) } ?: return
                months[sip.id] = (months[sip.id] ?: 0) + sign
                amounts[sip.id] = (amounts[sip.id] ?: 0L) + sign * tx.amountMinor
            }
            count(before, -1)
            count(after, +1)
            when {
                after != null -> container.transactions.save(after)
                before != null -> container.transactions.delete(before)
            }
            sips.forEach { sip ->
                val m = months[sip.id] ?: 0
                val a = amounts[sip.id] ?: 0L
                if (m == 0 && a == 0L) return@forEach
                val paid = (sip.monthsPaid + m).coerceAtLeast(0)
                container.trackers.save(
                    sip.copy(
                        monthsPaid = paid,
                        monthsPlanned = maxOf(sip.monthsPlanned, paid),
                        investedMinor = (sip.investedMinor + a).coerceAtLeast(0),
                        valueMinor = (sip.valueMinor + a).coerceAtLeast(0),
                    ),
                )
            }
        }
    }
}

data class SipScreenState(
    val sip: SipEntity? = null,
    val year: List<SipMonth> = emptyList(),
    /** Months that passed with nothing going in, oldest first. */
    val missed: List<YearMonth> = emptyList(),
    val paidThisMonth: Boolean = false,
    val thisMonth: YearMonth = MoneyClock.monthOf(MoneyClock.now()),
    val payFrom: AccountEntity? = null,
    val loaded: Boolean = false,
)

/** One SIP: planned against actual, logging the month's instalment, and typing in its value. */
class SipViewModel(private val container: AppContainer, private val sipId: Long) : ViewModel() {

    /** The value being typed, while "Update what it is worth" is open. */
    val worth = MutableStateFlow<String?>(null)

    val state: StateFlow<SipScreenState> = combine(
        container.trackers.sips,
        container.transactions.all,
        container.accounts.active,
    ) { sips, transactions, accounts ->
        val sip = sips.firstOrNull { it.id == sipId } ?: return@combine SipScreenState(loaded = true)
        val month = MoneyClock.monthOf(MoneyClock.now())
        val payments = sipPayments(sip, transactions)
        SipScreenState(
            sip = sip,
            year = Sip.year(payments, month, sip.monthsLeft),
            missed = Sip.missed(payments, month, sip.monthsLeft),
            paidThisMonth = Sip.paidIn(payments, month),
            thisMonth = month,
            payFrom = sipPayFrom(sip, accounts),
            loaded = true,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SipScreenState())

    /** Logs this month's instalment. */
    fun log() = instalment(catchUp = false)

    /** Puts in the oldest missed month's instalment, dated in that month so the gap closes. */
    fun catchUp() = instalment(catchUp = true)

    /** True while an instalment is being written, so a second tap is dropped rather than queued. */
    private var writing = false

    private fun instalment(catchUp: Boolean) {
        val from = state.value.payFrom ?: return
        if (writing) return
        writing = true
        viewModelScope.launch {
            try {
                sipWrites.withLock {
                    // Read it again: a second tap can arrive before the screen shows the first one.
                    val sip = container.trackers.allSips().firstOrNull { it.id == sipId && !it.archived } ?: return@withLock
                    if (sip.monthlyMinor <= 0) return@withLock
                    val now = MoneyClock.now()
                    val month = MoneyClock.monthOf(now)
                    val payments = sipPayments(sip, container.transactions.allNow())
                    val occurredAt = if (catchUp) {
                        val gap = Sip.missed(payments, month, sip.monthsLeft).firstOrNull() ?: return@withLock
                        MoneyClock.startOfDay(MoneyClock.clampDay(gap, sip.onDay)) + NOON
                    } else {
                        if (Sip.paidIn(payments, month)) return@withLock
                        now
                    }
                    container.db.withTransaction {
                        container.transactions.save(
                            TransactionEntity(
                                kind = TxKind.MOVE,
                                amountMinor = sip.monthlyMinor,
                                accountId = from.id,
                                moveKind = MoveKind.SAVED,
                                counterparty = sip.name,
                                note = if (catchUp) "SIP, caught up later" else "SIP",
                                occurredAt = occurredAt,
                                source = TxSource.MANUAL,
                                createdAt = now,
                            ),
                        )
                        val paid = sip.monthsPaid + 1
                        container.trackers.save(
                            sip.copy(
                                monthsPaid = paid,
                                monthsPlanned = maxOf(sip.monthsPlanned, paid),
                                investedMinor = sip.investedMinor + sip.monthlyMinor,
                                // The money moved from the account into the fund, so it is still yours:
                                // the value rises by what went in until a new figure is typed.
                                valueMinor = sip.valueMinor + sip.monthlyMinor,
                            ),
                        )
                    }
                }
            } finally {
                writing = false
            }
        }
    }

    fun startWorth() {
        worth.value = ""
    }

    fun typeWorth(value: String) {
        worth.value = value.filter { it.isDigit() }.take(10)
    }

    fun cancelWorth() {
        worth.value = null
    }

    fun saveWorth() {
        val value = Money.parse(worth.value ?: return)?.takeIf { it >= 0 } ?: return
        viewModelScope.launch {
            sipWrites.withLock {
                val sip = container.trackers.allSips().firstOrNull { it.id == sipId } ?: return@withLock
                container.trackers.save(sip.copy(valueMinor = value, valueUpdatedAt = MoneyClock.now()))
            }
            worth.value = null
        }
    }

    private companion object {
        const val NOON = 12 * 60 * 60 * 1000L
    }
}

/** What the SIP form holds while it is being typed. Amounts are rupees as typed. */
data class SipForm(
    val id: Long = 0,
    val name: String = "",
    val monthly: String = "",
    val onDay: Int = 5,
    val monthsPlanned: Int = 12,
    val monthsPaid: Int = 0,
    val invested: String = "",
    val worth: String = "",
    val fromAccountId: Long? = null,
)

/** Adding or changing a SIP. */
class SipEditorViewModel(private val container: AppContainer, private val sipId: Long?) : ViewModel() {

    val form = MutableStateFlow(SipForm())
    private var existing: SipEntity? = null

    /** False until the SIP being changed has loaded, so Save can't add a second one. */
    val loaded = MutableStateFlow(sipId == null)

    val accounts: StateFlow<List<AccountEntity>> = container.accounts.active
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** The other SIPs' names, so two can't share one: instalments are matched by name. */
    val otherNames: StateFlow<Set<String>> = container.trackers.sips
        .map { list -> list.filter { it.id != sipId }.map { it.name.trim().lowercase() }.toSet() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    init {
        if (sipId != null) {
            viewModelScope.launch {
                val sip = container.trackers.allSips().firstOrNull { it.id == sipId } ?: return@launch
                existing = sip
                form.value = SipForm(
                    id = sip.id,
                    name = sip.name,
                    monthly = (sip.monthlyMinor / 100).toString(),
                    onDay = sip.onDay,
                    monthsPlanned = sip.monthsPlanned,
                    monthsPaid = sip.monthsPaid,
                    invested = (sip.investedMinor / 100).toString(),
                    worth = (sip.valueMinor / 100).toString(),
                    fromAccountId = sip.fromAccountId,
                )
                loaded.value = true
            }
        }
    }

    fun update(transform: (SipForm) -> SipForm) {
        form.value = transform(form.value)
    }

    fun canSave(f: SipForm, taken: Set<String>): Boolean =
        (Money.parse(f.monthly) ?: 0) > 0 && f.name.trim().ifEmpty { "SIP" }.lowercase() !in taken

    /** What has gone in so far when the field is left empty: one instalment a month paid. */
    fun impliedInvestedMinor(f: SipForm): Long = (Money.parse(f.monthly) ?: 0) * f.monthsPaid

    /** Set from the first tap on Save until the screen leaves, so a second tap can't add a second SIP. */
    private var saving = false

    fun save(onSaved: (Long) -> Unit) {
        val f = form.value
        if (saving || !loaded.value || !canSave(f, otherNames.value)) return
        val monthly = Money.parse(f.monthly) ?: return
        saving = true
        val invested = Money.parse(f.invested) ?: impliedInvestedMinor(f)
        val typedWorth = Money.parse(f.worth)
        val name = f.name.trim().ifEmpty { "SIP" }
        viewModelScope.launch {
            var savedId = 0L
            sipWrites.withLock {
                val all = container.trackers.allSips()
                val before = existing?.let { e -> all.firstOrNull { it.id == e.id } }
                if (f.id != 0L && before == null) return@withLock
                // Check the name against the table itself: the list on screen can lag a save.
                if (all.any { it.id != f.id && !it.archived && it.name.trim().equals(name, ignoreCase = true) }) return@withLock
                val worthMinor = typedWorth ?: before?.valueMinor ?: invested
                val sip = SipEntity(
                    id = f.id,
                    name = name,
                    monthlyMinor = monthly,
                    onDay = f.onDay.coerceIn(1, 31),
                    monthsPlanned = maxOf(f.monthsPlanned, f.monthsPaid, 1),
                    monthsPaid = f.monthsPaid.coerceAtLeast(0),
                    investedMinor = invested,
                    valueMinor = worthMinor,
                    valueUpdatedAt = when {
                        typedWorth != null && typedWorth != before?.valueMinor -> MoneyClock.now()
                        else -> before?.valueUpdatedAt ?: 0L
                    },
                    // The form shows the first account as chosen when none was picked; save that one.
                    fromAccountId = f.fromAccountId ?: accounts.value.firstOrNull { it.type.isSpendable }?.id,
                )
                container.db.withTransaction {
                    val id = container.trackers.save(sip)
                    savedId = if (f.id == 0L) id else f.id
                    // Instalments are matched by name, so a renamed SIP takes its history with it.
                    if (before != null && before.name != name) {
                        container.transactions.allNow()
                            .filter { isSipInstalment(it, before.name) }
                            .forEach { container.transactions.save(it.copy(counterparty = name)) }
                    }
                }
            }
            if (savedId != 0L) onSaved(savedId) else saving = false
        }
    }

    /**
     * Removes the SIP. The instalments stay in activity, because that money really did move, but
     * under another name, so a new SIP called the same doesn't take on their history.
     */
    fun delete(onDone: () -> Unit) {
        val id = form.value.id.takeIf { it != 0L } ?: return
        if (saving) return
        saving = true
        viewModelScope.launch {
            sipWrites.withLock {
                val sip = container.trackers.allSips().firstOrNull { it.id == id } ?: return@withLock
                container.db.withTransaction {
                    container.transactions.allNow()
                        .filter { isSipInstalment(it, sip.name) }
                        .forEach { container.transactions.save(it.copy(counterparty = removedSipName(sip.name))) }
                    container.trackers.delete(sip)
                }
            }
            onDone()
        }
    }
}
