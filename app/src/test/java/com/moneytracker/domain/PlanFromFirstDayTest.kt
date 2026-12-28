package com.moneytracker.domain

import com.moneytracker.domain.model.BillSchedule
import com.moneytracker.domain.model.CategoryGroup
import com.moneytracker.domain.model.TxKind
import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Someone who starts part way through a month is not held to the part before. */
class PlanFromFirstDayTest {

    private val december = YearMonth.of(2026, 12)
    private val january = YearMonth.of(2027, 1)
    private val started = LocalDate.of(2026, 12, 29)

    /** ₹300 every day, ₹3,100 of fun a month, rent on the 5th and a bill on the 30th. */
    private val plan = PlanInput(
        funPerMonthMinor = 3_100_00,
        dayTypes = listOf(DayTypeDef(1, "Any day", 300_00)),
        weekdays = (1..7).associateWith { 1L },
        bills = listOf(
            BillDef(1, "Rent", 10_000_00, dayOfMonth = 5),
            BillDef(2, "Phone", 500_00, dayOfMonth = 30),
        ),
        startsOn = started,
    )

    private fun report(month: YearMonth, day: Int, rows: List<TxLine> = emptyList(), plan: PlanInput = this.plan) =
        PlanCalculator.report(month, day, plan, rows, PlanCalculator.funAlone(month, plan))

    private fun spent(group: CategoryGroup, amount: Long, date: LocalDate) =
        TxLine(TxKind.SPENDING, amount, 1, null, false, MoneyClock.startOfDay(date), group)

    @Test
    fun `on the first day only that day is planned`() {
        val report = report(december, 29)
        assertEquals(300_00L, report.daily.plan)
        assertEquals(0L, report.bills.plan) // The rent went before anything was logged.
        assertEquals(300_00L, report.fun_.plan) // Three days of thirty-one.
        assertEquals(-600_00L, report.total.drift)
    }

    @Test
    fun `the whole of the first month is what is left of it`() {
        val report = report(december, 31)
        assertEquals(900_00L, report.daily.plan)
        assertEquals(500_00L, report.bills.plan)
        assertEquals(300_00L, report.fun_.plan)
    }

    @Test
    fun `the next month is a whole one`() {
        val report = report(january, 31)
        assertEquals(31 * 300_00L, report.daily.plan)
        assertEquals(10_500_00L, report.bills.plan)
        assertEquals(3_100_00L, report.fun_.plan)
    }

    @Test
    fun `fun money from before the start does not reach the next month`() {
        val chain = PlanCalculator.funChain(
            from = december,
            to = january,
            funPerMonth = plan.funPerMonthMinor,
            actualByMonth = mapOf(december to 100_00L),
            startsOn = started,
        )
        assertEquals(200_00L, chain[january]!!.carryIn)
        assertEquals(3_300_00L, chain[january]!!.available)
    }

    @Test
    fun `a month before the start plans nothing`() {
        val november = YearMonth.of(2026, 11)
        assertEquals(0L, report(november, 30).total.plan)
        assertEquals(0, PlanCalculator.plannedDays(november, started))
    }

    @Test
    fun `a bill every few days counts from the start`() {
        val milk = BillDef(
            3, "Milk", 50_00, schedule = BillSchedule.EVERY_N_DAYS, everyNDays = 2,
            anchorAt = MoneyClock.startOfDay(LocalDate.of(2026, 12, 1)),
        )
        assertEquals(16 * 50_00L, PlanCalculator.billsPlan(december, 31, listOf(milk)))
        assertEquals(2 * 50_00L, PlanCalculator.billsPlan(december, 31, listOf(milk), started)) // 29th and 31st
        assertEquals(0L, PlanCalculator.billsPlan(december, 28, listOf(milk), started))
    }

    @Test
    fun `starting on the first, or with no start known, changes nothing`() {
        val rows = listOf(spent(CategoryGroup.DAILY, 250_00, LocalDate.of(2026, 12, 3)))
        val unlimited = report(december, 20, rows, plan.copy(startsOn = null))
        assertEquals(unlimited, report(december, 20, rows, plan.copy(startsOn = LocalDate.of(2026, 12, 1))))
        assertEquals(20 * 300_00L, unlimited.daily.plan)
        assertEquals(3_100_00L, unlimited.fun_.plan)
    }

    @Test
    fun `the start is the first balance, or an earlier payment logged since`() {
        fun day(d: Int) = MoneyClock.startOfDay(LocalDate.of(2026, 12, d))
        assertEquals(started, PlanInput.firstDay(day(29), null))
        assertEquals(started, PlanInput.firstDay(day(29), day(30)))
        assertEquals(LocalDate.of(2026, 12, 28), PlanInput.firstDay(day(29), day(28)))
        assertNull(PlanInput.firstDay(null, null))
    }
}
