package com.moneytracker.domain

import com.moneytracker.domain.model.CategoryGroup
import com.moneytracker.domain.model.IncomeKind
import com.moneytracker.domain.model.MoveKind
import com.moneytracker.domain.model.TxKind
import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The sums behind "Vs last month" and the monthly summary. All figures are made up. */
class MonthSummaryTest {

    private val november = YearMonth.of(2026, 11)
    private val december = YearMonth.of(2026, 12)

    private fun at(month: YearMonth, day: Int) =
        MoneyClock.startOfDay(LocalDate.of(month.year, month.monthValue, day)) + 12 * 3_600_000L

    private fun spend(amount: Long, group: CategoryGroup?, month: YearMonth, day: Int) = TxLine(
        kind = TxKind.SPENDING,
        amountMinor = amount,
        accountId = 1,
        counterAccountId = null,
        inflow = false,
        occurredAt = at(month, day),
        categoryGroup = group,
    )

    private fun moneyIn(amount: Long, month: YearMonth, day: Int) = TxLine(
        kind = TxKind.MONEY_IN,
        amountMinor = amount,
        accountId = 1,
        counterAccountId = null,
        inflow = true,
        occurredAt = at(month, day),
        incomeKind = IncomeKind.SALARY,
    )

    private fun move(amount: Long, kind: MoveKind, month: YearMonth, day: Int) = TxLine(
        kind = TxKind.MOVE,
        amountMinor = amount,
        accountId = 1,
        counterAccountId = 2,
        inflow = false,
        occurredAt = at(month, day),
        moveKind = kind,
    )

    private fun passThrough(amount: Long, month: YearMonth, day: Int) = TxLine(
        kind = TxKind.PASS_THROUGH,
        amountMinor = amount,
        accountId = 1,
        counterAccountId = null,
        inflow = false,
        occurredAt = at(month, day),
    )

    @Test
    fun `each group sits next to the same group last month`() {
        val now = listOf(spend(300_00, CategoryGroup.DAILY, december, 3), spend(50_00, CategoryGroup.FUN, december, 4))
        val before = listOf(spend(200_00, CategoryGroup.DAILY, november, 3), spend(120_00, CategoryGroup.BILLS, november, 5))

        val result = MonthSummary.compare(december, november, 31, now, before)

        assertEquals(4, result.rows.size)
        val daily = result.rows.first { it.group == CategoryGroup.DAILY }
        assertEquals(300_00, daily.now)
        assertEquals(200_00, daily.before)
        assertEquals(100_00, daily.change)
        val bills = result.rows.first { it.group == CategoryGroup.BILLS }
        assertEquals(-120_00, bills.change)
        assertEquals(350_00, result.totalNow)
        assertEquals(320_00, result.totalBefore)
        assertEquals(30_00, result.change)
    }

    @Test
    fun `spending with no group gets its own row only when there is some`() {
        val none = MonthSummary.compare(december, november, 31, emptyList(), emptyList())
        assertTrue(none.rows.all { it.group != null })

        val some = MonthSummary.compare(december, november, 31, listOf(spend(40_00, null, december, 2)), emptyList())
        val loose = some.rows.last()
        assertNull(loose.group)
        assertEquals(40_00, loose.now)
        assertEquals(40_00, some.totalNow)
    }

    @Test
    fun `a month under way is set against the same days of the last one`() {
        val before = listOf(
            spend(100_00, CategoryGroup.DAILY, november, 5),
            spend(900_00, CategoryGroup.DAILY, november, 25),
        )
        val sameDays = MonthSummary.upToDay(before, 10)
        assertEquals(listOf(100_00L), sameDays.map { it.amountMinor })
    }

    @Test
    fun `moves into savings are counted, other moves and spending are not`() {
        val lines = listOf(
            move(2_000_00, MoveKind.SAVED, november, 2),
            move(500_00, MoveKind.SAVED, november, 20),
            move(7_000_00, MoveKind.CARD_PAYMENT, november, 6),
            spend(300_00, CategoryGroup.DAILY, november, 7),
        )
        assertEquals(2_500_00, MonthSummary.movedToSavings(lines))
    }

