package com.moneytracker.domain.nudge

import com.moneytracker.domain.model.CategoryGroup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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

    @Test
    fun `only daily and uncategorised spending is held against the day`() {
        val spent = listOf(
            CategoryGroup.DAILY to 40_00L,
            null to 170_00L,
            CategoryGroup.BILLS to 999_00L,
            CategoryGroup.FUN to 300_00L,
        )
        assertEquals(210_00L, EndOfDay.dailySpent(spent))
    }

    @Test
    fun `a lending shows while out and on the day it came back`() {
        assertTrue(EndOfDay.showsLending(settled = false, cleared = false, backTodayMinor = 0))
        assertTrue(EndOfDay.showsLending(settled = true, cleared = true, backTodayMinor = 2_000_00L))
        assertFalse(EndOfDay.showsLending(settled = true, cleared = true, backTodayMinor = 0))
        assertFalse(EndOfDay.showsLending(settled = false, cleared = true, backTodayMinor = 0))
    }
}
