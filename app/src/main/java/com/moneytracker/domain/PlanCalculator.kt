package com.moneytracker.domain

import com.moneytracker.domain.model.BillSchedule
import com.moneytracker.domain.model.CategoryGroup
import com.moneytracker.domain.model.TxKind
import java.time.YearMonth
import java.time.temporal.ChronoUnit

data class DayTypeDef(val id: Long, val name: String, val amountMinor: Long)

data class BillDef(
    val id: Long,
    val name: String,
    val amountMinor: Long,
    val schedule: BillSchedule = BillSchedule.DAY_OF_MONTH,
    val dayOfMonth: Int? = null,
    val everyNDays: Int? = null,
    val anchorAt: Long? = null,
    /** Utilities that cost more in some months. */
    val peakAmountMinor: Long? = null,
    val peakMonths: Set<Int> = emptySet(),
    val enabled: Boolean = true,
)

data class PlanInput(
    val netSalaryMinor: Long = 0,
    val salaryDay: Int = 1,
    val funPerMonthMinor: Long = 0,
    val dayTypes: List<DayTypeDef> = emptyList(),
    /** ISO weekday (1 = Monday) to day type id. A weekday with no mapping plans nothing. */
    val weekdays: Map<Int, Long?> = emptyMap(),
    val bills: List<BillDef> = emptyList(),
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
    val funState: FunState,
    /** Shown on its own line, never counted as own spending. */
    val passThroughOut: Long,
    val passThroughIn: Long,
)

/**
 * Plan versus actual, for a whole month or "to date" within the current one.
 *
 * Pass-through never enters any plan, actual or drift figure. Moves and money in are not spending
 * and never appear here either.
 */
object PlanCalculator {

    /** Sum of the daily budget for days 1..[throughDay], by each day's weekday type. */
    fun dailyPlan(month: YearMonth, throughDay: Int, plan: PlanInput): Long {
        val byId = plan.dayTypes.associateBy { it.id }
        var total = 0L
        for (day in 1..throughDay.coerceIn(0, month.lengthOfMonth())) {
            val weekday = month.atDay(day).dayOfWeek.value
            val amount = plan.weekdays[weekday]?.let { byId[it]?.amountMinor } ?: 0L
            total += amount
        }
        return total
    }

    /** Bills whose scheduled date falls on or before [throughDay], with peak-month overrides. */
    fun billsPlan(month: YearMonth, throughDay: Int, bills: List<BillDef>): Long {
        val lastDay = throughDay.coerceIn(0, month.lengthOfMonth())
        if (lastDay == 0) return 0
        var total = 0L
        for (bill in bills.filter { it.enabled }) {
            val amount = if (month.monthValue in bill.peakMonths) {
                bill.peakAmountMinor ?: bill.amountMinor
            } else {
                bill.amountMinor
            }
            total += amount * occurrences(bill, month, lastDay)
        }
        return total
    }

    private fun occurrences(bill: BillDef, month: YearMonth, lastDay: Int): Int = when (bill.schedule) {
        BillSchedule.DAY_OF_MONTH -> {
            val day = bill.dayOfMonth?.let { MoneyClock.clampDay(month, it).dayOfMonth }
            if (day != null && day <= lastDay) 1 else 0
        }

        BillSchedule.EVERY_N_DAYS -> {
            val step = bill.everyNDays ?: 0
            val anchorMillis = bill.anchorAt
            if (step <= 0 || anchorMillis == null) {
                0
            } else {
                val anchor = MoneyClock.dateOf(anchorMillis)
                val start = month.atDay(1)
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
     * and an overspend carries as a negative, so it eats into next month on purpose.
     */
    fun funChain(
        from: YearMonth,
        to: YearMonth,
        funPerMonth: Long,
        actualByMonth: Map<YearMonth, Long>,
    ): Map<YearMonth, FunState> {
        val out = LinkedHashMap<YearMonth, FunState>()
        var carry = 0L
        var month = from
        while (!month.isAfter(to)) {
            val available = carry + funPerMonth
            val actual = actualByMonth[month] ?: 0L
            val left = available - actual
            out[month] = FunState(carry, funPerMonth, available, actual, left)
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
            plan = plan.funPerMonthMinor,
            actual = actual[CategoryGroup.FUN] ?: 0,
        )
        val bills = GroupFigures(
            plan = billsPlan(month, throughDay, plan.bills),
            actual = actual[CategoryGroup.BILLS] ?: 0,
        )
        // A one-off is by definition unplanned, so every rupee of it is drift.
        val oneOff = GroupFigures(plan = 0, actual = actual[CategoryGroup.ONE_OFF] ?: 0)

        val total = GroupFigures(
            plan = daily.plan + funFigures.plan + bills.plan + oneOff.plan,
            actual = daily.actual + funFigures.actual + bills.actual + oneOff.actual,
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
            funState = funState,
            passThroughOut = passThrough.filter { !it.inflow }.sumOf { it.amountMinor },
            passThroughIn = passThrough.filter { it.inflow }.sumOf { it.amountMinor },
        )
    }
}
