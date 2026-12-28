package com.moneytracker.domain

import com.moneytracker.domain.model.BillSchedule
import com.moneytracker.domain.model.CategoryGroup
import com.moneytracker.domain.model.IncomeKind
import com.moneytracker.domain.model.MoveAnchor
import com.moneytracker.domain.model.MoveKind
import com.moneytracker.domain.model.SalaryMode
import com.moneytracker.domain.model.TxKind
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

data class DayTypeDef(val id: Long, val name: String, val amountMinor: Long)

data class BillDef(
    val id: Long,
    val name: String,
    val amountMinor: Long,
    val accountId: Long? = null,
    val schedule: BillSchedule = BillSchedule.DAY_OF_MONTH,
    val dayOfMonth: Int? = null,
    val everyNDays: Int? = null,
    val anchorAt: Long? = null,
    /** Utilities that cost more in some months. */
    val peakAmountMinor: Long? = null,
    val peakMonths: Set<Int> = emptySet(),
    val enabled: Boolean = true,
)

data class PlannedMoveDef(
    val id: Long,
    val label: String,
    val moveKind: MoveKind,
    val amountMinor: Long,
    val dayOfMonth: Int = 1,
    val anchor: MoveAnchor = MoveAnchor.FIXED_DAY,
    val offsetDays: Int = 0,
    val useFullCardOwed: Boolean = false,
    val shiftSundayToMonday: Boolean = false,
    val fromAccountId: Long? = null,
    val toAccountId: Long? = null,
    val enabled: Boolean = true,
)

data class PlanInput(
    val netSalaryMinor: Long = 0,
    val salaryDay: Int = 1,
    val salaryMode: SalaryMode = SalaryMode.FIXED,
    val salaryWindowStart: Int = 1,
    val salaryWindowEnd: Int = 1,
    val funPerMonthMinor: Long = 0,
    val dayTypes: List<DayTypeDef> = emptyList(),
    /** ISO weekday (1 = Monday) to day type id. A weekday with no mapping plans nothing. */
    val weekdays: Map<Int, Long?> = emptyMap(),
    val bills: List<BillDef> = emptyList(),
    val moves: List<PlannedMoveDef> = emptyList(),
    /**
     * The first day the plan is held against, or null to hold it against every day. Someone who
     * starts on the 29th has spent all month and logged none of it; without this the app says
     * they are a month's budget under plan. See [firstDay].
     */
    val startsOn: LocalDate? = null,
) {
    companion object {
        /**
         * The day the app starts to know what was spent: the first account's opening balance, or
         * the first spending logged if someone went back further than that. Null with neither.
         */
        fun firstDay(firstOpening: Long?, firstSpending: Long?): LocalDate? =
            listOfNotNull(firstOpening, firstSpending).minOrNull()?.let(MoneyClock::dateOf)
    }
}

sealed interface PaydayStatus {
    /** Salary already landed this month on [onDate]. */
    data class Arrived(
        val onDate: LocalDate,
        val daysToNextStart: Int,
        val daysToNextEnd: Int,
    ) : PaydayStatus

    /** Inside the flexible window (e.g. 13–20), waiting for salary to hit. */
    data class InWindow(
        val windowStart: LocalDate,
        val windowEnd: LocalDate,
        val daysLeftInWindow: Int,
    ) : PaydayStatus

    /** Fixed salary day still ahead. */
    data class FixedCountdown(
        val nextDate: LocalDate,
        val daysRemaining: Int,
    ) : PaydayStatus

    /** Flexible salary window still ahead. */
    data class WindowCountdown(
        val windowStart: LocalDate,
        val windowEnd: LocalDate,
        val minDays: Int,
        val maxDays: Int,
    ) : PaydayStatus
}

data class SalaryChecklistItem(
    val moveId: Long,
    val label: String,
    val moveKind: MoveKind,
    val amountMinor: Long,
    val fromAccountId: Long?,
    val toAccountId: Long?,
    val completed: Boolean,
)

data class GroupFigures(val plan: Long, val actual: Long) {
    /** Positive means over plan. */
    val drift: Long get() = actual - plan
}

data class FunState(
    val carryIn: Long,
    val perMonth: Long,
    val available: Long,
    val actual: Long,
    val left: Long,
)

