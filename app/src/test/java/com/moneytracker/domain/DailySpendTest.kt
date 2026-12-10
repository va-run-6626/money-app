package com.moneytracker.domain

import com.moneytracker.domain.model.CategoryGroup
import com.moneytracker.domain.model.TxKind
import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Test

/** The month screen's bars: one per day, and they have to agree with the total above them. */
class DailySpendTest {

    private val december = YearMonth.of(2026, 12)

    private fun tx(
        day: Int,
        minor: Long,
        kind: TxKind = TxKind.SPENDING,
        group: CategoryGroup? = CategoryGroup.DAILY,
        month: YearMonth = december,
    ) = TxLine(
        kind = kind,
        amountMinor = minor,
        accountId = 1,
        counterAccountId = null,
        inflow = false,
        occurredAt = MoneyClock.startOfDay(month.atDay(day)) + 9 * 3600_000L,
        categoryGroup = group,
    )

    @Test
    fun `there is one bar for every day of the month, in order`() {
        val spend = PlanCalculator.dailySpend(december, listOf(tx(1, 100_00)))
        assertEquals(31, spend.size)
        assertEquals(100_00, spend.first())
        assertEquals(0L, spend.last())
    }

    @Test
    fun `february knows how long it is`() {
        assertEquals(28, PlanCalculator.dailySpend(YearMonth.of(2026, 2), emptyList()).size)
        assertEquals(29, PlanCalculator.dailySpend(YearMonth.of(2028, 2), emptyList()).size)
    }

    @Test
    fun `several payments on one day add up into that day`() {
        val spend = PlanCalculator.dailySpend(
            december,
            listOf(tx(8, 1_00), tx(8, 100_00), tx(8, 40_00)),
        )
        assertEquals(141_00, spend[7])
    }

    @Test
    fun `uncategorised spending is counted, because the money still left`() {
        val spend = PlanCalculator.dailySpend(december, listOf(tx(3, 101_00, group = null)))
        assertEquals(101_00, spend[2])
    }

    @Test
    fun `moves and money in are not spending and never raise a bar`() {
        val spend = PlanCalculator.dailySpend(
            december,
            listOf(
                tx(5, 5_000_00, kind = TxKind.MOVE, group = null),
                tx(5, 900_00, kind = TxKind.MONEY_IN, group = null),
                tx(5, 50_00, kind = TxKind.ADJUSTMENT, group = null),
                tx(5, 20_00),
            ),
        )
        assertEquals(20_00, spend[4])
    }

    @Test
    fun `another month's payments cannot leak into this one`() {
        val spend = PlanCalculator.dailySpend(
            december,
            listOf(tx(2, 500_00, month = YearMonth.of(2026, 11)), tx(2, 30_00)),
        )
        assertEquals(30_00, spend[1])
    }

    @Test
    fun `the bars add up to what the report calls the total`() {
        val rows = listOf(tx(1, 100_00), tx(9, 250_00), tx(9, 50_00, group = null), tx(20, 75_00))
        val report = PlanCalculator.report(
            month = december,
            throughDay = 31,
            plan = PlanInput(),
            monthTransactions = rows,
            funState = FunState(0, 0, 0, 0, 0),
        )
        assertEquals(report.total.actual, PlanCalculator.dailySpend(december, rows).sum())
    }
}
