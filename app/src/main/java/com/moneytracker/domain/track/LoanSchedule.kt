package com.moneytracker.domain.track

import java.time.LocalDate
import java.time.YearMonth

/**
 * When a loan's payments fall, counted from the one fact the app can trust: how many EMIs
 * have been paid. The loan has no start date of its own, so the months are placed around today.
 */
object LoanSchedule {

    /**
     * The month whose EMI is still to pay. If this month's EMI has been logged that is next
     * month; otherwise it is this month, whether the EMI day has passed or not, because an
     * EMI that went unlogged is still owed.
     */
    fun nextUnpaid(today: LocalDate, paidThisMonth: Boolean): YearMonth {
        val now = YearMonth.from(today)
        return if (paidThisMonth) now.plusMonths(1) else now
    }

    /** The month of the last EMI, or null once the loan is cleared. */
    fun clearsIn(today: LocalDate, paymentsLeft: Int, paidThisMonth: Boolean): YearMonth? {
        if (paymentsLeft <= 0) return null
        return nextUnpaid(today, paidThisMonth).plusMonths((paymentsLeft - 1).toLong())
    }

    /** The month of the first EMI, placed back from the next unpaid one. */
    fun firstPayment(today: LocalDate, paymentsMade: Int, paidThisMonth: Boolean): YearMonth =
        nextUnpaid(today, paidThisMonth).minusMonths(paymentsMade.toLong())

    /**
     * What is owed after each payment, from the day of borrowing (index 0, the whole
     * principal) to the last payment (index [months], nothing). This is the loan screen's line.
     */
    fun owedCurve(principalMinor: Long, annualPercent: Double, months: Int, emiMinor: Long): List<Long> {
        if (months <= 0) return listOf(principalMinor.coerceAtLeast(0))
        return (0..months).map { paid ->
            if (paid == 0) principalMinor else LoanCalculator.outstanding(emiMinor, annualPercent, months, paid)
        }
    }
}

/** A line of the plan that goes out every month, reduced to what the trackers total needs. */
data class CommittedLine(val amountMinor: Long, val peakAmountMinor: Long? = null, val peakMonths: Set<Int> = emptySet())

object Committed {

    /**
     * What leaves every month before any spending: the plan's bills and its fixed moves (EMI,
     * SIP, FD), plus the EMI of any loan the plan doesn't already move money for. Card payments
     * and the salary sweep into spending are left out, since they carry spending, not a promise.
     */
    fun monthlyMinor(
        bills: List<CommittedLine>,
        moves: List<CommittedLine>,
        loanEmisNotInPlan: List<Long>,
        monthNumber: Int,
    ): Long {
        val billTotal = bills.sumOf { line ->
            if (monthNumber in line.peakMonths && line.peakAmountMinor != null) line.peakAmountMinor else line.amountMinor
        }
        return billTotal + moves.sumOf { it.amountMinor } + loanEmisNotInPlan.sum()
    }
}