data class MonthReport(
    val month: YearMonth,
    val throughDay: Int,
    val daily: GroupFigures,
    val fun_: GroupFigures,
    val bills: GroupFigures,
    val oneOff: GroupFigures,
    val total: GroupFigures,
    /**
     * Spending that has not been told what it was for yet. It is in [total] — the money did
     * leave — but in none of the four groups, so the groups will not add up to the total while
     * this is above zero. That gap is the point: it is what the "needs a category" row is for.
     */
    val uncategorisedMinor: Long,
    val funState: FunState,
    /** Shown on its own line, never counted as own spending. */
    val passThroughOut: Long,
    val passThroughIn: Long,
)

/**
 * Plan versus actual, for a whole month or "to date" within the current one, plus flexible
 * payday tracking, pre-salary Spend runway projection, and the Salary Day Checklist.
 */
object PlanCalculator {

    /**
     * Cumulative spending through each elapsed day of [month], as a share of the whole month's
     * plan. One value per day up to [throughDay], so 0.52 on day 24 means "by the end of the
     * 24th you had spent 52% of what this month plans for".
     *
     * This is what the home screen's curve is drawn from, and it is deliberately a fraction
     * rather than rupees: the chart then cannot disagree with the figure printed above it.
     * Returns an empty list when there is nothing to measure against, because a curve with no
     * line to beat says nothing at all.
     */
    /**
     * What each day of a month cost, one entry per day of the month in order, zero for days
     * with nothing on them. This is what the month screen's bars are drawn from.
     *
     * Uncategorised spending is in here too: the money left the account, and a bar that left
     * it out would disagree with the figure above it.
     */
    fun dailySpend(month: YearMonth, monthTransactions: List<TxLine>): List<Long> {
        val days = month.lengthOfMonth()
        val perDay = LongArray(days)
        for (tx in monthTransactions) {
            if (tx.kind != TxKind.SPENDING) continue
            if (MoneyClock.monthOf(tx.occurredAt) != month) continue
            val day = MoneyClock.dayOfMonth(tx.occurredAt)
            if (day in 1..days) perDay[day - 1] += tx.amountMinor
        }
        return perDay.toList()
    }

    fun spendCurve(
        throughDay: Int,
        monthTransactions: List<TxLine>,
        planTotalMinor: Long,
    ): List<Float> {
        if (throughDay <= 0 || planTotalMinor <= 0) return emptyList()
        val perDay = LongArray(throughDay + 1)
        for (tx in monthTransactions) {
            if (tx.kind != TxKind.SPENDING) continue
            val day = MoneyClock.dayOfMonth(tx.occurredAt)
            if (day in 1..throughDay) perDay[day] += tx.amountMinor
        }
        var running = 0L
        return (1..throughDay).map { day ->
            running += perDay[day]
            running.toFloat() / planTotalMinor.toFloat()
        }
    }


    /** The first day of [month] the plan counts, or one past its last day when it counts none. */
    fun firstPlannedDay(month: YearMonth, startsOn: LocalDate?): Int = when {
        startsOn == null || month.isAfter(YearMonth.from(startsOn)) -> 1
        month == YearMonth.from(startsOn) -> startsOn.dayOfMonth
        else -> month.lengthOfMonth() + 1
    }

    /** How many days of [month] the plan counts. */
    fun plannedDays(month: YearMonth, startsOn: LocalDate?): Int =
        month.lengthOfMonth() - firstPlannedDay(month, startsOn) + 1

    /** The fun money [month] adds to the pot: the whole of it, or its share of a part month. */
    fun funBudget(month: YearMonth, funPerMonth: Long, startsOn: LocalDate?): Long =
        funPerMonth * plannedDays(month, startsOn) / month.lengthOfMonth()

    /** The fun pot of a month on its own, with nothing carried in and nothing spent. */
    fun funAlone(month: YearMonth, plan: PlanInput): FunState {
        val budget = funBudget(month, plan.funPerMonthMinor, plan.startsOn)
        return FunState(carryIn = 0, perMonth = budget, available = budget, actual = 0, left = budget)
    }

