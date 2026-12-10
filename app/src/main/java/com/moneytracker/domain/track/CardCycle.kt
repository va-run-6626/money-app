package com.moneytracker.domain.track

import com.moneytracker.domain.MoneyClock
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

/** One statement period of a credit card, and when its bill has to be paid. */
data class BillingCycle(
    /** First day the spending counts towards this bill. */
    val start: LocalDate,
    /** The day the bill is cut. Spending on this day is still on this bill. */
    val statement: LocalDate,
    /** The day the money has to have left your account. */
    val due: LocalDate,
) {
    fun daysUntilStatement(today: LocalDate): Long =
        ChronoUnit.DAYS.between(today, statement).coerceAtLeast(0)

    fun daysUntilDue(today: LocalDate): Long =
        ChronoUnit.DAYS.between(today, due).coerceAtLeast(0)

    fun contains(date: LocalDate): Boolean = !date.isBefore(start) && !date.isAfter(statement)
}

/**
 * Where a credit card is in its month.
 *
 * A card has two dates that matter and they are not the same one: the statement day, when the
 * bill is cut, and the due day, when it has to be paid. Everything spent between one statement
 * and the next lands on one bill, which is why "this month's spending" and "this month's bill"
 * are different figures and the app must not confuse them.
 *
 * Days are clamped to the length of their month, so a card cut on the 31st is cut on the 28th
 * in February rather than silently rolling into March.
 */
object CardCycle {

    fun cycleFor(today: LocalDate, statementDay: Int, dueDay: Int): BillingCycle {
        val day = statementDay.coerceIn(1, 31)
        val thisMonth = MoneyClock.clampDay(YearMonth.from(today), day)

        // The bill being built is the next one to be cut, today included.
        val statement = if (!today.isAfter(thisMonth)) {
            thisMonth
        } else {
            MoneyClock.clampDay(YearMonth.from(today).plusMonths(1), day)
        }

        val previous = MoneyClock.clampDay(YearMonth.from(statement).minusMonths(1), day)
        return BillingCycle(
            start = previous.plusDays(1),
            statement = statement,
            due = dueAfter(statement, dueDay),
        )
    }

    /** The first [dueDay] strictly after the bill is cut — usually in the following month. */
    fun dueAfter(statement: LocalDate, dueDay: Int): LocalDate {
        val day = dueDay.coerceIn(1, 31)
        val sameMonth = MoneyClock.clampDay(YearMonth.from(statement), day)
        return if (sameMonth.isAfter(statement)) {
            sameMonth
        } else {
            MoneyClock.clampDay(YearMonth.from(statement).plusMonths(1), day)
        }
    }
}
