package com.moneytracker.domain.track

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LendingTest {

    @Test
    fun `money lent counts only what came back, not the payment that lent it`() {
        val standing = Lending.standing(
            amountMinor = 800000,
            theyOwe = true,
            entries = listOf(LendingEntry(inflow = false, 800000), LendingEntry(inflow = true, 400000)),
        )
        assertEquals(400000, standing.backMinor)
        assertEquals(400000, standing.outstandingMinor)
        assertEquals(0.5f, standing.fractionBack, 0.0001f)
    }

    @Test
    fun `money borrowed counts what you paid back`() {
        val standing = Lending.standing(
            amountMinor = 200000,
            theyOwe = false,
            entries = listOf(LendingEntry(inflow = true, 200000), LendingEntry(inflow = false, 200000)),
        )
        assertTrue(standing.cleared)
    }

    @Test
    fun `more back than lent is cleared, never negative`() {
        val standing = Lending.standing(100000, true, listOf(LendingEntry(true, 150000)))
        assertEquals(0, standing.outstandingMinor)
        assertEquals(1f, standing.fractionBack, 0.0001f)
    }

    @Test
    fun `recent lendings say how long ago, older ones give the date`() {
        val today = LocalDate.of(2026, 12, 16)
        assertEquals("today", Lending.since(today, today))
        assertEquals("yesterday", Lending.since(today.minusDays(1), today))
        assertEquals("8 days ago", Lending.since(today.minusDays(8), today))
        assertEquals("since 12 November", Lending.since(LocalDate.of(2026, 11, 12), today))
    }

    @Test
    fun `people are counted in words`() {
        assertEquals("one person", Lending.people(1))
        assertEquals("three people", Lending.people(3))
        assertEquals("12 people", Lending.people(12))
    }

    @Test
    fun `progress reads the way the screen shows it`() {
        val format: (Long) -> String = { "₹${it / 100}" }
        assertEquals("nothing back yet", Lending.progress(LendingStanding(300000, 0), format))
        assertEquals("₹4000 of ₹8000 came back", Lending.progress(LendingStanding(800000, 400000), format))
    }
}
