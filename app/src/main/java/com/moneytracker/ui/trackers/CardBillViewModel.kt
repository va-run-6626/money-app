package com.moneytracker.ui.trackers

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.moneytracker.data.local.AccountEntity
import com.moneytracker.data.repo.StateKeys
import com.moneytracker.di.AppContainer
import com.moneytracker.domain.AccountSnapshot
import com.moneytracker.domain.BalanceCalculator
import com.moneytracker.domain.MoneyClock
import com.moneytracker.domain.model.AccountType
import com.moneytracker.domain.model.TxKind
import com.moneytracker.domain.model.isSpendable
import com.moneytracker.domain.track.BillingCycle
import com.moneytracker.domain.track.CardCycle
import com.moneytracker.ui.month.toLine
import java.time.LocalDate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** One past bill: when it was cut, and what it came to. */
data class PastBill(val statement: LocalDate, val amountMinor: Long)

data class CardBillState(
    val card: AccountEntity? = null,
    val cycle: BillingCycle? = null,
    val spentThisCycleMinor: Long = 0,
    val owedNowMinor: Long = 0,
    val limitMinor: Long? = null,
    val statementDay: Int = 25,
    val dueDay: Int = 5,
    /** What is sitting in the accounts the bill could be paid from. */
    val spendableMinor: Long = 0,
    val history: List<PastBill> = emptyList(),
    val loaded: Boolean = false,
) {
    val today: LocalDate get() = MoneyClock.dateOf(MoneyClock.now())
    val coveredByCash: Boolean get() = spendableMinor >= owedNowMinor
    val averageBillMinor: Long
        get() = if (history.isEmpty()) 0 else history.sumOf { it.amountMinor } / history.size
}

/**
 * This month's card bill, before it arrives. The question it answers is not "what did I spend"
 * but "what will I owe on the fifth, and is the money for it there" — which is a different
 * window of days and a different figure.
 */
class CardBillViewModel(private val container: AppContainer) : ViewModel() {

    private val days = MutableStateFlow(25 to 5)

    val state: StateFlow<CardBillState> = combine(
        container.accounts.active,
        container.transactions.all,
        days,
    ) { accounts, transactions, (statementDay, dueDay) ->
        val card = accounts.firstOrNull { it.type == AccountType.CARD }
            ?: return@combine CardBillState(loaded = true)

        val today = MoneyClock.dateOf(MoneyClock.now())
        val cycle = CardCycle.cycleFor(today, statementDay, dueDay)
        val onCard = transactions.filter { it.accountId == card.id && it.kind == TxKind.SPENDING }

        val balances = BalanceCalculator.balances(
            accounts.map { AccountSnapshot(it.id, it.type, it.openingMinor, it.openingAt) },
            transactions.map { it.toLine() },
        )

        CardBillState(
            card = card,
            cycle = cycle,
            spentThisCycleMinor = onCard
                .filter { cycle.contains(MoneyClock.dateOf(it.occurredAt)) }
                .sumOf { it.amountMinor },
            owedNowMinor = balances[card.id] ?: card.openingMinor,
            limitMinor = card.creditLimitMinor,
            statementDay = statementDay,
            dueDay = dueDay,
            spendableMinor = accounts.filter { it.type.isSpendable }
                .sumOf { balances[it.id] ?: it.openingMinor }
                .coerceAtLeast(0),
            history = pastBills(cycle, statementDay, dueDay, onCard),
            loaded = true,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CardBillState())

    init {
        viewModelScope.launch { loadDays() }
    }

    private suspend fun loadDays() {
        val card = container.accounts.activeNow().firstOrNull { it.type == AccountType.CARD } ?: return
        val statement = container.state.get(StateKeys.cardStatementDay(card.id))?.toIntOrNull() ?: 25
        val due = container.state.get(StateKeys.cardDueDay(card.id))?.toIntOrNull() ?: 5
        days.value = statement to due
    }

    fun setStatementDay(day: Int) = setDays(day.coerceIn(1, 31), days.value.second)

    fun setDueDay(day: Int) = setDays(days.value.first, day.coerceIn(1, 31))

    private fun setDays(statement: Int, due: Int) {
        days.value = statement to due
        viewModelScope.launch {
            val card = container.accounts.activeNow().firstOrNull { it.type == AccountType.CARD }
                ?: return@launch
            container.state.put(StateKeys.cardStatementDay(card.id), statement.toString())
            container.state.put(StateKeys.cardDueDay(card.id), due.toString())
        }
    }

    /** The six bills before this one, each summed over its own window rather than a month. */
    private fun pastBills(
        current: BillingCycle,
        statementDay: Int,
        dueDay: Int,
        onCard: List<com.moneytracker.data.local.TransactionEntity>,
    ): List<PastBill> = (1..6).map { back ->
        val cycle = CardCycle.cycleFor(current.start.minusMonths(back.toLong()), statementDay, dueDay)
        PastBill(
            statement = cycle.statementOn,
            amountMinor = onCard
                .filter { cycle.contains(MoneyClock.dateOf(it.occurredAt)) }
                .sumOf { it.amountMinor },
        )
    }.reversed()
}
