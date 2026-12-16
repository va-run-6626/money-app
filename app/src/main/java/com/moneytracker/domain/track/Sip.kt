package com.moneytracker.domain.track

import java.time.YearMonth

/** One SIP instalment as the SIP maths needs it: the month it counts for and how much went in. */
data class SipPayment(val month: YearMonth, val amountMinor: Long)

/** One month on the SIP's year chart. */
data class SipMonth(
    val month: YearMonth,
    val paidMinor: Long,
    /** Nothing went in, the SIP was already running, and the month is over. */
    val missed: Boolean,
    /** Later than the current month: nothing can have happened yet. */
    val ahead: Boolean,
)

/**
 * A standing monthly investment, planned against actual. What went in is read from the
 * instalments the app logged; the value is whatever was last typed in, because this app holds
 * no market data.
 */
object Sip {

    /**
     * Months that passed with nothing going in: from the first instalment the app saw up to last
     * month. The current month is never missed, because it isn't over. Oldest first. A SIP can
     * only have missed as many months as its plan has left, so a finished one misses nothing.
     */
    fun missed(payments: List<SipPayment>, current: YearMonth, monthsLeft: Int = Int.MAX_VALUE): List<YearMonth> {
        if (monthsLeft <= 0) return emptyList()
        val paid = payments.filter { it.amountMinor > 0 }.map { it.month }.toSet()
        val first = paid.minOrNull() ?: return emptyList()
        val out = mutableListOf<YearMonth>()
        var month = first
        while (month < current) {
            if (month !in paid) out += month
            month = month.plusMonths(1)
        }
        return out.take(monthsLeft)
    }

    /** January to December of the current year, each with what went in and whether it was a gap. */
    fun year(payments: List<SipPayment>, current: YearMonth, monthsLeft: Int = Int.MAX_VALUE): List<SipMonth> {
        val gaps = missed(payments, current, monthsLeft).toSet()
        val byMonth = payments.groupBy { it.month }.mapValues { (_, list) -> list.sumOf { it.amountMinor } }
        return (1..12).map { m ->
            val month = YearMonth.of(current.year, m)
            SipMonth(
                month = month,
                paidMinor = byMonth[month] ?: 0L,
                missed = month in gaps,
                ahead = month > current,
            )
        }
    }

    /** Whether anything went in for [month]. */
    fun paidIn(payments: List<SipPayment>, month: YearMonth): Boolean =
        payments.any { it.month == month && it.amountMinor > 0 }

    /** What it has made or lost, against what went in. */
    fun gainMinor(investedMinor: Long, valueMinor: Long): Long = valueMinor - investedMinor

    /** The gain as a percentage of what went in, or null when nothing has gone in yet. */
    fun gainPercent(investedMinor: Long, valueMinor: Long): Double? =
        if (investedMinor > 0) (valueMinor - investedMinor) * 100.0 / investedMinor else null
}
