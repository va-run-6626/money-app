package com.moneytracker.domain

import com.moneytracker.domain.model.CategoryGroup
import com.moneytracker.domain.model.TxKind
import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * A payment the app captured but could not attribute still left the account. It used to be
 * counted in no group and therefore in no total, so Home could claim nothing had been spent
 * while the balance said otherwise — which is the one lie a ledger must never tell.
 */
class UncategorisedSpendTest {

    private val month = YearMonth.of(2026, 12)

    private val plan = PlanInput(
        netSalaryMinor = 0,
        salaryDay = 1,
        funPerMonthMinor = 2_500_00,
        dayTypes = emptyList(),
        weekdays = emptyMap(),
        bills = emptyList(),
    )

    private val noFun = FunState(0, 2_500_00, 2_500_00, 0, 2_500_00)

    private fun spend(amount: Long, group: CategoryGroup?, day: Int = 8) = TxLine(
        kind = TxKind.SPENDING,
        amountMinor = amount,
        accountId = 1,
        counterAccountId = null,
        inflow = false,
        occurredAt = MoneyClock.startOfDay(LocalDate.of(2026, 12, day)),
        categoryGroup = group,
    )

    private fun report(rows: List<TxLine>) = PlanCalculator.report(
        month = month,
        throughDay = 10,
        plan = plan,
        monthTransactions = rows,
        funState = noFun,
    )

    @Test
    fun `spending with no category still counts in the month total`() {
        val result = report(listOf(spend(1_00, null), spend(100_00, null)))
        assertEquals(101_00, result.total.actual)
        assertEquals(101_00, result.uncategorisedMinor)
    }

    @Test
    fun `it belongs to no group, so the groups stay honest`() {
        val result = report(listOf(spend(101_00, null)))
        assertEquals(0L, result.daily.actual)
        assertEquals(0L, result.fun_.actual)
        assertEquals(0L, result.bills.actual)
        assertEquals(0L, result.oneOff.actual)
    }

    @Test
    fun `the groups and the uncategorised amount add up to the total`() {
        val result = report(
            listOf(
                spend(300_00, CategoryGroup.DAILY),
                spend(200_00, CategoryGroup.FUN),
                spend(101_00, null),
            ),
        )
        val groups = result.daily.actual + result.fun_.actual + result.bills.actual + result.oneOff.actual
        assertEquals(result.total.actual, groups + result.uncategorisedMinor)
        assertEquals(601_00, result.total.actual)
    }

    @Test
    fun `once it is categorised it moves into its group and the total does not move`() {
        val before = report(listOf(spend(101_00, null)))
        val after = report(listOf(spend(101_00, CategoryGroup.DAILY)))
        assertEquals(before.total.actual, after.total.actual)
        assertEquals(0L, after.uncategorisedMinor)
        assertEquals(101_00, after.daily.actual)
    }

    @Test
    fun `a move with no category is not spending and never reaches the total`() {
        val result = report(
            listOf(
                TxLine(
                    kind = TxKind.MOVE,
                    amountMinor = 5_000_00,
                    accountId = 1,
                    counterAccountId = 2,
                    inflow = false,
                    occurredAt = MoneyClock.startOfDay(LocalDate.of(2026, 12, 8)),
                    categoryGroup = null,
                ),
            ),
        )
        assertEquals(0L, result.total.actual)
        assertEquals(0L, result.uncategorisedMinor)
    }
}
