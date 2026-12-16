package com.moneytracker.ui.trackers

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.moneytracker.data.local.GoalEntity
import com.moneytracker.data.local.HoldingEntity
import com.moneytracker.data.local.LoanEntity
import com.moneytracker.data.local.SipEntity
import com.moneytracker.data.local.TransactionEntity
import com.moneytracker.data.repo.StateKeys
import com.moneytracker.di.AppContainer
import com.moneytracker.domain.AccountSnapshot
import com.moneytracker.domain.BalanceCalculator
import com.moneytracker.domain.MoneyClock
import com.moneytracker.domain.model.AccountType
import com.moneytracker.domain.model.BillSchedule
import com.moneytracker.domain.model.MoveKind
import com.moneytracker.domain.model.TxKind
import com.moneytracker.domain.model.isSpendable
import com.moneytracker.domain.track.CardCycle
import com.moneytracker.domain.track.Committed
import com.moneytracker.domain.track.CommittedLine
import com.moneytracker.domain.track.LoanCalculator
import com.moneytracker.domain.track.LoanSchedule
import com.moneytracker.domain.track.LoanStanding
import com.moneytracker.domain.track.Lending
import com.moneytracker.domain.track.NetWorth
import com.moneytracker.domain.track.Passbook
import com.moneytracker.domain.track.Sip
import com.moneytracker.ui.month.toLine
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** One loan as the trackers list shows it. */
data class LoanLine(
    val loan: LoanEntity,
    val standing: LoanStanding,
    val clearsIn: YearMonth?,
)

/** The card bill as the trackers list shows it: what has built up, and whether it's covered. */
data class CardLine(
    val spentThisCycleMinor: Long,
    val limitMinor: Long?,
    val statementDay: Int,
    val dueDay: Int,
    val covered: Boolean,
)

/** Net worth as the trackers list shows it: the figure and how it moved this month. */
data class NetWorthLineSummary(val totalMinor: Long, val changeThisMonthMinor: Long?)

/** Lending as the trackers list shows it. */
data class LentSummary(val outMinor: Long, val people: Int, val oldestDays: Long?)

/** A SIP as the trackers list shows it: the figures, any months missed, and whether its value is old. */
data class SipSummary(val sip: SipEntity, val missedMonths: Int, val valueDaysOld: Long?)

/** A passbook balance as the trackers list shows it, and whether it's time to copy it again. */
data class HoldingSummary(val holding: HoldingEntity, val due: Boolean)

/** How a typed-in SIP value can get before the list asks for a new one. */
internal const val SIP_VALUE_STALE_DAYS = 30L

data class TrackersState(
    val committedMinor: Long = 0,
    /** Whether the plan already moves money to savings, so SIP trackers are not counted again. */
    val planSavesMoney: Boolean = false,
    val loans: List<LoanLine> = emptyList(),
    val card: CardLine? = null,
    val netWorth: NetWorthLineSummary? = null,
    val lent: LentSummary = LentSummary(0, 0, null),
    val sips: List<SipSummary> = emptyList(),
    val holdings: List<HoldingSummary> = emptyList(),
    val goals: List<GoalEntity> = emptyList(),
    val loaded: Boolean = false,
)

/** Whether [loan]'s EMI for the current month has been logged. */
internal fun paidThisMonth(loan: LoanEntity, transactions: List<TransactionEntity>, now: Long): Boolean {
    val month = MoneyClock.monthOf(now)
    return transactions.any {
        it.kind == TxKind.MOVE && it.moveKind == MoveKind.LOAN_PAYMENT &&
            it.counterparty == loan.name && MoneyClock.monthOf(it.occurredAt) == month
    }
}

internal fun standingOf(loan: LoanEntity): LoanStanding = LoanCalculator.standing(
    principalMinor = loan.principalMinor,
    annualPercent = loan.annualRatePercent,
    months = loan.months,
    emiMinor = loan.emiMinor,
    paymentsMade = loan.paymentsMade,
)

/**
 * The trackers list: what leaves every month before any spending, and one line for each thing
 * being tracked. Each line answers "where does it stand"; its own screen answers the rest.
 */
class TrackersViewModel(private val container: AppContainer) : ViewModel() {

    /** The cards' statement and due days, as the card bill screen saved them, kept current. */
    private val cardDays = container.state.observeWithPrefix("card_")
        .map { rows -> rows.associate { it.key to it.value } }

