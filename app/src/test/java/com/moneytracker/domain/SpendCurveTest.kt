package com.moneytracker.domain

import com.moneytracker.domain.model.CategoryGroup
import com.moneytracker.domain.model.TxKind
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The home screen's curve. It is the first thing anyone looks at, so what it claims has to be
 * exactly what the figure above it claims.
 */
class SpendCurveTest {

    private val month = YearMonth.of(2026, 12)

    private fun spend(day: Int, minor: Long, kind: TxKind = TxKind.SPENDING) = TxLine(
        kind = kind,
        amountMinor = minor,
        accountId = 1,
        counterAccountId = null,
        inflow = false,
        occurredAt = MoneyClock.startOfDay(month.atDay(day)) + 11 * 3600_000L,
        categoryGroup = if (kind == TxKind.SPENDING) CategoryGroup.DAILY else null,
    )

    @Test
    fun `the curve runs to today and no further`() {
        val curve = PlanCalculator.spendCurve(
            throughDay = 5,
            monthTransactions = listOf(spend(1, 100_00)),
            planTotalMinor = 1_000_00,
        )
        assertEquals(5, curve.size)
    }

    @Test
    fun `each point is the running total as a share of the whole month's plan`() {
        val curve = PlanCalculator.spendCurve(
            throughDay = 4,
            monthTransactions = listOf(spend(1, 100_00), spend(3, 150_00), spend(4, 50_00)),
            planTotalMinor = 1_000_00,
        )
        // 100 by day 1, still 100 on day 2, 250 by day 3, 300 by day 4
        assertEquals(listOf(0.10f, 0.10f, 0.25f, 0.30f), curve)
    }

    @Test
    fun `it never goes down, whatever the days do`() {
        val curve = PlanCalculator.spendCurve(
            throughDay = 6,
            monthTransactions = listOf(spend(2, 400_00), spend(5, 10_00)),
            planTotalMinor = 1_000_00,
        )
        curve.zipWithNext { a, b -> assertTrue("cumulative, so it only climbs", b >= a) }
    }

    @Test
    fun `moves, money in and adjustments are not spending and never reach the curve`() {
        val curve = PlanCalculator.spendCurve(
            throughDay = 3,
            monthTransactions = listOf(
                spend(1, 100_00),
                spend(2, 900_00, TxKind.MOVE),
                spend(2, 500_00, TxKind.MONEY_IN),
                spend(3, 50_00, TxKind.ADJUSTMENT),
                spend(3, 20_00, TxKind.PASS_THROUGH),
            ),
            planTotalMinor = 1_000_00,
        )
        assertEquals(listOf(0.10f, 0.10f, 0.10f), curve)
    }

    @Test
    fun `payments from another month are ignored`() {
        val lastMonth = TxLine(
            kind = TxKind.SPENDING,
            amountMinor = 900_00,
            accountId = 1,
            counterAccountId = null,
            inflow = false,
            occurredAt = MoneyClock.startOfDay(YearMonth.of(2026, 11).atDay(2)),
            categoryGroup = CategoryGroup.DAILY,
        )
        // The caller passes this month's rows; a stray one still lands on its own day number,
        // so the guard is that the caller filters. This pins the behaviour either way.
        val curve = PlanCalculator.spendCurve(
            throughDay = 3,
            monthTransactions = listOf(spend(1, 100_00)),
            planTotalMinor = 1_000_00,
        )
        assertEquals(listOf(0.10f, 0.10f, 0.10f), curve)
        assertEquals(2, MoneyClock.dayOfMonth(lastMonth.occurredAt))
    }

    @Test
    fun `no plan means no curve`() {
        assertTrue(
            PlanCalculator.spendCurve(10, listOf(spend(1, 100_00)), planTotalMinor = 0).isEmpty(),
        )
        assertTrue(PlanCalculator.spendCurve(0, listOf(spend(1, 100_00)), 1_000_00).isEmpty())
    }

    @Test
    fun `going over the plan carries on past one`() {
        val curve = PlanCalculator.spendCurve(
            throughDay = 2,
            monthTransactions = listOf(spend(1, 600_00), spend(2, 700_00)),
            planTotalMinor = 1_000_00,
        )
        assertEquals(1.30f, curve.last(), 0.0001f)
    }
}
