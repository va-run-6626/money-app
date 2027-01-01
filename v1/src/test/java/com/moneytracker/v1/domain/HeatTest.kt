package com.moneytracker.v1.domain

import com.moneytracker.v1.data.Converters
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Test

class HeatTest {
    private val start = LocalDate.of(2027, 1, 2)
    private val today = LocalDate.of(2027, 1, 20)
    private val january = YearMonth.of(2027, 1)
    private fun jan(day: Int) = LocalDate.of(2027, 1, day)
    private fun out(amount: Long, date: LocalDate, group: SpendGroup = SpendGroup.DAILY) =
        Entry(type = EntryType.OUT, amount = amount, from = 1, date = date, group = group)
    private fun ledger(vararg entries: Entry, budgets: List<Budget> = listOf(Budget(start, 100, mapOf(DayOfWeek.SUNDAY to 200L), 1000)), quiet: Set<LocalDate> = emptySet()) =
        Ledger(start, listOf(Account(1, AccountKind.BANK, "Bank", 0)), entries = entries.toList(), budgets = budgets, quiet = quiet)

    @Test fun `each step over budget has its own shade`() {
        for ((spent, heat) in listOf(100L to Heat.WITHIN, 101L to Heat.LITTLE, 125L to Heat.LITTLE, 126L to Heat.OVER, 150L to Heat.OVER, 151L to Heat.FAR)) {
            assertEquals("$spent", heat, ledger(out(spent - 50, jan(4)), out(50, jan(4))).heat(jan(4), today))
        }
        assertEquals(Heat.WITHIN, ledger(out(200, jan(3))).heat(jan(3), today))
    }

    @Test fun `only daily spending counts`() {
        val l = ledger(out(900, jan(4), SpendGroup.BILLS), out(900, jan(4), SpendGroup.FUN), out(900, jan(4), SpendGroup.ONE_OFF))
        assertEquals(Heat.EMPTY, l.heat(jan(4), today))
    }

    @Test fun `days not to colour, and days with nothing`() {
        val l = ledger(quiet = setOf(jan(5)))
        assertEquals(listOf(Heat.NONE, Heat.EMPTY, Heat.WITHIN, Heat.NONE, Heat.NONE), listOf(1, 4, 5, 20, 21).map { l.heat(jan(it), today) })
        assertEquals(Heat.NONE, ledger(budgets = emptyList()).heat(jan(4), today))
        assertEquals(Tally(1, 1, 17), l.tally(january, today))
    }

    @Test fun `a new budget leaves earlier days alone`() {
        val l = ledger(out(150, jan(9)), out(150, jan(11)), budgets = listOf(Budget(start, 100), Budget(jan(10), 150)))
        assertEquals(listOf(Heat.OVER, Heat.WITHIN), listOf(9, 11).map { l.heat(jan(it), today) })
    }

    @Test fun `fun left over is added to the next month and overspent fun taken off`() {
        val l = ledger(out(400, jan(9), SpendGroup.FUN), out(1900, LocalDate.of(2027, 2, 9), SpendGroup.FUN))
        assertEquals(FunMonth(0, 1000, 400), l.funIn(january))
        assertEquals(FunMonth(600, 1600, 1900), l.funIn(january.plusMonths(1)))
        assertEquals(FunMonth(-300, 700, 0), l.funIn(january.plusMonths(2)))
    }

    @Test fun `the weekdays of a budget are stored and read back`() = with(Converters()) {
        for (days in listOf(emptyMap(), mapOf(DayOfWeek.TUESDAY to 24_000L, DayOfWeek.SUNDAY to 0L))) assertEquals(days, toDays(toText(days)))
    }
}
