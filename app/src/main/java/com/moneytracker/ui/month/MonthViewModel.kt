package com.moneytracker.ui.month

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.moneytracker.data.local.TransactionEntity
import com.moneytracker.di.AppContainer
import com.moneytracker.domain.FunState
import com.moneytracker.domain.MoneyClock
import com.moneytracker.domain.MonthComparison
import com.moneytracker.domain.MonthSummary
import com.moneytracker.domain.MonthReport
import com.moneytracker.domain.PlanCalculator
import com.moneytracker.domain.PlanInput
import com.moneytracker.domain.TxLine
import com.moneytracker.domain.model.CategoryGroup
import com.moneytracker.domain.model.TxKind
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import java.time.YearMonth

data class MonthState(
    val report: MonthReport? = null,
    val month: YearMonth = MoneyClock.monthOf(MoneyClock.now()),
    val toDate: Boolean = true,
    val isCurrentMonth: Boolean = true,
    /** What each day of the month cost, one entry per day. */
    val dailySpend: List<Long> = emptyList(),
    /** Days that have actually happened; the rest of the bars draw faint. */
    val elapsed: Int = 0,
    /** The whole month's plan, which is what "a day left" is measured against. */
    val wholeMonthPlanMinor: Long = 0,
    /** Last month, whole, so each group can say which way it moved. */
    val previous: MonthReport? = null,
    /** Each group this month next to last month, over the same days. */
    val comparison: MonthComparison? = null,
) {
    val hasPlan: Boolean get() = wholeMonthPlanMinor > 0
}

class MonthViewModel(container: AppContainer) : ViewModel() {

    private val selected = MutableStateFlow(MoneyClock.monthOf(MoneyClock.now()))
    private val toDate = MutableStateFlow(true)

    val state: StateFlow<MonthState> = combine(
        selected,
        toDate,
        container.plan.planInput,
        container.transactions.all,
    ) { month, toDateOnly, plan, transactions ->
        build(month, toDateOnly, plan, transactions)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MonthState())

    fun previousMonth() {
        selected.value = selected.value.minusMonths(1)
    }

    fun nextMonth() {
        selected.value = selected.value.plusMonths(1)
    }

    fun setToDate(value: Boolean) {
        toDate.value = value
    }

    private fun build(
        month: YearMonth,
        toDateOnly: Boolean,
        plan: PlanInput,
        all: List<TransactionEntity>,
    ): MonthState {
        val now = MoneyClock.now()
        val thisMonth = MoneyClock.monthOf(now)
        val isCurrent = month == thisMonth
        val throughDay = if (isCurrent && toDateOnly) {
            MoneyClock.dayOfMonth(now)
        } else {
            month.lengthOfMonth()
        }

        val lines = all.map { it.toLine() }
        val byMonth = lines.groupBy { MoneyClock.monthOf(it.occurredAt) }

        // Fun carries forward from the first month that has any data at all.
        val firstMonth = byMonth.keys.minOrNull() ?: month
        val funActuals = byMonth.mapValues { (_, rows) ->
            rows.filter { it.kind == TxKind.SPENDING && it.categoryGroup == CategoryGroup.FUN }
                .sumOf { it.amountMinor }
        }
        val chain = PlanCalculator.funChain(
            from = minOf(firstMonth, month),
            to = maxOf(month, thisMonth),
            funPerMonth = plan.funPerMonthMinor,
            actualByMonth = funActuals,
        )
        val funState = chain[month]
            ?: FunState(0, plan.funPerMonthMinor, plan.funPerMonthMinor, 0, plan.funPerMonthMinor)

        val rows = byMonth[month].orEmpty()
        val report = PlanCalculator.report(
            month = month,
            throughDay = throughDay,
            plan = plan,
            monthTransactions = rows,
            funState = funState,
        )

        // The whole month's plan, whichever tab is showing: "left to spend" and the bars'
        // dashed line are both about the month, not about the part of it that has happened.
        val wholePlan = PlanCalculator.report(
            month = month,
            throughDay = month.lengthOfMonth(),
            plan = plan,
            monthTransactions = rows,
            funState = funState,
        ).total.plan

        val previousMonth = month.minusMonths(1)
        val previous = PlanCalculator.report(
            month = previousMonth,
            throughDay = previousMonth.lengthOfMonth(),
            plan = plan,
            monthTransactions = byMonth[previousMonth].orEmpty(),
            funState = chain[previousMonth]
                ?: FunState(0, plan.funPerMonthMinor, plan.funPerMonthMinor, 0, plan.funPerMonthMinor),
        ).takeIf { byMonth[previousMonth].orEmpty().isNotEmpty() }

        // A month still under way is set against the same days of the one before; a finished
        // month against the whole of the one before.
        val compareThrough = if (isCurrent) MoneyClock.dayOfMonth(now) else month.lengthOfMonth()
        val comparison = MonthSummary.compare(
            month = month,
            previous = previousMonth,
            throughDay = compareThrough,
            nowLines = MonthSummary.upToDay(rows, compareThrough),
            beforeLines = MonthSummary.upToDay(byMonth[previousMonth].orEmpty(), compareThrough),
        )

        return MonthState(
            report = report,
            month = month,
            toDate = toDateOnly,
            isCurrentMonth = isCurrent,
            dailySpend = PlanCalculator.dailySpend(month, rows),
            elapsed = if (isCurrent) MoneyClock.dayOfMonth(now) else month.lengthOfMonth(),
            wholeMonthPlanMinor = wholePlan,
            previous = previous,
            comparison = comparison,
        )
    }
}

internal fun TransactionEntity.toLine() = TxLine(
    kind = kind,
    amountMinor = amountMinor,
    accountId = accountId,
    counterAccountId = counterAccountId,
    inflow = inflow,
    occurredAt = occurredAt,
    categoryGroup = categoryGroup,
    incomeKind = incomeKind,
    moveKind = moveKind,
)