    /**
     * Sum of the daily budget for days 1..[throughDay], by each day's weekday type, from the
     * day the plan starts.
     */
    fun dailyPlan(month: YearMonth, throughDay: Int, plan: PlanInput): Long {
        val byId = plan.dayTypes.associateBy { it.id }
        var total = 0L
        for (day in firstPlannedDay(month, plan.startsOn)..throughDay.coerceIn(0, month.lengthOfMonth())) {
            val weekday = month.atDay(day).dayOfWeek.value
            val amount = plan.weekdays[weekday]?.let { byId[it]?.amountMinor } ?: 0L
            total += amount
        }
        return total
    }

    /** Daily plan for an arbitrary inclusive date range [fromDate]..[toDate]. */
    fun dailyPlanRange(fromDate: LocalDate, toDate: LocalDate, plan: PlanInput): Long {
        if (toDate.isBefore(fromDate)) return 0L
        val byId = plan.dayTypes.associateBy { it.id }
        var total = 0L
        var d = fromDate
        while (!d.isAfter(toDate)) {
            total += plan.weekdays[d.dayOfWeek.value]?.let { byId[it]?.amountMinor } ?: 0L
            d = d.plusDays(1)
        }
        return total
    }

    /**
     * Bills whose scheduled date falls on or before [throughDay], with peak-month overrides, and
     * not before [startsOn].
     */
    fun billsPlan(
        month: YearMonth,
        throughDay: Int,
        bills: List<BillDef>,
        startsOn: LocalDate? = null,
    ): Long {
        val firstDay = firstPlannedDay(month, startsOn)
        val lastDay = throughDay.coerceIn(0, month.lengthOfMonth())
        if (lastDay < firstDay) return 0
        var total = 0L
        for (bill in bills.filter { it.enabled }) {
            val amount = if (month.monthValue in bill.peakMonths) {
                bill.peakAmountMinor ?: bill.amountMinor
            } else {
                bill.amountMinor
            }
            total += amount * occurrences(bill, month, firstDay, lastDay)
        }
        return total
    }

    private fun occurrences(bill: BillDef, month: YearMonth, firstDay: Int, lastDay: Int): Int = when (bill.schedule) {
        BillSchedule.DAY_OF_MONTH -> {
            val day = bill.dayOfMonth?.let { MoneyClock.clampDay(month, it).dayOfMonth }
            if (day != null && day in firstDay..lastDay) 1 else 0
        }

        BillSchedule.EVERY_N_DAYS -> {
            val step = bill.everyNDays ?: 0
            val anchorMillis = bill.anchorAt
            if (step <= 0 || anchorMillis == null) {
                0
            } else {
                val anchor = MoneyClock.dateOf(anchorMillis)
                val start = month.atDay(firstDay)
                val end = month.atDay(lastDay)
                var date = if (!anchor.isBefore(start)) {
                    anchor
                } else {
                    val gap = ChronoUnit.DAYS.between(anchor, start)
                    anchor.plusDays(((gap + step - 1) / step) * step)
                }
                var count = 0
                while (!date.isAfter(end)) {
                    count++
                    date = date.plusDays(step.toLong())
                }
                count
            }
        }
    }

    /**
     * Fun is one pot that rolls forward: what is left at the end of a month is added to the next,
     * and an overspend carries as a negative, so it eats into next month on purpose. Nothing is
     * added for days before [startsOn], so a part month cannot hand its unlogged half on.
     */
    fun funChain(
        from: YearMonth,
        to: YearMonth,
        funPerMonth: Long,
        actualByMonth: Map<YearMonth, Long>,
        startsOn: LocalDate? = null,
    ): Map<YearMonth, FunState> {
        val out = LinkedHashMap<YearMonth, FunState>()
        var carry = 0L
        var month = from
        while (!month.isAfter(to)) {
            val budget = funBudget(month, funPerMonth, startsOn)
            val available = carry + budget
            val actual = actualByMonth[month] ?: 0L
            val left = available - actual
            out[month] = FunState(carry, budget, available, actual, left)
            carry = left
            month = month.plusMonths(1)
        }
        return out
    }

    /** Spending actuals for one month, grouped. Pass-through is kept apart. */
    fun actuals(transactions: List<TxLine>): Map<CategoryGroup, Long> =
        transactions
            .filter { it.kind == TxKind.SPENDING && it.categoryGroup != null }
            .groupBy { it.categoryGroup!! }
            .mapValues { (_, rows) -> rows.sumOf { it.amountMinor } }

