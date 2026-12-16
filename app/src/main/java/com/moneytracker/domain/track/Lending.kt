package com.moneytracker.domain.track

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

/** One ledger entry tied to a lending, as far as the lending maths needs it. */
data class LendingEntry(val inflow: Boolean, val amountMinor: Long)

/** Where one lending stands: what was agreed, what has come back, and what is still out. */
data class LendingStanding(
    val amountMinor: Long,
    val backMinor: Long,
) {
    val outstandingMinor: Long get() = (amountMinor - backMinor).coerceAtLeast(0)
    val fractionBack: Float get() = if (amountMinor > 0) (backMinor.toFloat() / amountMinor).coerceIn(0f, 1f) else 0f
    val cleared: Boolean get() = outstandingMinor == 0L
}

/**
 * Money lent and borrowed between people. Nothing here is stored twice: what has come back is
 * read from the entries that carry the lending's id.
 */
object Lending {

    /**
     * What has come back. For money they owe you, that is money arriving; for money you owe
     * them, it is money leaving. The first entry, the one that opened the lending, moves the
     * other way and so is never counted as coming back.
     */
    fun standing(amountMinor: Long, theyOwe: Boolean, entries: List<LendingEntry>): LendingStanding =
        LendingStanding(
            amountMinor = amountMinor,
            backMinor = entries.filter { it.inflow == theyOwe }.sumOf { it.amountMinor },
        )

    private val dayMonth = DateTimeFormatter.ofPattern("d MMMM")

    /** "today", "yesterday", "8 days ago", and past a month "since 12 November". */
    fun since(started: LocalDate, today: LocalDate): String {
        val days = ChronoUnit.DAYS.between(started, today)
        return when {
            days <= 0 -> "today"
            days == 1L -> "yesterday"
            days <= 30 -> "$days days ago"
            else -> "since ${started.format(dayMonth)}"
        }
    }

    /** How old the oldest open lending is, in days. */
    fun oldestDays(starts: List<LocalDate>, today: LocalDate): Long? =
        starts.minOrNull()?.let { ChronoUnit.DAYS.between(it, today).coerceAtLeast(0) }

    private val small = listOf("no", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten")

    /** "one person", "three people", "12 people". */
    fun people(count: Int): String {
        val number = small.getOrNull(count) ?: count.toString()
        return if (count == 1) "$number person" else "$number people"
    }

    /** "₹4,000 of ₹8,000 came back" or "nothing back yet", with the formatting left to the caller. */
    fun progress(standing: LendingStanding, format: (Long) -> String, theyOwe: Boolean = true): String = when {
        standing.backMinor <= 0 -> if (theyOwe) "nothing back yet" else "nothing paid back yet"
        else -> "${format(standing.backMinor)} of ${format(standing.amountMinor)} " +
            if (theyOwe) "came back" else "paid back"
    }
}
