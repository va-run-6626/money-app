package com.moneytracker.ui.summary

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.moneytracker.data.local.TransactionEntity
import com.moneytracker.di.AppContainer
import com.moneytracker.domain.FunState
import com.moneytracker.domain.MoneyClock
import com.moneytracker.domain.MonthInShort
import com.moneytracker.domain.MonthSummary
import com.moneytracker.domain.PlanCalculator
import com.moneytracker.domain.PlanInput
import com.moneytracker.domain.model.CategoryGroup
import com.moneytracker.domain.model.TxKind
import com.moneytracker.ui.month.toLine
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import java.time.YearMonth

data class SummaryState(
    val month: YearMonth,
    val currentMonth: YearMonth,
    val loaded: Boolean = false,
    val short: MonthInShort? = null,
    /** What was kept in each month of the summary's year, newest first. */
    val everyMonth: List<Pair<YearMonth, Long>> = emptyList(),
) {
    val keptThisYear: Long get() = everyMonth.sumOf { it.second }
}

/** One month in short: against the plan, where it went, what was saved and kept. */
class SummaryViewModel(container: AppContainer, private val month: YearMonth) : ViewModel() {

    val state: StateFlow<SummaryState> = combine(
        container.plan.planInput,
        container.transactions.all,
    ) { plan, transactions ->
        build(plan, transactions)
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        SummaryState(month = month, currentMonth = MoneyClock.monthOf(MoneyClock.now())),
    )

    private fun build(plan: PlanInput, all: List<TransactionEntity>): SummaryState {
        val thisMonth = MoneyClock.monthOf(MoneyClock.now())
        val lines = all.map { it.toLine() }
        val byMonth = lines.groupBy { MoneyClock.monthOf(it.occurredAt) }
        val firstMonth = byMonth.keys.minOrNull()

        // The fun pot carries from month to month, as it does on the month screen.
        val funActuals = byMonth.mapValues { (_, rows) ->
            rows.filter { it.kind == TxKind.SPENDING && it.categoryGroup == CategoryGroup.FUN }
                .sumOf { it.amountMinor }
        }
        val chain = PlanCalculator.funChain(
            from = minOf(firstMonth ?: month, month),
            to = maxOf(month, thisMonth),
            funPerMonth = plan.funPerMonthMinor,
            actualByMonth = funActuals,
        )
        val rows = byMonth[month].orEmpty()
        val report = PlanCalculator.report(
            month = month,
            throughDay = month.lengthOfMonth(),
            plan = plan,
            monthTransactions = rows,
            funState = chain[month]
                ?: FunState(0, plan.funPerMonthMinor, plan.funPerMonthMinor, 0, plan.funPerMonthMinor),
        )

        // The year the summary belongs to, from January or the first month with anything in it,
        // up to this month when it is the same year, so the month under way shows "so far".
        val january = YearMonth.of(month.year, 1)
        val from = if (firstMonth != null && firstMonth.isAfter(january)) minOf(firstMonth, month) else january
        val to = if (thisMonth.year == month.year && thisMonth.isAfter(month)) thisMonth else month

        return SummaryState(
            month = month,
            currentMonth = thisMonth,
            loaded = true,
            short = MonthSummary.inShort(report, rows),
            everyMonth = MonthSummary.keptByMonth(lines, from, to).reversed(),
        )
    }
}
