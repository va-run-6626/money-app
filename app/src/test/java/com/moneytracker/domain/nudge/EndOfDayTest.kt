package com.moneytracker.domain.nudge

import com.moneytracker.domain.MoneyClock
import com.moneytracker.domain.model.CategoryGroup
import java.time.LocalDate
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EndOfDayTest {

    @Test
    fun `the day reads as under, over or no plan`() {
        assertEquals("₹131 under", EndOfDay.planLine(719_00L, 850_00L))
        assertEquals("₹50 over", EndOfDay.planLine(900_00L, 850_00L))
        assertEquals("₹0 under", EndOfDay.planLine(850_00L, 850_00L))
        assertEquals("no plan yet", EndOfDay.planLine(719_00L, null))
        assertEquals("₹131 under", EndOfDay.planLine(719_40L, 850_00L))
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

    // --- when the ask is due -------------------------------------------------------------
    //
    // The worker handed WorkManager this delay on every launch and KEEP threw it away, so the
    // ask stayed pinned to whatever time the work was first scheduled. With UPDATE the delay is
    // honoured, which only helps if the delay is right — hence these.

    private fun at(day: Int, hour: Int, minute: Int, second: Int = 0): Long =
        LocalDate.of(2026, 12, day)
            .atTime(LocalTime.of(hour, minute, second))
            .atZone(MoneyClock.ZONE)
            .toInstant()
            .toEpochMilli()

    @Test
    fun `before half past nine, the ask is due today`() {
        val now = at(16, 9, 0)
        assertEquals(at(16, 21, 30) - now, EndOfDay.millisUntilNextAsk(now))
    }

    @Test
    fun `a minute before, it is a minute away`() {
        val now = at(16, 21, 29)
        assertEquals(60_000L, EndOfDay.millisUntilNextAsk(now))
    }

    @Test
    fun `at half past nine exactly, the ask has passed and waits for tomorrow`() {
        val now = at(16, 21, 30)
        assertEquals(at(17, 21, 30) - now, EndOfDay.millisUntilNextAsk(now))
    }

    @Test
    fun `after half past nine, the ask is due tomorrow`() {
        val now = at(16, 22, 15)
        assertEquals(at(17, 21, 30) - now, EndOfDay.millisUntilNextAsk(now))
    }

    @Test
    fun `re-anchoring on every launch can never push the ask past the next one`() {
        // This is the property that makes UPDATE safe to call whenever the app starts: however
        // often the delay is recomputed, it always lands on the next half past nine and never
        // further out than a day.
        var now = at(16, 6, 0)
        val firstTarget = now + EndOfDay.millisUntilNextAsk(now)
        repeat(40) {
            now += 13 * 60_000L
            val target = now + EndOfDay.millisUntilNextAsk(now)
            assertTrue("a recomputed delay moved the ask later", target <= firstTarget || now >= firstTarget)
            assertTrue("a delay was not in the future", EndOfDay.millisUntilNextAsk(now) > 0)
            assertTrue("a delay was more than a day", EndOfDay.millisUntilNextAsk(now) <= 24 * 60 * 60 * 1000L)
        }
    }
}
