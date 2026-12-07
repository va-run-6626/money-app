package com.moneytracker.domain

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZonedDateTime

class MoneyClockTest {

    private fun ist(y: Int, m: Int, d: Int, h: Int = 0, min: Int = 0): Long =
        ZonedDateTime.of(y, m, d, h, min, 0, 0, MoneyClock.ZONE).toInstant().toEpochMilli()

    @Test
    fun `days are read in Kolkata, not UTC`() {
        // 2026-03-15 00:30 IST is still 2026-03-14 in UTC. The app must say the 15th.
        val millis = ist(2026, 3, 15, 0, 30)
        assertEquals(LocalDate.of(2026, 3, 15), MoneyClock.dateOf(millis))
        assertEquals(14, LocalDate.ofInstant(java.time.Instant.ofEpochMilli(millis), ZoneId.of("UTC")).dayOfMonth)
    }

    @Test
    fun `late night spending still belongs to that day`() {
        // The 11:15 pm reconcile habit: 23:45 on the 31st is the 31st, not the 1st.
        val millis = ist(2026, 1, 31, 23, 45)
        assertEquals(31, MoneyClock.dayOfMonth(millis))
        assertEquals(YearMonth.of(2026, 1), MoneyClock.monthOf(millis))
    }

    @Test
    fun `month bounds are half open`() {
        val month = YearMonth.of(2026, 2)
        assertEquals(ist(2026, 2, 1), MoneyClock.startOfMonth(month))
        assertEquals(ist(2026, 3, 1), MoneyClock.endOfMonthExclusive(month))
        assertEquals(28, MoneyClock.daysInMonth(month))
        assertEquals(29, MoneyClock.daysInMonth(YearMonth.of(2028, 2)))
    }

    @Test
    fun `a plan day of 31 clamps into short months`() {
        assertEquals(LocalDate.of(2026, 2, 28), MoneyClock.clampDay(YearMonth.of(2026, 2), 31))
        assertEquals(LocalDate.of(2026, 4, 30), MoneyClock.clampDay(YearMonth.of(2026, 4), 31))
        assertEquals(LocalDate.of(2026, 1, 31), MoneyClock.clampDay(YearMonth.of(2026, 1), 31))
        assertEquals(LocalDate.of(2026, 1, 1), MoneyClock.clampDay(YearMonth.of(2026, 1), 0))
    }

    @Test
    fun `weekday mapping uses ISO numbering`() {
        assertEquals(DayOfWeek.SUNDAY, MoneyClock.dayOfWeek(ist(2026, 3, 15)))
        assertEquals(7, DayOfWeek.SUNDAY.value)
        assertEquals(1, DayOfWeek.MONDAY.value)
    }

    @Test
    fun `next salary day is today when today is salary day`() {
        val today = ist(2026, 3, 1, 9, 0)
        assertEquals(LocalDate.of(2026, 3, 1), MoneyClock.nextSalaryDate(today, 1))
        assertEquals(0, MoneyClock.daysBetween(today, MoneyClock.nextSalaryDate(today, 1)))
    }

    @Test
    fun `next salary day rolls into the following month once passed`() {
        val today = ist(2026, 3, 20, 9, 0)
        assertEquals(LocalDate.of(2026, 4, 1), MoneyClock.nextSalaryDate(today, 1))
        assertEquals(12, MoneyClock.daysBetween(today, MoneyClock.nextSalaryDate(today, 1)))
    }

    @Test
    fun `next salary day clamps in February`() {
        val today = ist(2026, 2, 27, 9, 0)
        assertEquals(LocalDate.of(2026, 2, 28), MoneyClock.nextSalaryDate(today, 31))
    }
}
