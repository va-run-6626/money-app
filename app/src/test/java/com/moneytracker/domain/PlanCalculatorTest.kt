package com.moneytracker.domain

import com.moneytracker.domain.model.BillSchedule
import com.moneytracker.domain.model.CategoryGroup
import com.moneytracker.domain.model.TxKind
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class PlanCalculatorTest {

    // Three day types, as in the sheet: near office, far office, Sunday.
    private val near = DayTypeDef(1, "Near office", 30_000)   // ₹300
    private val far = DayTypeDef(2, "Far office", 50_000)     // ₹500
    private val sunday = DayTypeDef(3, "Sunday", 10_000)      // ₹100

    private val weekdays = mapOf(
        1 to near.id, 2 to far.id, 3 to near.id, 4 to far.id, 5 to near.id,
        6 to near.id, 7 to sunday.id,
    )

    private val plan = PlanInput(
        netSalaryMinor = 8_500_000,
        salaryDay = 1,
        funPerMonthMinor = 500_000, // ₹5,000
        dayTypes = listOf(near, far, sunday),
        weekdays = weekdays,
        bills = emptyList(),
    )

    private fun at(date: LocalDate): Long = MoneyClock.startOfDay(date)

    private fun spend(group: CategoryGroup, amount: Long, date: LocalDate) = TxLine(
        kind = TxKind.SPENDING,
        amountMinor = amount,
        accountId = 1,
        counterAccountId = null,
        inflow = false,
        occurredAt = at(date),
        categoryGroup = group,
    )

    @Test
    fun `daily plan adds up each day's own budget`() {
        // March 2026 starts on a Sunday.
        val march = YearMonth.of(2026, 3)
        assertEquals(LocalDate.of(2026, 3, 1).dayOfWeek.value, 7)
        // Day 1 Sunday ₹100, day 2 Monday ₹300, day 3 Tuesday ₹500.
        assertEquals(10_000L, PlanCalculator.dailyPlan(march, 1, plan))
        assertEquals(40_000L, PlanCalculator.dailyPlan(march, 2, plan))
        assertEquals(90_000L, PlanCalculator.dailyPlan(march, 3, plan))
    }

    @Test
    fun `a whole month of daily budget is the sum of its weekdays`() {
        val february = YearMonth.of(2026, 2) // 28 days, exactly four of each weekday
        val expected = 4 * (near.amountMinor * 4 + far.amountMinor * 2 + sunday.amountMinor)
        assertEquals(expected, PlanCalculator.dailyPlan(february, 28, plan))
    }

    @Test
    fun `an unmapped weekday simply plans nothing`() {
        val sparse = plan.copy(weekdays = mapOf(1 to near.id))
        val march = YearMonth.of(2026, 3)
        // Only the two Mondays within the first ten days count.
        assertEquals(60_000L, PlanCalculator.dailyPlan(march, 10, sparse))
    }

    @Test
    fun `day zero plans nothing and overshooting the month is clamped`() {
        val march = YearMonth.of(2026, 3)
        assertEquals(0L, PlanCalculator.dailyPlan(march, 0, plan))
        assertEquals(
            PlanCalculator.dailyPlan(march, 31, plan),
            PlanCalculator.dailyPlan(march, 99, plan),
        )
    }

    @Test
    fun `a bill counts once its day of month has arrived`() {
        val rent = BillDef(1, "Rent", 2_000_000, dayOfMonth = 5)
        val march = YearMonth.of(2026, 3)
        assertEquals(0L, PlanCalculator.billsPlan(march, 4, listOf(rent)))
        assertEquals(2_000_000L, PlanCalculator.billsPlan(march, 5, listOf(rent)))
        assertEquals(2_000_000L, PlanCalculator.billsPlan(march, 31, listOf(rent)))
    }

    @Test
    fun `a bill on the 31st still lands in a short month`() {
        val bill = BillDef(1, "Card bill", 500_000, dayOfMonth = 31)
        val february = YearMonth.of(2026, 2)
        assertEquals(0L, PlanCalculator.billsPlan(february, 27, listOf(bill)))
        assertEquals(500_000L, PlanCalculator.billsPlan(february, 28, listOf(bill)))
    }

    @Test
    fun `peak months use the higher amount`() {
        val power = BillDef(
            id = 1,
            name = "Electricity",
            amountMinor = 120_000,
            dayOfMonth = 10,
            peakAmountMinor = 400_000,
            peakMonths = setOf(4, 5, 6),
        )
        assertEquals(120_000L, PlanCalculator.billsPlan(YearMonth.of(2026, 3), 31, listOf(power)))
        assertEquals(400_000L, PlanCalculator.billsPlan(YearMonth.of(2026, 5), 31, listOf(power)))
    }

    @Test
    fun `an every N days bill can fall more than once in a month`() {
        val anchor = at(LocalDate.of(2026, 1, 1))
        val milk = BillDef(
            id = 1,
            name = "Milk",
            amountMinor = 60_000,
            schedule = BillSchedule.EVERY_N_DAYS,
            everyNDays = 10,
            anchorAt = anchor,
        )
        // January: 1st, 11th, 21st, 31st.
        assertEquals(240_000L, PlanCalculator.billsPlan(YearMonth.of(2026, 1), 31, listOf(milk)))
        assertEquals(120_000L, PlanCalculator.billsPlan(YearMonth.of(2026, 1), 15, listOf(milk)))
    }

    @Test
    fun `an every N days bill picks up correctly in a later month`() {
        val anchor = at(LocalDate.of(2026, 1, 1))
        val milk = BillDef(
            id = 1,
            name = "Milk",
            amountMinor = 60_000,
            schedule = BillSchedule.EVERY_N_DAYS,
            everyNDays = 10,
            anchorAt = anchor,
        )
        // After 31 Jan the run continues 10 Feb, 20 Feb, then 2 Mar: February has two.
        assertEquals(120_000L, PlanCalculator.billsPlan(YearMonth.of(2026, 2), 28, listOf(milk)))
        // And the run keeps its phase across the month boundary rather than restarting.
        assertEquals(60_000L, PlanCalculator.billsPlan(YearMonth.of(2026, 2), 10, listOf(milk)))
    }

    @Test
    fun `a disabled bill is not planned`() {
        val bill = BillDef(1, "Gym", 100_000, dayOfMonth = 1, enabled = false)
        assertEquals(0L, PlanCalculator.billsPlan(YearMonth.of(2026, 3), 31, listOf(bill)))
    }

    @Test
    fun `fun left rolls into the next month`() {
        val chain = PlanCalculator.funChain(
            from = YearMonth.of(2026, 1),
            to = YearMonth.of(2026, 3),
            funPerMonth = 500_000,
            actualByMonth = mapOf(
                YearMonth.of(2026, 1) to 300_000, // ₹2,000 left
                YearMonth.of(2026, 2) to 400_000,
            ),
        )
        assertEquals(500_000L, chain[YearMonth.of(2026, 1)]!!.available)
        assertEquals(200_000L, chain[YearMonth.of(2026, 1)]!!.left)
        assertEquals(700_000L, chain[YearMonth.of(2026, 2)]!!.available)
        assertEquals(300_000L, chain[YearMonth.of(2026, 2)]!!.left)
        assertEquals(800_000L, chain[YearMonth.of(2026, 3)]!!.available)
    }

    @Test
    fun `overspending fun eats into the next month`() {
        val chain = PlanCalculator.funChain(
            from = YearMonth.of(2026, 1),
            to = YearMonth.of(2026, 2),
            funPerMonth = 500_000,
            actualByMonth = mapOf(YearMonth.of(2026, 1) to 800_000), // ₹3,000 over
        )
        assertEquals(-300_000L, chain[YearMonth.of(2026, 1)]!!.left)
        assertEquals(-300_000L, chain[YearMonth.of(2026, 2)]!!.carryIn)
        assertEquals(200_000L, chain[YearMonth.of(2026, 2)]!!.available)
    }

    @Test
    fun `drift is positive when over plan and negative when under`() {
        assertEquals(5_000L, GroupFigures(plan = 10_000, actual = 15_000).drift)
        assertEquals(-5_000L, GroupFigures(plan = 10_000, actual = 5_000).drift)
        assertEquals(0L, GroupFigures(plan = 10_000, actual = 10_000).drift)
    }

    @Test
    fun `a month report splits actuals by group and keeps pass-through apart`() {
        val march = YearMonth.of(2026, 3)
        val transactions = listOf(
            spend(CategoryGroup.DAILY, 20_000, LocalDate.of(2026, 3, 1)),
            spend(CategoryGroup.DAILY, 30_000, LocalDate.of(2026, 3, 2)),
            spend(CategoryGroup.FUN, 150_000, LocalDate.of(2026, 3, 2)),
            spend(CategoryGroup.ONE_OFF, 700_000, LocalDate.of(2026, 3, 3)),
            TxLine(TxKind.PASS_THROUGH, 90_000, 1, null, false, at(LocalDate.of(2026, 3, 2))),
            TxLine(TxKind.PASS_THROUGH, 40_000, 1, null, true, at(LocalDate.of(2026, 3, 3))),
            // Neither of these is spending and neither may touch the report.
            TxLine(TxKind.MOVE, 2_000_000, 1, 2, false, at(LocalDate.of(2026, 3, 1))),
            TxLine(TxKind.MONEY_IN, 8_500_000, 1, null, true, at(LocalDate.of(2026, 3, 1))),
        )
        val funState = FunState(0, 500_000, 500_000, 150_000, 350_000)
        val report = PlanCalculator.report(march, 3, plan, transactions, funState)

        assertEquals(50_000L, report.daily.actual)
        assertEquals(90_000L, report.daily.plan) // Sun ₹100 + Mon ₹300 + Tue ₹500
        assertEquals(-40_000L, report.daily.drift)
        assertEquals(150_000L, report.fun_.actual)
        assertEquals(700_000L, report.oneOff.actual)
        assertEquals(700_000L, report.oneOff.drift) // every one-off rupee is drift
        assertEquals(0L, report.bills.actual)
        assertEquals(900_000L, report.total.actual)
        assertEquals(90_000L, report.passThroughOut)
        assertEquals(40_000L, report.passThroughIn)
    }

    @Test
    fun `uncategorised spending is counted but never guessed into a group`() {
        val march = YearMonth.of(2026, 3)
        val transactions = listOf(
            TxLine(TxKind.SPENDING, 25_000, 1, null, false, at(LocalDate.of(2026, 3, 1)), null),
        )
        val report = PlanCalculator.report(
            march, 1, plan, transactions, FunState(0, 500_000, 500_000, 0, 500_000),
        )
        // No group is guessed at...
        assertEquals(0L, report.daily.actual)
        assertEquals(0L, report.fun_.actual)
        assertEquals(0L, report.bills.actual)
        assertEquals(0L, report.oneOff.actual)
        // ...but the money did leave the account, so the month's total has to say so. This
        // used to assert zero, which let Home claim nothing had been spent while the balance
        // disagreed. See UncategorisedSpendTest.
        assertEquals(25_000L, report.total.actual)
        assertEquals(25_000L, report.uncategorisedMinor)
    }
}
