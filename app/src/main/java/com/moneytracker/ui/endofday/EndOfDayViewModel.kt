package com.moneytracker.ui.endofday

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.moneytracker.data.local.TransactionEntity
import com.moneytracker.data.repo.StateKeys
import com.moneytracker.di.AppContainer
import com.moneytracker.domain.MoneyClock
import com.moneytracker.domain.PlanCalculator
import com.moneytracker.domain.nudge.EndOfDay
import com.moneytracker.domain.model.TxKind
import com.moneytracker.ui.trackers.LendingLine
import com.moneytracker.ui.trackers.lendingLines
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** One person who owes you, with what is still out and what came back today. */
data class OwedToday(
    val line: LendingLine,
    val backTodayMinor: Long,
    /** Today's latest payback, which a settled lending's row opens. */
    val lastBackTodayId: Long? = null,
) {
    /** Paid back in full: the lending editor no longer opens it. */
    val settled: Boolean get() = line.lending.settledAt != null || line.standing.cleared
}

data class EndOfDayState(
    val loaded: Boolean = false,
    val owed: List<OwedToday> = emptyList(),
    /** Money in today that is not a lending coming back. */
    val otherIn: List<TransactionEntity> = emptyList(),
    val spending: List<TransactionEntity> = emptyList(),
    val spentMinor: Long = 0,
    /** Today's spending that the day type's budget covers. */
    val dailySpentMinor: Long = 0,
    /** Today's share of the plan, or null when the plan gives today nothing. */
    val todayPlanMinor: Long? = null,
    /** The name of today's day type, as the plan has it. */
    val dayTypeName: String? = null,
)

/**
 * The once-a-day ask: did money come in that never got logged? It reads everything from what
 * is already saved; the only thing it writes is that the day has been gone through.
 */
class EndOfDayViewModel(private val container: AppContainer) : ViewModel() {

    val state: StateFlow<EndOfDayState> = combine(
        container.trackers.lendings,
        container.transactions.all,
        container.plan.planInput,
    ) { lendings, transactions, plan ->
        val today = MoneyClock.dateOf(MoneyClock.now())
        val todays = transactions.filter { MoneyClock.dateOf(it.occurredAt) == today }

        // Everyone who still owes you, and anyone who paid you back today, even in full: that
        // is the day the row matters most.
        val owed = lendingLines(lendings.filter { it.theyOwe }, transactions)
            .map { line ->
                val back = todays.filter { it.lendingId == line.lending.id && it.inflow }
                OwedToday(
                    line = line,
                    backTodayMinor = back.sumOf { it.amountMinor },
                    lastBackTodayId = back.maxByOrNull { it.occurredAt }?.id,
                )
            }
            .filter {
                EndOfDay.showsLending(it.line.lending.settledAt != null, it.line.standing.cleared, it.backTodayMinor)
            }
        val spending = todays.filter { it.kind == TxKind.SPENDING }.sortedByDescending { it.occurredAt }
        val otherIn = todays
            .filter { it.kind == TxKind.MONEY_IN && it.inflow && it.lendingId == null }
            .sortedByDescending { it.occurredAt }

        val dayTypeId = plan.weekdays[today.dayOfWeek.value]
        val dayType = plan.dayTypes.firstOrNull { it.id == dayTypeId }
        EndOfDayState(
            loaded = true,
            owed = owed,
            otherIn = otherIn,
            spending = spending,
            spentMinor = spending.sumOf { it.amountMinor },
            dailySpentMinor = EndOfDay.dailySpent(spending.map { it.categoryGroup to it.amountMinor }),
            todayPlanMinor = PlanCalculator.dailyPlanRange(today, today, plan).takeIf { it > 0 },
            dayTypeName = dayType?.name,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), EndOfDayState())

    /** The day has been gone through: the 21:30 ask is not posted again today. */
    fun markDone(then: () -> Unit) {
        viewModelScope.launch {
            container.state.put(StateKeys.END_OF_DAY_DONE, MoneyClock.dateOf(MoneyClock.now()).toString())
            then()
        }
    }
}
