package com.moneytracker.domain

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Every month/day decision in the app goes through here, so the whole app agrees on one zone.
 * Timestamps are stored as epoch millis; days and months are read in [ZONE].
 */
object MoneyClock {

    val ZONE: ZoneId = ZoneId.of("Asia/Kolkata")

    fun now(): Long = System.currentTimeMillis()

    fun dateOf(millis: Long): LocalDate = Instant.ofEpochMilli(millis).atZone(ZONE).toLocalDate()

    fun monthOf(millis: Long): YearMonth = YearMonth.from(dateOf(millis))

    fun dayOfWeek(millis: Long): DayOfWeek = dateOf(millis).dayOfWeek

    fun startOfDay(date: LocalDate): Long = date.atStartOfDay(ZONE).toInstant().toEpochMilli()

    fun endOfDayExclusive(date: LocalDate): Long = startOfDay(date.plusDays(1))

    fun startOfMonth(month: YearMonth): Long = startOfDay(month.atDay(1))

    fun endOfMonthExclusive(month: YearMonth): Long = startOfDay(month.plusMonths(1).atDay(1))

    fun daysInMonth(month: YearMonth): Int = month.lengthOfMonth()

    /** A plan day of 31 means "last day" in a 30-day month. */
    fun clampDay(month: YearMonth, dayOfMonth: Int): LocalDate =
        month.atDay(dayOfMonth.coerceIn(1, month.lengthOfMonth()))

    /** Day number within the month for a timestamp, 1-based. */
    fun dayOfMonth(millis: Long): Int = dateOf(millis).dayOfMonth

    /**
     * Next occurrence of [salaryDay] at or after [from] (clamped into short months).
     * Used by the dashboard's "days to next salary".
     */
    fun nextSalaryDate(from: Long, salaryDay: Int): LocalDate {
        val today = dateOf(from)
        val thisMonth = clampDay(YearMonth.from(today), salaryDay)
        return if (!thisMonth.isBefore(today)) thisMonth
        else clampDay(YearMonth.from(today).plusMonths(1), salaryDay)
    }

    fun daysBetween(from: Long, to: LocalDate): Int =
        (to.toEpochDay() - dateOf(from).toEpochDay()).toInt()

    fun zoned(millis: Long): ZonedDateTime = Instant.ofEpochMilli(millis).atZone(ZONE)
}
