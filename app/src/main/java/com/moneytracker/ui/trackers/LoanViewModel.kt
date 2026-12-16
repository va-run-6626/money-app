package com.moneytracker.ui.trackers

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.moneytracker.data.local.AccountEntity
import com.moneytracker.data.local.LoanEntity
import com.moneytracker.data.local.TransactionEntity
import com.moneytracker.di.AppContainer
import com.moneytracker.domain.Money
import com.moneytracker.domain.MoneyClock
import com.moneytracker.domain.model.AccountType
import com.moneytracker.domain.model.MoveKind
import com.moneytracker.domain.model.TxKind
import com.moneytracker.domain.model.TxSource
import com.moneytracker.domain.model.isSpendable
import com.moneytracker.domain.track.LoanCalculator
import com.moneytracker.domain.track.LoanSchedule
import com.moneytracker.domain.track.LoanStanding
import com.moneytracker.domain.track.Payoff
import java.time.YearMonth
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import androidx.room.withTransaction
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class LoanScreenState(
    val loan: LoanEntity? = null,
    val standing: LoanStanding? = null,
    /** What is owed after each payment, from the day of borrowing to the last EMI. */
    val curve: List<Long> = emptyList(),
    val firstMonth: YearMonth? = null,
    val clearsIn: YearMonth? = null,
    val paidThisMonth: Boolean = false,
    val thisMonth: YearMonth = MoneyClock.monthOf(MoneyClock.now()),
    /** The account the EMI is logged from. */
    val payFrom: AccountEntity? = null,
    val extraMinor: Long = 0,
    val payoff: Payoff? = null,
    val loaded: Boolean = false,
)

/** One loan: where it stands, what a little more each month would do, and logging the EMI. */
class LoanViewModel(private val container: AppContainer, private val loanId: Long) : ViewModel() {

    private val extra = MutableStateFlow(0L)

    val state: StateFlow<LoanScreenState> = combine(
        container.trackers.loans,
        container.transactions.all,
        container.accounts.active,
        extra,
    ) { loans, transactions, accounts, extraMinor ->
        val loan = loans.firstOrNull { it.id == loanId } ?: return@combine LoanScreenState(loaded = true)
        val now = MoneyClock.now()
        val today = MoneyClock.dateOf(now)
        val standing = standingOf(loan)
        val paid = paidThisMonth(loan, transactions, now)
        LoanScreenState(
            loan = loan,
            standing = standing,
            curve = LoanSchedule.owedCurve(loan.principalMinor, loan.annualRatePercent, loan.months, loan.emiMinor),
            firstMonth = LoanSchedule.firstPayment(today, standing.paymentsMade, paid),
            clearsIn = LoanSchedule.clearsIn(today, standing.paymentsLeft, paid),
            paidThisMonth = paid,
            thisMonth = YearMonth.from(today),
            payFrom = payFrom(loan, accounts),
            extraMinor = extraMinor,
            payoff = if (extraMinor > 0) {
                LoanCalculator.payoffWithExtra(
                    outstandingMinor = standing.outstandingMinor,
                    annualPercent = loan.annualRatePercent,
                    emiMinor = loan.emiMinor,
                    extraMinor = extraMinor,
                    paymentsLeft = standing.paymentsLeft,
                )
            } else {
                null
            },
            loaded = true,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LoanScreenState())

    fun stepExtra(up: Boolean) {
        extra.value = (extra.value + if (up) STEP else -STEP).coerceIn(0, MAX_EXTRA)
    }

    private val emiWrites = Mutex()

    /**
     * Logs this month's EMI: a loan-payment move out of the account it leaves from, which
     * lowers that balance without counting as spending, and one more payment on the loan.
     */
    fun logEmi() {
        val current = state.value
        val loan = current.loan ?: return
        val from = current.payFrom ?: return
        if (current.paidThisMonth || (current.standing?.paymentsLeft ?: 0) <= 0) return
        viewModelScope.launch {
            emiWrites.withLock {
                // Read it again: a second tap can arrive before the screen shows the first one.
                val now = MoneyClock.now()
                val fresh = container.trackers.allLoans().firstOrNull { it.id == loan.id } ?: return@withLock
                if (fresh.paymentsMade >= fresh.months) return@withLock
                if (paidThisMonth(fresh, container.transactions.allNow(), now)) return@withLock
                container.db.withTransaction {
                    logEmiNow(fresh, from.id, now)
                }
            }
        }
    }


    private suspend fun logEmiNow(loan: LoanEntity, fromId: Long, now: Long) {
        container.transactions.save(
            TransactionEntity(
                kind = TxKind.MOVE,
                amountMinor = loan.emiMinor,
                accountId = fromId,
                moveKind = MoveKind.LOAN_PAYMENT,
                counterparty = loan.name,
                occurredAt = now,
                source = TxSource.MANUAL,
                createdAt = now,
            ),
        )
        container.trackers.save(loan.copy(paymentsMade = (loan.paymentsMade + 1).coerceAtMost(loan.months)))
    }

    private fun payFrom(loan: LoanEntity, accounts: List<AccountEntity>): AccountEntity? =
        accounts.firstOrNull { it.id == loan.fromAccountId }
            ?: accounts.firstOrNull { it.type == AccountType.HUB }
            ?: accounts.firstOrNull { it.type.isSpendable }

    private companion object {
        const val STEP = 500_00L
        const val MAX_EXTRA = 1_00_000_00L
    }
}

/** What the loan form holds while it is being typed. Amounts are rupees as typed. */
data class LoanForm(
    val id: Long = 0,
    val name: String = "",
    val borrowed: String = "",
    val rate: String = "",
    val months: String = "",
    val emi: String = "",
    val emiDay: Int = 5,
    val paymentsMade: Int = 0,
    val fromAccountId: Long? = null,
)

/** Adding or changing a loan. Nothing is saved until every figure reads as a number. */
class LoanEditorViewModel(private val container: AppContainer, private val loanId: Long?) : ViewModel() {

