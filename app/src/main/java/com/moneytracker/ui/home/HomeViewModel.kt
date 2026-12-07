package com.moneytracker.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.moneytracker.data.local.AccountEntity
import com.moneytracker.di.AppContainer
import com.moneytracker.domain.AccountSnapshot
import com.moneytracker.domain.BalanceCalculator
import com.moneytracker.domain.FunState
import com.moneytracker.domain.MoneyClock
import com.moneytracker.domain.MonthReport
import com.moneytracker.domain.PlanCalculator
import com.moneytracker.domain.model.CategoryGroup
import com.moneytracker.domain.model.TxKind
import com.moneytracker.ui.month.toLine
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

data class HomeState(
    val report: MonthReport? = null,
    val balances: List<Pair<AccountEntity, Long>> = emptyList(),
    val uncategorised: Int = 0,
    val daysToSalary: Int? = null,
    val hasPlan: Boolean = false,
    val hasAccounts: Boolean = false,
)

class HomeViewModel(container: AppContainer) : ViewModel() {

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
            monthTransactions = byMonth[month].orEmpty(),
            funState = chain[month]
                ?: FunState(0, plan.funPerMonthMinor, plan.funPerMonthMinor, 0, plan.funPerMonthMinor),
        )

        val balances = BalanceCalculator.balances(
            accounts.map { AccountSnapshot(it.id, it.type, it.openingMinor, it.openingAt) },
            lines,
        )

        HomeState(
            report = report,
            balances = accounts.map { it to (balances[it.id] ?: it.openingMinor) },
            uncategorised = uncategorised,
            daysToSalary = MoneyClock.daysBetween(now, MoneyClock.nextSalaryDate(now, plan.salaryDay)),
            hasPlan = plan.funPerMonthMinor > 0 || plan.dayTypes.isNotEmpty() || plan.bills.isNotEmpty(),
            hasAccounts = accounts.isNotEmpty(),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeState())
}
