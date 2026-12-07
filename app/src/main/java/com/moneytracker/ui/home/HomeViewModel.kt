package com.moneytracker.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.moneytracker.data.local.AccountEntity
import com.moneytracker.data.local.TransactionEntity
import com.moneytracker.di.AppContainer
import com.moneytracker.domain.AccountSnapshot
import com.moneytracker.domain.BalanceCalculator
import com.moneytracker.domain.FunState
import com.moneytracker.domain.MoneyClock
import com.moneytracker.domain.MonthReport
import com.moneytracker.domain.PaydayStatus
import com.moneytracker.domain.PlanCalculator
import com.moneytracker.domain.SalaryChecklistItem
import com.moneytracker.domain.model.AccountType
import com.moneytracker.domain.model.CategoryGroup
import com.moneytracker.domain.model.TxKind
import com.moneytracker.domain.model.TxSource
import com.moneytracker.ui.month.toLine
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class CardLimitAlert(
    val accountName: String,
    val owedMinor: Long,
    val limitMinor: Long,
)

data class HomeState(
    val report: MonthReport? = null,
    val balances: List<Pair<AccountEntity, Long>> = emptyList(),
    val uncategorised: Int = 0,
    val paydayStatus: PaydayStatus? = null,
    val projectedSpendBeforeSalary: Long? = null,
    val salaryChecklist: List<SalaryChecklistItem> = emptyList(),
    val cardLimitAlerts: List<CardLimitAlert> = emptyList(),
    val hasPlan: Boolean = false,
    val hasAccounts: Boolean = false,
)

class HomeViewModel(private val container: AppContainer) : ViewModel() {

    val state: StateFlow<HomeState> = combine(
        container.plan.planInput,
        container.transactions.all,
        container.accounts.active,
        container.transactions.needsCategoryCount,
    ) { plan, transactions, accounts, uncategorised ->
        val now = MoneyClock.now()
        val month = MoneyClock.monthOf(now)
        val lines = transactions.map { it.toLine() }
        val byMonth = lines.groupBy { MoneyClock.monthOf(it.occurredAt) }
        val monthLines = byMonth[month].orEmpty()

        val funActuals = byMonth.mapValues { (_, rows) ->
            rows.filter { it.kind == TxKind.SPENDING && it.categoryGroup == CategoryGroup.FUN }
                .sumOf { it.amountMinor }
        }
        val chain = PlanCalculator.funChain(
            from = byMonth.keys.minOrNull() ?: month,
            to = month,
            funPerMonth = plan.funPerMonthMinor,
            actualByMonth = funActuals,
        )
        val report = PlanCalculator.report(
            month = month,
            throughDay = MoneyClock.dayOfMonth(now),
            plan = plan,
            monthTransactions = monthLines,
            funState = chain[month]
                ?: FunState(0, plan.funPerMonthMinor, plan.funPerMonthMinor, 0, plan.funPerMonthMinor),
        )

        val balanceMap = BalanceCalculator.balances(
            accounts.map { AccountSnapshot(it.id, it.type, it.openingMinor, it.openingAt) },
            lines,
        )

        val payday = PlanCalculator.paydayStatus(now, plan, monthLines)
        val spendAccounts = accounts.filter { it.type == AccountType.SPEND }
        val projectedSpend = if (spendAccounts.isNotEmpty() && plan.dayTypes.isNotEmpty()) {
            val totalSpend = spendAccounts.sumOf { balanceMap[it.id] ?: it.openingMinor }
            PlanCalculator.projectedSpendBeforeSalary(now, totalSpend, plan, payday)
        } else {
            null
        }

        val checklist = if (payday is PaydayStatus.Arrived) {
            PlanCalculator.salaryChecklist(
                salaryDate = payday.onDate,
                moves = plan.moves,
                monthTransactions = monthLines,
                balancesByAccount = balanceMap,
            )
        } else {
            emptyList()
        }

        val cardAlerts = accounts
            .filter { it.type == AccountType.CARD && it.creditLimitMinor != null && it.creditLimitMinor > 0 }
            .mapNotNull { card ->
                val owed = balanceMap[card.id] ?: card.openingMinor
                val limit = card.creditLimitMinor!!
                if (owed >= limit) CardLimitAlert(card.name, owed, limit) else null
            }

        HomeState(
            report = report,
            balances = accounts.map { it to (balanceMap[it.id] ?: it.openingMinor) },
            uncategorised = uncategorised,
            paydayStatus = payday,
            projectedSpendBeforeSalary = projectedSpend,
            salaryChecklist = checklist,
            cardLimitAlerts = cardAlerts,
            hasPlan = plan.funPerMonthMinor > 0 || plan.dayTypes.isNotEmpty() || plan.bills.isNotEmpty(),
            hasAccounts = accounts.isNotEmpty(),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeState())

    /** One-tap completion from the Salary Day Checklist card. */
    fun logChecklistMove(item: SalaryChecklistItem) {
        val fromId = item.fromAccountId ?: return
        val toId = item.toAccountId ?: return
        if (item.amountMinor <= 0) return
        viewModelScope.launch {
            val now = MoneyClock.now()
            container.transactions.save(
                TransactionEntity(
                    kind = TxKind.MOVE,
                    amountMinor = item.amountMinor,
                    accountId = fromId,
                    counterAccountId = toId,
                    inflow = false,
                    occurredAt = now,
                    moveKind = item.moveKind,
                    note = item.label,
                    source = TxSource.MANUAL,
                    needsCategory = false,
                    createdAt = now,
                ),
            )
        }
    }
}
