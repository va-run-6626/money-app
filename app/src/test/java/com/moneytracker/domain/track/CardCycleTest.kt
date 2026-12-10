package com.moneytracker.domain.track

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A card's month is not the calendar's month. Getting this wrong puts a payment on the wrong
 * bill, which is the sort of error you only notice when the bill arrives.
 */
class CardCycleTest {

    private fun on(day: Int, month: Int = 12, year: Int = 2026) = LocalDate.of(year, month, day)

    @Test
    fun `mid-cycle, the bill being built is cut this month`() {
        val cycle = CardCycle.cycleFor(on(24), statementDay = 25, dueDay = 5)
        assertEquals(on(26, month = 11), cycle.start)
        assertEquals(on(25), cycle.statement)
        assertEquals(on(5, month = 1, year = 2027), cycle.due)
    }

    @Test
    fun `on the statement day itself, today is still on this bill`() {
        val cycle = CardCycle.cycleFor(on(25), statementDay = 25, dueDay = 5)
        assertEquals(on(25), cycle.statement)
        assertTrue(cycle.contains(on(25)))
    }

    @Test
    fun `the day after, a new bill has started`() {
        val cycle = CardCycle.cycleFor(on(26), statementDay = 25, dueDay = 5)
        assertEquals(on(26), cycle.start)
        assertEquals(on(25, month = 1, year = 2027), cycle.statement)
        assertEquals(on(5, month = 2, year = 2027), cycle.due)
    }

    @Test
    fun `a due day later in the month than the statement day falls in the same month`() {
        val cycle = CardCycle.cycleFor(on(10), statementDay = 5, dueDay = 25)
        assertEquals(on(5, month = 1, year = 2027), cycle.statement)
        assertEquals(on(25, month = 1, year = 2027), cycle.due)
    }

    @Test
    fun `a card cut on the 31st is cut on the 28th in February`() {
        val cycle = CardCycle.cycleFor(on(10, month = 2, year = 2026), statementDay = 31, dueDay = 20)
        assertEquals(on(28, month = 2, year = 2026), cycle.statement)
        assertEquals(on(1, month = 2, year = 2026), cycle.start)
    }

    @Test
    fun `and on the 29th in a leap February`() {
        val cycle = CardCycle.cycleFor(on(10, month = 2, year = 2028), statementDay = 31, dueDay = 20)
        assertEquals(on(29, month = 2, year = 2028), cycle.statement)
    }

    @Test
    fun `the cycle holds every day from its start to its statement, and no others`() {
        val cycle = CardCycle.cycleFor(on(24), statementDay = 25, dueDay = 5)
        assertTrue(cycle.contains(on(26, month = 11)))
        assertTrue(cycle.contains(on(1)))
        assertTrue(cycle.contains(on(25)))
        assertFalse("the day before it opened", cycle.contains(on(25, month = 11)))
        assertFalse("the day after it closed", cycle.contains(on(26)))
    }

    @Test
    fun `it counts the days you have left`() {
        val cycle = CardCycle.cycleFor(on(24), statementDay = 25, dueDay = 5)
        assertEquals(1L, cycle.daysUntilStatement(on(24)))
        assertEquals(12L, cycle.daysUntilDue(on(24)))
        assertEquals(0L, cycle.daysUntilStatement(on(25)))
    }

    @Test
    fun `a date already past never counts as days remaining`() {
        val cycle = CardCycle.cycleFor(on(24), statementDay = 25, dueDay = 5)
        assertEquals(0L, cycle.daysUntilDue(on(10, month = 1, year = 2027)))
    }

    @Test
    fun `consecutive cycles meet exactly, with no day in either both or neither`() {
        val first = CardCycle.cycleFor(on(24), statementDay = 25, dueDay = 5)
        val second = CardCycle.cycleFor(on(26), statementDay = 25, dueDay = 5)
        assertEquals(first.statement.plusDays(1), second.start)
    }

    @Test
    fun `nonsense days are clamped rather than throwing`() {
        val cycle = CardCycle.cycleFor(on(10), statementDay = 0, dueDay = 99)
        assertEquals(1, cycle.statement.dayOfMonth)
        assertTrue(cycle.due.isAfter(cycle.statement))
    }
}
