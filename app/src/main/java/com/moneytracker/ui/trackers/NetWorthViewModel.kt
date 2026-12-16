package com.moneytracker.ui.trackers

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.moneytracker.data.local.AccountEntity
import com.moneytracker.data.local.HoldingEntity
import com.moneytracker.data.local.LendingEntity
import com.moneytracker.data.local.LoanEntity
import com.moneytracker.data.local.SipEntity
import com.moneytracker.data.local.TransactionEntity
import com.moneytracker.data.repo.StateKeys
import com.moneytracker.di.AppContainer
import com.moneytracker.domain.AccountSnapshot
import com.moneytracker.domain.BalanceCalculator
import com.moneytracker.domain.MoneyClock
import com.moneytracker.domain.model.AccountType
import com.moneytracker.domain.model.isSpendable
import com.moneytracker.domain.track.Lending
import com.moneytracker.domain.track.LendingEntry
import com.moneytracker.domain.track.LendingStanding
import com.moneytracker.domain.track.NetWorth
import com.moneytracker.domain.track.NetWorthLine
import com.moneytracker.domain.track.NetWorthParts
import com.moneytracker.ui.month.toLine
import java.time.YearMonth
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** One open lending with what has come back so far. */
data class LendingLine(
    val lending: LendingEntity,
    val standing: LendingStanding,
)

/** Every open lending's standing, from the entries that carry its id. */
internal fun lendingLines(lendings: List<LendingEntity>, transactions: List<TransactionEntity>): List<LendingLine> {
    val byLending = transactions.filter { it.lendingId != null }.groupBy { it.lendingId }
    return lendings.map { lending ->
        LendingLine(
            lending = lending,
            standing = Lending.standing(
                amountMinor = lending.amountMinor,
                theyOwe = lending.theyOwe,
                entries = byLending[lending.id].orEmpty().map { LendingEntry(it.inflow, it.amountMinor) },
            ),
        )
    }
}

/** Account balances, as every screen works them out: opening balance plus the ledger since. */
internal fun balancesOf(accounts: List<AccountEntity>, transactions: List<TransactionEntity>): Map<Long, Long> =
    BalanceCalculator.balances(
        accounts.map { AccountSnapshot(it.id, it.type, it.openingMinor, it.openingAt) },
        transactions.map { it.toLine() },
    )

/** Everything net worth adds up, from what the app already keeps. */
internal fun netWorthParts(
    accounts: List<AccountEntity>,
    transactions: List<TransactionEntity>,
    loans: List<LoanEntity>,
    sips: List<SipEntity>,
    holdings: List<HoldingEntity>,
    lendings: List<LendingLine>,
): NetWorthParts {
    val balances = balancesOf(accounts, transactions)
    fun sumOf(test: (AccountEntity) -> Boolean) = accounts.filter(test).sumOf { balances[it.id] ?: 0L }
    return NetWorthParts(
        spendableMinor = sumOf { it.type.isSpendable },
        parkedMinor = sumOf { it.type == AccountType.DEPOSIT },
        investmentsMinor = sips.sumOf { it.valueMinor },
        holdings = holdings.map { it.name to it.balanceMinor },
        lentMinor = lendings.filter { it.lending.theyOwe }.sumOf { it.standing.outstandingMinor },
        cardOwedMinor = sumOf { it.type == AccountType.CARD },
        loans = loans.map { it.name to standingOf(it).outstandingMinor },
        borrowedMinor = lendings.filterNot { it.lending.theyOwe }.sumOf { it.standing.outstandingMinor },
    )
}

/** Net worth and its month-end history, as one flow, saving this month's figure as it goes. */
internal fun netWorthFlow(container: AppContainer): Flow<Pair<NetWorthParts, Map<YearMonth, Long>>> = combine(
    combine(container.accounts.active, container.transactions.all) { a, t -> a to t },
    combine(container.trackers.loans, container.trackers.sips, container.trackers.holdings) { l, s, h -> Triple(l, s, h) },
    container.trackers.openLendings,
    container.state.observeWithPrefix(StateKeys.NET_WORTH_PREFIX),
) { (accounts, transactions), (loans, sips, holdings), lendings, stored ->
    val parts = netWorthParts(accounts, transactions, loans, sips, holdings, lendingLines(lendings, transactions))
    val history = NetWorth.parseHistory(stored.map { it.key to it.value }, StateKeys.NET_WORTH_PREFIX)
    val month = MoneyClock.monthOf(MoneyClock.now())
    val total = NetWorth.total(parts)
    // The month's figure is the last one seen in it, so the line has a point for every month
    // the app was opened in. Writing it here triggers one more read, which then finds it equal.
    if (accounts.isNotEmpty() && history[month] != total) {
        container.state.put(StateKeys.netWorthMonth(month), total.toString())
    }
    parts to history
}

data class NetWorthState(
    val totalMinor: Long = 0,
    val lines: List<NetWorthLine> = emptyList(),
    val changeThisMonthMinor: Long? = null,
    val changeThisYear: NetWorth.Change? = null,
    /** This year's month-end figures, the current month's live figure last. */
    val yearLine: List<Pair<YearMonth, Long>> = emptyList(),
    val month: YearMonth = MoneyClock.monthOf(MoneyClock.now()),
    val loaded: Boolean = false,
)

/** Everything you own, less what you owe, and how that has moved this year. */
class NetWorthViewModel(container: AppContainer) : ViewModel() {

    val state: StateFlow<NetWorthState> = netWorthFlow(container).map { (parts, history) ->
        val month = MoneyClock.monthOf(MoneyClock.now())
        val total = NetWorth.total(parts)
        NetWorthState(
            totalMinor = total,
            lines = NetWorth.lines(parts),
            changeThisMonthMinor = NetWorth.changeThisMonth(history, month, total),
            changeThisYear = NetWorth.changeThisYear(history, month, total),
            yearLine = NetWorth.yearLine(history, month, total),
            month = month,
            loaded = true,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), NetWorthState())
}
