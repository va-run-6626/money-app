package com.moneytracker.ui.common

import com.moneytracker.domain.MoneyClock
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private val dayFormat = DateTimeFormatter.ofPattern("EEE d MMM")
private val dayWithYearFormat = DateTimeFormatter.ofPattern("EEE d MMM yyyy")
private val timeFormat = DateTimeFormatter.ofPattern("HH:mm")
private val monthFormat = DateTimeFormatter.ofPattern("MMMM yyyy")

fun formatDay(millis: Long): String {
    val date = MoneyClock.dateOf(millis)
    val today = MoneyClock.dateOf(MoneyClock.now())
    return when {
        date == today -> "Today"
        date == today.minusDays(1) -> "Yesterday"
        date.year == today.year -> date.format(dayFormat)
        else -> date.format(dayWithYearFormat)
    }
}

fun formatTime(millis: Long): String = MoneyClock.zoned(millis).format(timeFormat)

fun formatDate(millis: Long): String = MoneyClock.dateOf(millis).format(dayWithYearFormat)

fun formatMonth(month: java.time.YearMonth): String = month.atDay(1).format(monthFormat)

fun LocalDate.atStartOfDayMillis(): Long = MoneyClock.startOfDay(this)

/**
 * Material 3's date picker works in UTC, the app works in Kolkata. These two keep the
 * conversion in one place: the picker shows the same calendar day the user sees everywhere else.
 */
fun utcMidnightOf(millis: Long): Long =
    MoneyClock.dateOf(millis).atStartOfDay(java.time.ZoneOffset.UTC).toInstant().toEpochMilli()

/** Keeps the original time of day and moves only the calendar date. */
fun withPickedDate(original: Long, pickedUtcMillis: Long): Long {
    val picked = java.time.Instant.ofEpochMilli(pickedUtcMillis)
        .atZone(java.time.ZoneOffset.UTC)
        .toLocalDate()
    val time = MoneyClock.zoned(original).toLocalTime()
    return picked.atTime(time).atZone(MoneyClock.ZONE).toInstant().toEpochMilli()
}
