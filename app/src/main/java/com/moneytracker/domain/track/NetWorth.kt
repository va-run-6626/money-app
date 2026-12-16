package com.moneytracker.domain.track

import java.time.YearMonth

/** One line of net worth: something owned, or something owed (a negative amount). */
data class NetWorthLine(
    val label: String,
    val amountMinor: Long,
    /** Money you could spend today; the screen draws its bar in the accent colour. */
    val spendable: Boolean = false,
) {
    val owed: Boolean get() = amountMinor < 0
}

/** What goes into net worth, already worked out by the screens that own each part. */
data class NetWorthParts(
    /** Hub, spend and cash accounts together. */
    val spendableMinor: Long = 0,
    /** FDs, sweeps and other deposit accounts. */
    val parkedMinor: Long = 0,
    /** Standing investments at the value last typed in. */
    val investmentsMinor: Long = 0,
    /** Hand-read holdings such as EPF, each under its own name. */
    val holdings: List<Pair<String, Long>> = emptyList(),
    /** What people still owe you. */
    val lentMinor: Long = 0,
    /** What all the cards owe; below zero means a card is in credit. */
    val cardOwedMinor: Long = 0,
    /** Each loan's outstanding principal, under the loan's name. */
    val loans: List<Pair<String, Long>> = emptyList(),
    /** What you still owe people. */
    val borrowedMinor: Long = 0,
)

/**
 * Everything you own, less what you owe. Every figure comes from somewhere the user already
 * keeps; this only adds them up and keeps the month-end totals so the line can be drawn.
 */
object NetWorth {

    /** Owned lines largest first, then what is owed, largest first. Zero lines are left out. */
    fun lines(parts: NetWorthParts): List<NetWorthLine> {
        val candidates = buildList {
            parts.holdings.forEach { (name, value) -> add(NetWorthLine(name, value)) }
            add(NetWorthLine("FD & sweep", parts.parkedMinor))
            add(NetWorthLine("Investments", parts.investmentsMinor))
            add(NetWorthLine("Spendable & cash", parts.spendableMinor, spendable = true))
            add(NetWorthLine("Lent to friends", parts.lentMinor))
            if (parts.cardOwedMinor < 0) add(NetWorthLine("Credit on the card", -parts.cardOwedMinor))
        }
        val owned = candidates.filter { it.amountMinor > 0 }.sortedByDescending { it.amountMinor }

        val owed = buildList {
            if (parts.cardOwedMinor > 0) add(NetWorthLine("Owed on the card", -parts.cardOwedMinor))
            parts.loans.forEach { (name, left) -> if (left > 0) add(NetWorthLine("Owed on $name", -left)) }
            if (parts.borrowedMinor > 0) add(NetWorthLine("Owed to friends", -parts.borrowedMinor))
        }.sortedBy { it.amountMinor }

        // Anything owned that has gone below zero (an overdrawn account, a holding read as a loss)
        // is still part of the total, so it shows with what is owed and the lines add up.
        val belowZero = candidates.filter { it.amountMinor < 0 }.sortedBy { it.amountMinor }
        return owned + owed + belowZero
    }

    fun total(parts: NetWorthParts): Long =
        parts.spendableMinor + parts.parkedMinor + parts.investmentsMinor + parts.holdings.sumOf { it.second } +
            parts.lentMinor - parts.cardOwedMinor - parts.loans.sumOf { it.second.coerceAtLeast(0) } - parts.borrowedMinor

    /** Change since the end of last month, or null when last month was never recorded. */
    fun changeThisMonth(history: Map<YearMonth, Long>, month: YearMonth, current: Long): Long? =
        history[month.minusMonths(1)]?.let { current - it }

    /**
     * Change since the end of last year. When last December was never recorded, it counts from
     * the earliest month recorded this year, and [Change.from] says which month that was.
     */
    fun changeThisYear(history: Map<YearMonth, Long>, month: YearMonth, current: Long): Change? {
        val lastDecember = YearMonth.of(month.year - 1, 12)
        history[lastDecember]?.let { return Change(current - it, lastDecember) }
        val earliest = history.keys.filter { it.year == month.year && it < month }.minOrNull() ?: return null
        return Change(current - history.getValue(earliest), earliest)
    }

    data class Change(val minor: Long, val from: YearMonth)

    /** This year's month-end figures in month order, with the current month's live figure last. */
    fun yearLine(history: Map<YearMonth, Long>, month: YearMonth, current: Long): List<Pair<YearMonth, Long>> =
        (history.filterKeys { it.year == month.year && it < month } + (month to current))
            .toList()
            .sortedBy { it.first }

    /** Reads the stored month keys ("net_worth_2026-12") back into months. */
    fun parseHistory(entries: List<Pair<String, String>>, prefix: String): Map<YearMonth, Long> =
        entries.mapNotNull { (key, value) ->
            val month = runCatching { YearMonth.parse(key.removePrefix(prefix)) }.getOrNull()
            val minor = value.toLongOrNull()
            if (month != null && minor != null) month to minor else null
        }.toMap()
}
