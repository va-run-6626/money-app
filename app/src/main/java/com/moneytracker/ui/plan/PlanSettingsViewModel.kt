package com.moneytracker.ui.plan

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.moneytracker.data.local.AccountEntity
import com.moneytracker.data.local.BillEntity
import com.moneytracker.data.local.DayTypeEntity
import com.moneytracker.data.local.PlanSettingsEntity
import com.moneytracker.data.local.PlannedMoveEntity
import com.moneytracker.data.local.WeekdayMapEntity
import com.moneytracker.di.AppContainer
import kotlinx.coroutines.flow.SharingStarted
import com.moneytracker.domain.MoneyClock
import com.moneytracker.domain.PlanCalculator
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class PlanSettingsViewModel(private val container: AppContainer) : ViewModel() {

    val settings: StateFlow<PlanSettingsEntity?> = container.plan.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val dayTypes: StateFlow<List<DayTypeEntity>> = container.plan.dayTypes
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val weekdays: StateFlow<List<WeekdayMapEntity>> = container.plan.weekdays
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val bills: StateFlow<List<BillEntity>> = container.plan.bills
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val moves: StateFlow<List<PlannedMoveEntity>> = container.plan.moves
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val accounts: StateFlow<List<AccountEntity>> = container.accounts.active
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /**
     * What the plan commits this month to, before a rupee is spent: the day types across the
     * real calendar, the bills that fall in it, and the fun pot. Computed by the same code the
     * month screen uses, so the two agree in every month but a part one at the start.
     */
    val plannedThisMonthMinor: StateFlow<Long> = container.plan.planInput.map { plan ->
        val month = MoneyClock.monthOf(MoneyClock.now())
        // What a full month is planned at, even in the part month someone starts in.
        val whole = plan.copy(startsOn = null)
        PlanCalculator.report(
            month = month,
            throughDay = month.lengthOfMonth(),
            plan = whole,
            monthTransactions = emptyList(),
            funState = PlanCalculator.funAlone(month, whole),
        ).total.plan
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0L)

    fun saveSettings(
        netSalaryMinor: Long,
        salaryDay: Int,
        salaryMode: com.moneytracker.domain.model.SalaryMode,
        salaryWindowStart: Int,
        salaryWindowEnd: Int,
        funPerMonthMinor: Long,
    ) = viewModelScope.launch {
        val start = salaryWindowStart.coerceIn(1, 31)
        val end = salaryWindowEnd.coerceIn(1, 31)
        container.plan.saveSettings(
            PlanSettingsEntity(
                id = 1,
                netSalaryMinor = netSalaryMinor,
                salaryDay = salaryDay.coerceIn(1, 31),
                salaryMode = salaryMode,
                salaryWindowStart = minOf(start, end),
                salaryWindowEnd = maxOf(start, end),
                funPerMonthMinor = funPerMonthMinor,
            ),
        )
    }

    fun saveDayType(dayType: DayTypeEntity) = viewModelScope.launch {
        container.plan.saveDayType(dayType)
    }

    fun deleteDayType(dayType: DayTypeEntity) = viewModelScope.launch {
        container.plan.deleteDayType(dayType)
        // Any weekday pointing at it falls back to "nothing planned".
        container.plan.weekdays
        weekdaysUsing(dayType.id).forEach { container.plan.mapWeekday(it, null) }
    }

    private fun weekdaysUsing(dayTypeId: Long): List<Int> =
        weekdays.value.filter { it.dayTypeId == dayTypeId }.map { it.weekday }

    fun mapWeekday(weekday: Int, dayTypeId: Long?) = viewModelScope.launch {
        container.plan.mapWeekday(weekday, dayTypeId)
    }

    fun saveBill(bill: BillEntity) = viewModelScope.launch { container.plan.saveBill(bill) }

    fun deleteBill(bill: BillEntity) = viewModelScope.launch { container.plan.deleteBill(bill) }

    fun saveMove(move: PlannedMoveEntity) = viewModelScope.launch { container.plan.saveMove(move) }

    fun deleteMove(move: PlannedMoveEntity) = viewModelScope.launch { container.plan.deleteMove(move) }
}