    private val base = combine(
        container.trackers.loans,
        container.accounts.active,
        container.transactions.all,
        combine(container.plan.bills, container.plan.moves) { b, m -> b to m },
        cardDays,
    ) { loans, accounts, transactions, (bills, moves), kv ->
        val now = MoneyClock.now()
        val today = MoneyClock.dateOf(now)

        val loanLines = loans.map { loan ->
            val standing = standingOf(loan)
            LoanLine(
                loan = loan,
                standing = standing,
                clearsIn = LoanSchedule.clearsIn(today, standing.paymentsLeft, paidThisMonth(loan, transactions, now)),
            )
        }

        val enabledMoves = moves.filter {
            it.enabled && it.moveKind != MoveKind.CARD_PAYMENT && it.moveKind != MoveKind.HUB_TO_SPEND
        }
        val planMovesLoanMoney = enabledMoves.any { it.moveKind == MoveKind.LOAN_PAYMENT }
        val committed = Committed.monthlyMinor(
            bills = bills.filter { it.enabled }.map { bill ->
                val monthly = when (bill.schedule) {
                    BillSchedule.DAY_OF_MONTH -> bill.amountMinor
                    BillSchedule.EVERY_N_DAYS ->
                        bill.everyNDays?.takeIf { it > 0 }?.let { bill.amountMinor * 30 / it } ?: bill.amountMinor
                }
                CommittedLine(
                    amountMinor = monthly,
                    peakAmountMinor = bill.peakAmountMinor,
                    peakMonths = bill.peakMonths?.split(',')?.mapNotNull { it.trim().toIntOrNull() }?.toSet().orEmpty(),
                )
            },
            moves = enabledMoves.map { CommittedLine(it.amountMinor) },
            loanEmisNotInPlan = if (planMovesLoanMoney) {
                emptyList()
            } else {
                loanLines.filter { it.standing.paymentsLeft > 0 }.map { it.loan.emiMinor }
            },
            monthNumber = today.monthValue,
        )

        val cardAccount = accounts.firstOrNull { it.type == AccountType.CARD }
        val card = cardAccount?.let { c ->
            val statementDay = kv[StateKeys.cardStatementDay(c.id)]?.toIntOrNull() ?: 25
            val dueDay = kv[StateKeys.cardDueDay(c.id)]?.toIntOrNull() ?: 5
            val cycle = CardCycle.cycleFor(today, statementDay, dueDay)
            val balances = BalanceCalculator.balances(
                accounts.map { AccountSnapshot(it.id, it.type, it.openingMinor, it.openingAt) },
                transactions.map { it.toLine() },
            )
            val owed = balances[c.id] ?: c.openingMinor
            val spendable = accounts.filter { it.type.isSpendable }.sumOf { balances[it.id] ?: it.openingMinor }
            CardLine(
                spentThisCycleMinor = transactions
                    .filter {
                        it.accountId == c.id && it.kind == TxKind.SPENDING &&
                            cycle.contains(MoneyClock.dateOf(it.occurredAt))
                    }
                    .sumOf { it.amountMinor },
                limitMinor = c.creditLimitMinor,
                statementDay = statementDay,
                dueDay = dueDay,
                covered = spendable >= owed,
            )
        }

        TrackersState(
            committedMinor = committed,
            planSavesMoney = enabledMoves.any { it.moveKind == MoveKind.SAVED },
            loans = loanLines,
            card = card,
            loaded = true,
        )
    }

    private val lent = combine(container.trackers.openLendings, container.transactions.all) { lendings, transactions ->
        val owed = lendingLines(lendings, transactions).filter { it.lending.theyOwe && !it.standing.cleared }
        LentSummary(
            outMinor = owed.sumOf { it.standing.outstandingMinor },
            people = owed.map { it.lending.person.trim().lowercase() }.distinct().size,
            oldestDays = Lending.oldestDays(
                owed.map { MoneyClock.dateOf(it.lending.startedAt) },
                MoneyClock.dateOf(MoneyClock.now()),
            ),
        )
    }

    private val saving = combine(
        container.trackers.sips,
        container.trackers.holdings,
        container.trackers.goals,
        container.transactions.all,
    ) { sips, holdings, goals, transactions ->
        val now = MoneyClock.now()
        val today = MoneyClock.dateOf(now)
        val month = MoneyClock.monthOf(now)
        Triple(
            sips.map { sip ->
                SipSummary(
                    sip = sip,
                    missedMonths = Sip.missed(sipPayments(sip, transactions), month, sip.monthsLeft).size,
                    valueDaysOld = sip.valueUpdatedAt.takeIf { it > 0 }
                        ?.let { ChronoUnit.DAYS.between(MoneyClock.dateOf(it), today) },
                )
            },
            holdings.map { h ->
                HoldingSummary(h, due = h.updatedAt <= 0 || Passbook.due(MoneyClock.dateOf(h.updatedAt), today))
            },
            goals,
        )
    }

    val state: StateFlow<TrackersState> = combine(
        base,
        netWorthFlow(container),
        lent,
        saving,
    ) { s, (parts, history), lentSummary, (sips, holdings, goals) ->
        val total = NetWorth.total(parts)
        s.copy(
            // A SIP the plan doesn't already move money for still leaves every month.
            committedMinor = s.committedMinor + if (s.planSavesMoney) {
                0L
            } else {
                sips.filter { !it.sip.archived && it.sip.monthsLeft > 0 }.sumOf { it.sip.monthlyMinor }
            },
            sips = sips,
            holdings = holdings,
            goals = goals,
            netWorth = NetWorthLineSummary(
                totalMinor = total,
                changeThisMonthMinor = NetWorth.changeThisMonth(history, MoneyClock.monthOf(MoneyClock.now()), total),
            ),
            lent = lentSummary,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TrackersState())
}