    fun report(
        month: YearMonth,
        throughDay: Int,
        plan: PlanInput,
        monthTransactions: List<TxLine>,
        funState: FunState,
    ): MonthReport {
        val actual = actuals(monthTransactions)
        val daily = GroupFigures(
            plan = dailyPlan(month, throughDay, plan),
            actual = actual[CategoryGroup.DAILY] ?: 0,
        )
        val funFigures = GroupFigures(
            plan = funBudget(month, plan.funPerMonthMinor, plan.startsOn),
            actual = actual[CategoryGroup.FUN] ?: 0,
        )
        val bills = GroupFigures(
            plan = billsPlan(month, throughDay, plan.bills, plan.startsOn),
            actual = actual[CategoryGroup.BILLS] ?: 0,
        )
        // A one-off is by definition unplanned, so every rupee of it is drift.
        val oneOff = GroupFigures(plan = 0, actual = actual[CategoryGroup.ONE_OFF] ?: 0)

        // Spending the app captured but could not attribute still left the account, so it
        // belongs in the headline figure even though it belongs to no group yet. Leaving it
        // out made Home claim nothing had been spent while the balance said otherwise.
        val uncategorised = monthTransactions
            .filter { it.kind == TxKind.SPENDING && it.categoryGroup == null }
            .sumOf { it.amountMinor }

        val total = GroupFigures(
            plan = daily.plan + funFigures.plan + bills.plan + oneOff.plan,
            actual = daily.actual + funFigures.actual + bills.actual + oneOff.actual + uncategorised,
        )

        val passThrough = monthTransactions.filter { it.kind == TxKind.PASS_THROUGH }
        return MonthReport(
            month = month,
            throughDay = throughDay,
            daily = daily,
            fun_ = funFigures,
            bills = bills,
            oneOff = oneOff,
            total = total,
            uncategorisedMinor = uncategorised,
            funState = funState,
            passThroughOut = passThrough.filter { !it.inflow }.sumOf { it.amountMinor },
            passThroughIn = passThrough.filter { it.inflow }.sumOf { it.amountMinor },
        )
    }

    /**
     * Determines payday status for the current month. If a SALARY transaction already landed
     * this month, returns [PaydayStatus.Arrived]; otherwise handles both FIXED and WINDOW modes.
     */
    fun paydayStatus(
        now: Long,
        plan: PlanInput,
        monthTransactions: List<TxLine>,
    ): PaydayStatus {
        val today = MoneyClock.dateOf(now)
        val thisMonth = YearMonth.from(today)
        val nextMonth = thisMonth.plusMonths(1)

        val arrivedTx = monthTransactions
            .filter { it.kind == TxKind.MONEY_IN && it.incomeKind == IncomeKind.SALARY }
            .maxByOrNull { it.occurredAt }

        val startDay = if (plan.salaryMode == SalaryMode.WINDOW) {
            minOf(plan.salaryWindowStart, plan.salaryWindowEnd).coerceIn(1, 31)
        } else {
            plan.salaryDay.coerceIn(1, 31)
        }
        val endDay = if (plan.salaryMode == SalaryMode.WINDOW) {
            maxOf(plan.salaryWindowStart, plan.salaryWindowEnd).coerceIn(1, 31)
        } else {
            plan.salaryDay.coerceIn(1, 31)
        }

        if (arrivedTx != null) {
            val nextStart = MoneyClock.clampDay(nextMonth, startDay)
            val nextEnd = MoneyClock.clampDay(nextMonth, endDay)
            return PaydayStatus.Arrived(
                onDate = MoneyClock.dateOf(arrivedTx.occurredAt),
                daysToNextStart = ChronoUnit.DAYS.between(today, nextStart).toInt().coerceAtLeast(0),
                daysToNextEnd = ChronoUnit.DAYS.between(today, nextEnd).toInt().coerceAtLeast(0),
            )
        }

        if (plan.salaryMode == SalaryMode.FIXED) {
            val next = MoneyClock.nextSalaryDate(now, plan.salaryDay)
            return PaydayStatus.FixedCountdown(
                nextDate = next,
                daysRemaining = ChronoUnit.DAYS.between(today, next).toInt().coerceAtLeast(0),
            )
        }

        val winStart = MoneyClock.clampDay(thisMonth, startDay)
        val winEnd = MoneyClock.clampDay(thisMonth, endDay)
        return when {
            today.isBefore(winStart) -> PaydayStatus.WindowCountdown(
                windowStart = winStart,
                windowEnd = winEnd,
                minDays = ChronoUnit.DAYS.between(today, winStart).toInt(),
                maxDays = ChronoUnit.DAYS.between(today, winEnd).toInt(),
            )
            !today.isAfter(winEnd) -> PaydayStatus.InWindow(
                windowStart = winStart,
                windowEnd = winEnd,
                daysLeftInWindow = ChronoUnit.DAYS.between(today, winEnd).toInt(),
            )
            else -> {
                val nextStart = MoneyClock.clampDay(nextMonth, startDay)
                val nextEnd = MoneyClock.clampDay(nextMonth, endDay)
                PaydayStatus.WindowCountdown(
                    windowStart = nextStart,
                    windowEnd = nextEnd,
                    minDays = ChronoUnit.DAYS.between(today, nextStart).toInt(),
                    maxDays = ChronoUnit.DAYS.between(today, nextEnd).toInt(),
                )
            }
        }
    }

