package com.moneytracker.data.repo

import com.moneytracker.data.local.AccountDao
import com.moneytracker.data.local.BillEntity
import com.moneytracker.data.local.DayTypeEntity
import com.moneytracker.data.local.PlanDao
import com.moneytracker.data.local.PlanSettingsEntity
import com.moneytracker.data.local.PlannedMoveEntity
import com.moneytracker.data.local.TransactionDao
import com.moneytracker.data.local.WeekdayMapEntity
import com.moneytracker.domain.BillDef
import com.moneytracker.domain.DayTypeDef
import com.moneytracker.domain.PlanInput
import com.moneytracker.domain.PlannedMoveDef
import com.moneytracker.domain.model.SalaryMode
import com.moneytracker.domain.model.TxKind
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged

class PlanRepository(
    private val dao: PlanDao,
    accounts: AccountDao,
    transactions: TransactionDao,
) {

    val settings: Flow<PlanSettingsEntity?> = dao.observeSettings()
    val dayTypes: Flow<List<DayTypeEntity>> = dao.observeDayTypes()
    val weekdays: Flow<List<WeekdayMapEntity>> = dao.observeWeekdays()
    val bills: Flow<List<BillEntity>> = dao.observeBills()
    val moves: Flow<List<PlannedMoveEntity>> = dao.observeMoves()

    private val startsOn: Flow<LocalDate?> =
        combine(accounts.observeFirstOpening(), transactions.observeFirst(TxKind.SPENDING), PlanInput::firstDay)
            .distinctUntilChanged()

    private val asEntered: Flow<PlanInput> =
        combine(settings, dayTypes, weekdays, bills, moves) { settings, dayTypes, weekdays, bills, moves ->
            PlanInput(
                netSalaryMinor = settings?.netSalaryMinor ?: 0,
                salaryDay = settings?.salaryDay ?: 1,
                salaryMode = settings?.salaryMode ?: SalaryMode.FIXED,
                salaryWindowStart = settings?.salaryWindowStart ?: (settings?.salaryDay ?: 1),
                salaryWindowEnd = settings?.salaryWindowEnd ?: (settings?.salaryDay ?: 1),
                funPerMonthMinor = settings?.funPerMonthMinor ?: 0,
                dayTypes = dayTypes.map { DayTypeDef(it.id, it.name, it.amountMinor) },
                weekdays = weekdays.associate { it.weekday to it.dayTypeId },
                bills = bills.map { it.toDef() },
                moves = moves.map { it.toDef() },
            )
        }

    /** Everything the plan maths needs, in one stream. */
    val planInput: Flow<PlanInput> = combine(asEntered, startsOn) { plan, startsOn -> plan.copy(startsOn = startsOn) }

    suspend fun currentSettings(): PlanSettingsEntity = dao.settings() ?: PlanSettingsEntity()

    suspend fun saveSettings(settings: PlanSettingsEntity) = dao.upsertSettings(settings)

    suspend fun saveDayType(dayType: DayTypeEntity): Long = dao.upsertDayType(dayType)

    suspend fun deleteDayType(dayType: DayTypeEntity) = dao.deleteDayType(dayType)

    suspend fun mapWeekday(weekday: Int, dayTypeId: Long?) =
        dao.upsertWeekday(WeekdayMapEntity(weekday, dayTypeId))

    suspend fun saveBill(bill: BillEntity): Long = dao.upsertBill(bill)

    suspend fun deleteBill(bill: BillEntity) = dao.deleteBill(bill)

    suspend fun saveMove(move: PlannedMoveEntity): Long = dao.upsertMove(move)

    suspend fun deleteMove(move: PlannedMoveEntity) = dao.deleteMove(move)

    private fun BillEntity.toDef() = BillDef(
        id = id,
        name = name,
        amountMinor = amountMinor,
        accountId = accountId,
        schedule = schedule,
        dayOfMonth = dayOfMonth,
        everyNDays = everyNDays,
        anchorAt = anchorAt,
        peakAmountMinor = peakAmountMinor,
        peakMonths = peakMonths
            ?.split(',')
            ?.mapNotNull { it.trim().toIntOrNull() }
            ?.toSet()
            .orEmpty(),
        enabled = enabled,
    )

    private fun PlannedMoveEntity.toDef() = PlannedMoveDef(
        id = id,
        label = label,
        moveKind = moveKind,
        amountMinor = amountMinor,
        dayOfMonth = dayOfMonth,
        anchor = anchor,
        offsetDays = offsetDays,
        useFullCardOwed = useFullCardOwed,
        shiftSundayToMonday = shiftSundayToMonday,
        fromAccountId = fromAccountId,
        toAccountId = toAccountId,
        enabled = enabled,
    )
}