    @Test
    fun `kept is money in less spending, with moves and pass-through left out`() {
        val lines = listOf(
            moneyIn(30_000_00, november, 1),
            spend(12_000_00, CategoryGroup.DAILY, november, 4),
            spend(1_000_00, null, november, 9),
            move(5_000_00, MoveKind.SAVED, november, 2),
            passThrough(800_00, november, 11),
        )
        assertEquals(17_000_00, MonthSummary.kept(lines))
    }

    @Test
    fun `a month that cost more than came in keeps a negative`() {
        assertEquals(-450_00, MonthSummary.kept(listOf(spend(450_00, CategoryGroup.FUN, november, 3))))
    }

    @Test
    fun `kept by month covers every month in the range, empty ones as zero`() {
        val lines = listOf(
            moneyIn(1_000_00, YearMonth.of(2026, 9), 1),
            spend(400_00, CategoryGroup.DAILY, november, 3),
        )
        val result = MonthSummary.keptByMonth(lines, YearMonth.of(2026, 9), november)
        assertEquals(
            listOf(YearMonth.of(2026, 9) to 1_000_00L, YearMonth.of(2026, 10) to 0L, november to -400_00L),
            result,
        )
        assertTrue(MonthSummary.keptByMonth(lines, november, YearMonth.of(2026, 9)).isEmpty())
    }

    @Test
    fun `the month in short ranks the groups and reads the plan from the report`() {
        val plan = PlanInput(funPerMonthMinor = 1_000_00)
        val lines = listOf(
            moneyIn(20_000_00, november, 1),
            spend(300_00, CategoryGroup.FUN, november, 3),
            spend(700_00, CategoryGroup.BILLS, november, 4),
            move(1_500_00, MoveKind.SAVED, november, 2),
        )
        val report = PlanCalculator.report(
            month = november,
            throughDay = november.lengthOfMonth(),
            plan = plan,
            monthTransactions = lines,
            funState = FunState(0, 1_000_00, 1_000_00, 300_00, 700_00),
        )

        val short = MonthSummary.inShort(report, lines)

        assertEquals(1_000_00, short.spent)
        assertEquals(1_000_00, short.plan)
        assertEquals(0L, short.drift)
        assertEquals(listOf(CategoryGroup.BILLS, CategoryGroup.FUN), short.biggest.map { it.first })
        assertEquals(1_500_00, short.movedToSavings)
        assertEquals(19_000_00, short.kept)
    }

    @Test
    fun `a finished short month is set against the whole of the month before`() {
        val january = YearMonth.of(2027, 1)
        val february = YearMonth.of(2027, 2)
        val c = MonthSummary.againstLast(
            month = february,
            underWay = false,
            today = 5,
            monthLines = listOf(spend(10_000, CategoryGroup.DAILY, february, 28)),
            previousLines = listOf(
                spend(20_000, CategoryGroup.DAILY, january, 3),
                spend(30_000, CategoryGroup.DAILY, january, 30),
                spend(40_000, CategoryGroup.FUN, january, 31),
            ),
        )
        assertEquals(28, c.throughDay)
        assertEquals(10_000L, c.totalNow)
        assertEquals(90_000L, c.totalBefore)
        assertEquals(50_000L, c.rows.first { it.group == CategoryGroup.DAILY }.before)
    }

    @Test
    fun `a month under way counts only the same days of the month before`() {
        val c = MonthSummary.againstLast(
            month = december,
            underWay = true,
            today = 10,
            monthLines = listOf(spend(5_000, CategoryGroup.DAILY, december, 9)),
            previousLines = listOf(
                spend(7_000, CategoryGroup.DAILY, november, 10),
                spend(9_000, CategoryGroup.DAILY, november, 11),
            ),
        )
        assertEquals(10, c.throughDay)
        assertEquals(10, c.previousThroughDay)
        assertEquals(7_000L, c.totalBefore)
    }

    @Test
    fun `on the 31st a shorter month before counts whole`() {
        val march = YearMonth.of(2027, 3)
        val february = YearMonth.of(2027, 2)
        val c = MonthSummary.againstLast(
            month = march,
            underWay = true,
            today = 31,
            monthLines = emptyList(),
            previousLines = listOf(spend(6_000, CategoryGroup.BILLS, february, 28)),
        )
        assertEquals(28, c.previousThroughDay)
        assertEquals(6_000L, c.totalBefore)
    }
}
