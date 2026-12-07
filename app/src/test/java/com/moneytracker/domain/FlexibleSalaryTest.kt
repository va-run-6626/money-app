package com.moneytracker.domain

import com.moneytracker.domain.model.IncomeKind
import com.moneytracker.domain.model.MoveAnchor
import com.moneytracker.domain.model.MoveKind
import com.moneytracker.domain.model.SalaryMode
import com.moneytracker.domain.model.TxKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class FlexibleSalaryTest {

    @Test
    fun fixedSalaryCountdownWorksForFriendsOnFixedSchedule() {
        val now = MoneyClock.startOfDay(LocalDate.of(2026, 12, 7))
        val plan = PlanInput(salaryMode = SalaryMode.FIXED, salaryDay = 1)
        val status = PlanCalculator.paydayStatus(now, plan, emptyList())
        assertTrue(status is PaydayStatus.FixedCountdown)
        val fixed = status as PaydayStatus.FixedCountdown
        assertEquals(LocalDate.of(2027, 1, 1), fixed.nextDate)
        assertEquals(25, fixed.daysRemaining)
    }

    @Test
    fun windowCountdownAndInWindowWorkFor13To20Range() {
        val plan = PlanInput(
            salaryMode = SalaryMode.WINDOW,
            salaryDay = 17,
            salaryWindowStart = 13,
            salaryWindowEnd = 20,
        )

        val dec7 = MoneyClock.startOfDay(LocalDate.of(2026, 12, 7))
        val before = PlanCalculator.paydayStatus(dec7, plan, emptyList()) as PaydayStatus.WindowCountdown
        assertEquals(6, before.minDays)
        assertEquals(13, before.maxDays)

        val dec15 = MoneyClock.startOfDay(LocalDate.of(2026, 12, 15))
        val inside = PlanCalculator.paydayStatus(dec15, plan, emptyList()) as PaydayStatus.InWindow
        assertEquals(5, inside.daysLeftInWindow)
    }

    @Test
    fun salaryArrivalFlipsStatusToArrivedAndBuildsChecklist() {
        val dec15 = MoneyClock.startOfDay(LocalDate.of(2026, 12, 15))
        val plan = PlanInput(
            salaryMode = SalaryMode.WINDOW,
            salaryWindowStart = 13,
            salaryWindowEnd = 20,
            moves = listOf(
                PlannedMoveDef(
                    id = 1,
                    label = "Pay Slice Card",
                    moveKind = MoveKind.CARD_PAYMENT,
                    amountMinor = 0,
                    anchor = MoveAnchor.ON_SALARY_DAY,
                    useFullCardOwed = true,
                    fromAccountId = 1,
                    toAccountId = 3,
                ),
                PlannedMoveDef(
                    id = 2,
                    label = "SBI to Slice",
                    moveKind = MoveKind.HUB_TO_SPEND,
                    amountMinor = 2000000,
                    anchor = MoveAnchor.ON_SALARY_DAY,
                    fromAccountId = 1,
                    toAccountId = 2,
                ),
            ),
        )
        val monthTxs = listOf(
            TxLine(
                kind = TxKind.MONEY_IN,
                amountMinor = 5000000,
                accountId = 1,
                counterAccountId = null,
                inflow = true,
                occurredAt = dec15,
                incomeKind = IncomeKind.SALARY,
            ),
            TxLine(
                kind = TxKind.MOVE,
                amountMinor = 2000000,
                accountId = 1,
                counterAccountId = 2,
                inflow = false,
                occurredAt = dec15 + 3600_000L,
                moveKind = MoveKind.HUB_TO_SPEND,
            ),
        )

        val status = PlanCalculator.paydayStatus(dec15 + 7200_000L, plan, monthTxs)
        assertTrue(status is PaydayStatus.Arrived)
        val arrived = status as PaydayStatus.Arrived
        assertEquals(LocalDate.of(2026, 12, 15), arrived.onDate)

        val checklist = PlanCalculator.salaryChecklist(
            salaryDate = arrived.onDate,
            moves = plan.moves,
            monthTransactions = monthTxs,
            balancesByAccount = mapOf(3L to 1122400L),
        )
        assertEquals(2, checklist.size)
        // Card payment resolves dynamically to full card owed and is still pending
        assertEquals(1122400L, checklist[0].amountMinor)
        assertFalse(checklist[0].completed)
        // SBI -> Slice already happened after salary arrived
        assertTrue(checklist[1].completed)
    }

    @Test
    fun projectedSpendUsesConservativeLatestWindowDay() {
        val near = DayTypeDef(1, "Near", 20000) // ₹200/day
        val plan = PlanInput(
            salaryMode = SalaryMode.WINDOW,
            salaryWindowStart = 13,
            salaryWindowEnd = 20,
            dayTypes = listOf(near),
            weekdays = (1..7).associateWith { 1L },
        )
        val dec10 = MoneyClock.startOfDay(LocalDate.of(2026, 12, 10))
        val payday = PlanCalculator.paydayStatus(dec10, plan, emptyList())
        // Days 11..19 inclusive = 9 days * ₹200 = ₹1,800
        val projected = PlanCalculator.projectedSpendBeforeSalary(dec10, 150000L, plan, payday)
        assertEquals(-30000L, projected)
    }
}
