package com.moneytracker.domain.nudge

import org.junit.Assert.assertEquals
import org.junit.Test

class EndOfDayTest {

    @Test
    fun `the count reads as words up to ten`() {
        assertEquals("out, across three payments", EndOfDay.acrossPayments(3))
        assertEquals("out, across one payment", EndOfDay.acrossPayments(1))
        assertEquals("out, across 12 payments", EndOfDay.acrossPayments(12))
        assertEquals("nothing out today", EndOfDay.acrossPayments(0))
    }

    @Test
    fun `under and over today's share`() {
        assertEquals(131_00L, EndOfDay.underBy(719_00L, 850_00L))
        assertEquals(-50_00L, EndOfDay.underBy(900_00L, 850_00L))
    }
}
