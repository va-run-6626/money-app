package com.moneytracker.domain.track

import com.moneytracker.domain.MoneyClock
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

/** One statement period of a credit card, and when its bill has to be paid. */
data class BillingCycle(
    /** First day whose spending lands on this bill. */
    val start: LocalDate,
    /** Last day whose spending lands on this bill. */
    val end: LocalDate,
    /** The day the bill is generated — the day *after* [end]. */
    val statementOn: LocalDate,
    /** The day the money has to have left your account. */
    val due: LocalDate,
) {
    fun daysUntilStatement(today: LocalDate): Long =
        ChronoUnit.DAYS.between(today, statementOn).coerceAtLeast(0)

    fun daysUntilDue(today: LocalDate): Long =
        ChronoUnit.DAYS.between(today, due).coerceAtLeast(0)

    fun contains(date: LocalDate): Boolean = !date.isBefore(start) && !date.isAfter(end)
}

/**
 * Where a credit card is in its month.
 *
 * The statement day is the day the bill is **generated**, and the period it covers ends the day
 * before. Slice states this plainly on its own screen: with a statement day of the 13th, the
 * cycle reads "13 Nov – 12 Dec" and the statement is "available on 13 Dec". The first version of
 * this file had the period running to the 13th inclusive and starting on the 14th — a day out at
 * both ends, which would have put a payment on the wrong bill roughly one day in thirty.
 *
 * Days clamp to the length of their month, so a card generated on the 31st is generated on the
 * 28th in February rather than rolling into March.
 */
object CardCycle {

    fun cycleFor(today: LocalDate, statementDay: Int, dueDay: Int): BillingCycle {
        val day = statementDay.coerceIn(1, 31)
        val thisMonth = MoneyClock.clampDay(YearMonth.from(today), day)

        // The open cycle began on the most recent statement day, today included.
        val start = if (!today.isBefore(thisMonth)) {
            thisMonth
        } else {
            MoneyClock.clampDay(YearMonth.from(today).minusMonths(1), day)
        }

        val statementOn = MoneyClock.clampDay(YearMonth.from(start).plusMonths(1), day)
        return BillingCycle(
            start = start,
            end = statementOn.minusDays(1),
            statementOn = statementOn,
            due = dueAfter(statementOn, dueDay),
        )
    }

    /** The first [dueDay] on or after the bill is generated. */
    fun dueAfter(statementOn: LocalDate, dueDay: Int): LocalDate {
        val day = dueDay.coerceIn(1, 31)
        val sameMonth = MoneyClock.clampDay(YearMonth.from(statementOn), day)
        return if (!sameMonth.isBefore(statementOn)) {
            sameMonth
        } else {
            MoneyClock.clampDay(YearMonth.from(statementOn).plusMonths(1), day)
        }
    }
}
