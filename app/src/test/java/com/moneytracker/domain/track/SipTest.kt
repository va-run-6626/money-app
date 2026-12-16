package com.moneytracker.domain.track

import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SipTest {

    private val dec = YearMonth.of(2026, 12)
    private fun paid(vararg months: Int) = months.map { SipPayment(YearMonth.of(2026, it), 3_000_00) }

    @Test
    fun `a gap between instalments is a missed month`() {
        val payments = paid(1, 2, 3, 4, 5, 6, 7, 9, 10, 11)
        assertEquals(listOf(YearMonth.of(2026, 8)), Sip.missed(payments, dec))
    }

    @Test
    fun `the current month is never missed`() {
        assertEquals(emptyList<YearMonth>(), Sip.missed(paid(10, 11), dec))
    }

    @Test
    fun `months before the first instalment are not missed`() {
        assertEquals(emptyList<YearMonth>(), Sip.missed(paid(9, 10, 11, 12), dec))
    }

    @Test
    fun `no instalments, nothing missed`() {
        assertEquals(emptyList<YearMonth>(), Sip.missed(emptyList(), dec))
    }

    @Test
    fun `a missed month made up later is no longer missed`() {
        val payments = paid(6, 7, 9) + SipPayment(YearMonth.of(2026, 8), 3_000_00)
        assertEquals(emptyList<YearMonth>(), Sip.missed(payments, YearMonth.of(2026, 10)))
    }

    @Test
    fun `gaps run across a new year`() {
        val payments = listOf(SipPayment(YearMonth.of(2025, 11), 1), SipPayment(YearMonth.of(2026, 2), 1))
        assertEquals(
            listOf(YearMonth.of(2025, 12), YearMonth.of(2026, 1), YearMonth.of(2026, 3)),
            Sip.missed(payments, YearMonth.of(2026, 4)),
        )
    }

    @Test
    fun `the year chart has twelve months, gaps marked and the future left empty`() {
        val year = Sip.year(paid(6, 7, 9), YearMonth.of(2026, 10))
        assertEquals(12, year.size)
        assertTrue(year[7].missed)
        assertEquals(0L, year[7].paidMinor)
        assertEquals(3_000_00L, year[8].paidMinor)
        assertFalse(year[9].missed)
        assertFalse(year[9].ahead)
        assertTrue(year[10].ahead)
        assertFalse(year[10].missed)
    }

    @Test
    fun `a finished SIP misses nothing, and gaps stop at the months left in the plan`() {
        val payments = paid(1, 4)
        assertEquals(emptyList<YearMonth>(), Sip.missed(payments, dec, monthsLeft = 0))
        assertEquals(listOf(YearMonth.of(2026, 2)), Sip.missed(payments, dec, monthsLeft = 1))
    }

    @Test
    fun `gain against what went in`() {
        assertEquals(4_620_00L, Sip.gainMinor(33_000_00, 37_620_00))
        assertEquals(14.0, Sip.gainPercent(33_000_00, 37_620_00)!!, 0.001)
        assertNull(Sip.gainPercent(0, 5))
    }
}
