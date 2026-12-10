package com.moneytracker.domain.track

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A card's month is not the calendar's, and the statement day is the day the bill is *generated*,
 * not the last day it covers. These are pinned against what the Slice app itself shows for a card
 * with a statement day of the 13th and a due date of the 28th: "13 Nov – 12 Dec", statement
 * "available on 13 Dec".
 */
class CardCycleTest {

    private fun on(day: Int, month: Int = 12, year: Int = 2026) = LocalDate.of(year, month, day)

    @Test
    fun `the open cycle matches what the card's own app says`() {
        val cycle = CardCycle.cycleFor(on(10), statementDay = 13, dueDay = 28)
        assertEquals("13 Nov", on(13, month = 11), cycle.start)
        assertEquals("12 Dec", on(12), cycle.end)
        assertEquals("available on 13 Dec", on(13), cycle.statementOn)
        assertEquals("due the 28th", on(28), cycle.due)
    }

    @Test
    fun `on the statement day a new cycle has already begun`() {
        val cycle = CardCycle.cycleFor(on(13), statementDay = 13, dueDay = 28)
        assertEquals(on(13), cycle.start)
        assertEquals(on(12, month = 1, year = 2027), cycle.end)
        assertEquals(on(13, month = 1, year = 2027), cycle.statementOn)
        assertTrue("today's spending is on the next bill", cycle.contains(on(13)))
    }

    @Test
    fun `the day before the statement is the last day of the old cycle`() {
        val cycle = CardCycle.cycleFor(on(12), statementDay = 13, dueDay = 28)
        assertEquals(on(13, month = 11), cycle.start)
        assertTrue(cycle.contains(on(12)))
        assertFalse(cycle.contains(on(13)))
    }

    @Test
    fun `consecutive cycles meet exactly, with no day in both and none in neither`() {
        val first = CardCycle.cycleFor(on(12), statementDay = 13, dueDay = 28)
        val second = CardCycle.cycleFor(on(13), statementDay = 13, dueDay = 28)
        assertEquals(first.end.plusDays(1), second.start)
        assertEquals(first.statementOn, second.start)
    }

    @Test
    fun `a due day before the statement day falls in the following month`() {
        val cycle = CardCycle.cycleFor(on(10), statementDay = 25, dueDay = 5)
        assertEquals(on(25), cycle.statementOn)
        assertEquals(on(5, month = 1, year = 2027), cycle.due)
    }

    @Test
    fun `a card generated on the 31st is generated on the 28th in February`() {
        val cycle = CardCycle.cycleFor(on(10, month = 2, year = 2026), statementDay = 31, dueDay = 20)
        assertEquals(on(31, month = 1, year = 2026), cycle.start)
        assertEquals(on(28, month = 2, year = 2026), cycle.statementOn)
        assertEquals(on(27, month = 2, year = 2026), cycle.end)
    }

    @Test
    fun `and on the 29th in a leap February`() {
        val cycle = CardCycle.cycleFor(on(10, month = 2, year = 2028), statementDay = 31, dueDay = 20)
        assertEquals(on(29, month = 2, year = 2028), cycle.statementOn)
    }

    @Test
    fun `it counts the days you have left`() {
        val cycle = CardCycle.cycleFor(on(10), statementDay = 13, dueDay = 28)
        assertEquals(3L, cycle.daysUntilStatement(on(10)))
        assertEquals(18L, cycle.daysUntilDue(on(10)))
        assertEquals(0L, cycle.daysUntilStatement(on(13)))
    }

    @Test
    fun `a date already past never counts as days remaining`() {
        val cycle = CardCycle.cycleFor(on(10), statementDay = 13, dueDay = 28)
        assertEquals(0L, cycle.daysUntilDue(on(30)))
    }

    @Test
    fun `the cycle holds every day from its start to its end, and no others`() {
        val cycle = CardCycle.cycleFor(on(10), statementDay = 13, dueDay = 28)
        assertTrue(cycle.contains(on(13, month = 11)))
        assertTrue(cycle.contains(on(1)))
        assertTrue(cycle.contains(on(12)))
        assertFalse("the day before it opened", cycle.contains(on(12, month = 11)))
        assertFalse("the day it closed", cycle.contains(on(13)))
    }

    @Test
    fun `nonsense days are clamped rather than throwing`() {
        val cycle = CardCycle.cycleFor(on(10), statementDay = 0, dueDay = 99)
        assertEquals(1, cycle.statementOn.dayOfMonth)
        assertTrue(!cycle.due.isBefore(cycle.statementOn))
    }
}