    val form = MutableStateFlow(LoanForm())
    val accounts: StateFlow<List<AccountEntity>> = container.accounts.active
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        if (loanId != null) {
            viewModelScope.launch {
                val loan = container.trackers.allLoans().firstOrNull { it.id == loanId } ?: return@launch
                form.value = LoanForm(
                    id = loan.id,
                    name = loan.name,
                    borrowed = (loan.principalMinor / 100).toString(),
                    rate = loan.annualRatePercent.toString().removeSuffix(".0"),
                    months = loan.months.toString(),
                    emi = (loan.emiMinor / 100).toString(),
                    emiDay = loan.emiDay,
                    paymentsMade = loan.paymentsMade,
                    fromAccountId = loan.fromAccountId,
                )
            }
        }
    }

    fun update(transform: (LoanForm) -> LoanForm) {
        form.value = transform(form.value)
    }

    /** The EMI the bank would quote for what has been typed so far, or null while it's incomplete. */
    fun quotedEmiMinor(f: LoanForm = form.value): Long? {
        val borrowed = Money.parse(f.borrowed) ?: return null
        val rate = f.rate.toDoubleOrNull() ?: return null
        val months = f.months.toIntOrNull()?.takeIf { it > 0 } ?: return null
        // Banks state an EMI in whole rupees, rounded up so the last payment is never short.
        return LoanCalculator.emi(borrowed, rate, months).takeIf { it > 0 }?.let { Math.floorDiv(it + 99, 100L) * 100 }
    }

    /** Saves the loan and hands back its id, or null when a figure is missing. */
    fun save(onSaved: (Long) -> Unit) {
        val f = form.value
        val borrowed = Money.parse(f.borrowed)?.takeIf { it > 0 } ?: return
        val rate = f.rate.toDoubleOrNull()?.takeIf { it >= 0 } ?: return
        val months = f.months.toIntOrNull()?.takeIf { it in 1..600 } ?: return
        val emi = Money.parse(f.emi)?.takeIf { it > 0 } ?: quotedEmiMinor(f) ?: return
        val name = f.name.trim().ifEmpty { "Loan" }
        viewModelScope.launch {
            val loan = LoanEntity(
                id = f.id,
                name = name,
                principalMinor = borrowed,
                annualRatePercent = rate,
                months = months,
                emiMinor = emi,
                emiDay = f.emiDay.coerceIn(1, 31),
                paymentsMade = f.paymentsMade.coerceIn(0, months),
                fromAccountId = f.fromAccountId,
            )
            val id = container.trackers.save(loan)
            onSaved(if (f.id != 0L) f.id else id)
        }
    }

    fun delete(onDone: () -> Unit) {
        val id = form.value.id.takeIf { it != 0L } ?: return
        viewModelScope.launch {
            container.trackers.allLoans().firstOrNull { it.id == id }?.let { container.trackers.delete(it) }
            onDone()
        }
    }
}
