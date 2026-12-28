package com.moneytracker.nudge

import com.moneytracker.domain.MoneyClock
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The daily ask is scheduled once and then repeats, so if the first delay is wrong it is wrong
 * every day after. Half past nine means half past nine in Asia/Kolkata, whatever the phone's own
 * zone happens to be.
 */
class EndOfDayTimingTest {

    private val hour = 60 * 60 * 1000L
    private val day = 24 * hour
    private val someDay: LocalDate = LocalDate.of(2026, 12, 10)

    private fun at(hours: Long, minutes: Long = 0): Long =
        MoneyClock.startOfDay(someDay) + hours * hour + minutes * 60_000

    @Test
    fun `before half past nine it waits until this evening`() {
        assertEquals(90 * 60_000L, EndOfDayWorker.millisUntilNextAsk(at(20)))
        assertEquals(30 * 60_000L, EndOfDayWorker.millisUntilNextAsk(at(21)))
    }

    @Test
    fun `after it, the next one is tomorrow`() {
        assertEquals(23 * hour + 30 * 60_000L, EndOfDayWorker.millisUntilNextAsk(at(22)))
    }

    @Test
    fun `just past midnight still waits for the same evening, not the next`() {
        val delay = EndOfDayWorker.millisUntilNextAsk(at(0, 5))
        assertEquals(21 * hour + 25 * 60_000L, delay)
    }

    @Test
    fun `at exactly half past nine it waits a full day rather than firing twice`() {
        assertEquals(day, EndOfDayWorker.millisUntilNextAsk(at(21, 30)))
    }

    @Test
    fun `the delay is always somewhere in the next twenty-four hours`() {
        for (minutes in 0 until 24 * 60 step 7) {
            val delay = EndOfDayWorker.millisUntilNextAsk(at(0, minutes.toLong()))
            assertTrue("positive at minute $minutes", delay > 0)
            assertTrue("within a day at minute $minutes", delay <= day)
        }
    }

    @Test
    fun `a late run does not make the next one late`() {
        val tomorrow = at(24 + 21, 30)
        // Seconds late, hours late, and the phone off until just before midnight.
        for (ran in listOf(at(21, 31), at(23, 10), at(23, 59))) {
            assertEquals(tomorrow, ran + EndOfDayWorker.millisUntilNextAsk(ran))
        }
        // Off all night: the ask that comes in the morning still leaves that evening's in place.
        val morning = at(24 + 7)
        assertEquals(tomorrow, morning + EndOfDayWorker.millisUntilNextAsk(morning))
    }

    @Test
    fun `lateness never adds up over a week of late runs`() {
        var booked = at(21, 30)
        repeat(7) { night ->
            val ran = booked + (night + 1) * 17 * 60_000L
            booked = ran + EndOfDayWorker.millisUntilNextAsk(ran)
            assertEquals(at(24L * (night + 1) + 21, 30), booked)
        }
    }
}
