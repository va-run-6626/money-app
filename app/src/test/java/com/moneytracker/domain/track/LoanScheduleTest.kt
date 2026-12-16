package com.moneytracker.domain.track

import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LoanScheduleTest {

    private val today = LocalDate.of(2026, 12, 16)

    @Test
    fun `an unlogged EMI is still owed this month`() {
        assertEquals(YearMonth.of(2026, 12), LoanSchedule.nextUnpaid(today, paidThisMonth = false))
        assertEquals(YearMonth.of(2027, 1), LoanSchedule.nextUnpaid(today, paidThisMonth = true))
    }

    @Test
    fun `29 left with this month unpaid clears 28 months on`() {
        assertEquals(YearMonth.of(2029, 4), LoanSchedule.clearsIn(today, 29, paidThisMonth = false))
        assertEquals(YearMonth.of(2029, 5), LoanSchedule.clearsIn(today, 29, paidThisMonth = true))
    }

    @Test
    fun `a cleared loan has no end month`() {
        assertNull(LoanSchedule.clearsIn(today, 0, paidThisMonth = true))
    }

    @Test
    fun `the first EMI sits as many months back as were paid`() {
        assertEquals(YearMonth.of(2025, 6), LoanSchedule.firstPayment(today, 19, paidThisMonth = true))
    }

    @Test
    fun `the curve runs from the whole loan to nothing`() {
        val emi = LoanCalculator.emi(1_60_000_00L, 11.5, 48)
        val curve = LoanSchedule.owedCurve(1_60_000_00L, 11.5, 48, emi)
        assertEquals(49, curve.size)
        assertEquals(1_60_000_00L, curve.first())
        assertEquals(0L, curve.last())
        curve.zipWithNext().forEach { (a, b) -> assert(b <= a) { "owed went up: $a to $b" } }
    }

    @Test
    fun `peak months use the peak amount`() {
        val bills = listOf(CommittedLine(1_000_00, peakAmountMinor = 2_500_00, peakMonths = setOf(5)), CommittedLine(500_00))
        val moves = listOf(CommittedLine(3_000_00))
        assertEquals(4_500_00 + 4_200_00, Committed.monthlyMinor(bills, moves, listOf(4_200_00), monthNumber = 1))
        assertEquals(6_000_00, Committed.monthlyMinor(bills, moves, emptyList(), monthNumber = 5))
    }
}
