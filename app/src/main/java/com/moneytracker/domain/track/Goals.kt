package com.moneytracker.domain.track

import java.time.LocalDate

/** Something being saved towards: how far along it is, as a share and as a whole percent. */
object Goals {

    fun fraction(currentMinor: Long, targetMinor: Long): Float =
        if (targetMinor > 0) (currentMinor.toFloat() / targetMinor).coerceIn(0f, 1f) else 0f

    /** Rounded to the nearest percent, but never 100% until it is really there. */
    fun percent(currentMinor: Long, targetMinor: Long): Int = when {
        targetMinor <= 0 -> 0
        currentMinor >= targetMinor -> 100
        else -> Math.round(currentMinor.coerceAtLeast(0) * 100.0 / targetMinor).toInt().coerceAtMost(99)
    }
}

/**
 * A balance copied by hand from a passbook, EPF above all. Nothing can read it for you, so
 * the app's part is to remember when it was last copied and when to ask again.
 */
object Passbook {

    /** How often the app asks for the balance again. */
    const val CHECK_EVERY_MONTHS = 3L

    /** What went in this year: your share, the employer's share and the interest. */
    fun addedThisYear(yourShareMinor: Long, employerShareMinor: Long, interestMinor: Long): Long =
        yourShareMinor + employerShareMinor + interestMinor

    /** The balance as the year began: today's figure less what this year added. */
    fun atStartOfYear(balanceMinor: Long, addedThisYearMinor: Long): Long =
        (balanceMinor - addedThisYearMinor).coerceAtLeast(0)

    /** When to copy the balance again. */
    fun nextCheck(lastChecked: LocalDate): LocalDate = lastChecked.plusMonths(CHECK_EVERY_MONTHS)

    /** Whether it's time to copy it again. */
    fun due(lastChecked: LocalDate, today: LocalDate): Boolean = !today.isBefore(nextCheck(lastChecked))
}