    /**
     * Projects the Spend balance on the day before the next conservative salary date.
     * For WINDOW mode, uses the latest day of the window so you are never caught short by a late
     * salary. Subtracts planned daily spending for tomorrow..day-before-salary.
     */
    fun projectedSpendBeforeSalary(
        now: Long,
        currentSpendMinor: Long,
        plan: PlanInput,
        payday: PaydayStatus,
    ): Long {
        val today = MoneyClock.dateOf(now)
        val conservativePayday = when (payday) {
            is PaydayStatus.Arrived -> today.plusDays(payday.daysToNextEnd.toLong())
            is PaydayStatus.InWindow -> payday.windowEnd
            is PaydayStatus.FixedCountdown -> payday.nextDate
            is PaydayStatus.WindowCountdown -> payday.windowEnd
        }
        val dayBefore = conservativePayday.minusDays(1)
        val tomorrow = today.plusDays(1)
        if (dayBefore.isBefore(tomorrow)) return currentSpendMinor
        val upcomingDaily = dailyPlanRange(tomorrow, dayBefore, plan)
        return currentSpendMinor - upcomingDaily
    }

    /**
     * Builds the Salary Day Checklist for all enabled [MoveAnchor.ON_SALARY_DAY] moves.
     * Resolves [PlannedMoveDef.useFullCardOwed] dynamically against current card balances and
     * auto-checks any item whose matching MOVE transaction already occurred on/after [salaryDate].
     */
    fun salaryChecklist(
        salaryDate: LocalDate,
        moves: List<PlannedMoveDef>,
        monthTransactions: List<TxLine>,
        balancesByAccount: Map<Long, Long>,
    ): List<SalaryChecklistItem> {
        val salaryStartMillis = MoneyClock.startOfDay(salaryDate)
        val movesAfterSalary = monthTransactions.filter {
            it.kind == TxKind.MOVE && it.occurredAt >= salaryStartMillis
        }
        return moves
            .filter { it.enabled && it.anchor == MoveAnchor.ON_SALARY_DAY }
            .map { move ->
                val done = movesAfterSalary.any { tx ->
                    val sameAccounts = move.fromAccountId != null && move.toAccountId != null &&
                        tx.accountId == move.fromAccountId && tx.counterAccountId == move.toAccountId
                    val sameKind = tx.moveKind == move.moveKind &&
                        (move.toAccountId == null || tx.counterAccountId == move.toAccountId)
                    sameAccounts || sameKind
                }
                val resolvedAmount = if (move.useFullCardOwed && move.toAccountId != null) {
                    (balancesByAccount[move.toAccountId] ?: move.amountMinor).coerceAtLeast(0L)
                } else {
                    move.amountMinor
                }
                SalaryChecklistItem(
                    moveId = move.id,
                    label = move.label,
                    moveKind = move.moveKind,
                    amountMinor = resolvedAmount,
                    fromAccountId = move.fromAccountId,
                    toAccountId = move.toAccountId,
                    completed = done,
                )
            }
    }
}
