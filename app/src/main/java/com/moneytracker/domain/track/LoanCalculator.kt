package com.moneytracker.domain.track

import kotlin.math.ceil
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToLong

/** Where a loan stands: what is left, what it has cost, and what it will cost. */
data class LoanStanding(
    val outstandingMinor: Long,
    val principalPaidMinor: Long,
    val interestPaidMinor: Long,
    val interestRemainingMinor: Long,
    val paymentsMade: Int,
    val paymentsLeft: Int,
)

/** What paying a little more each month would do. */
data class Payoff(
    val months: Int,
    val monthsSaved: Int,
    val interestSavedMinor: Long,
)

/**
 * Loan arithmetic, the ordinary amortising kind every Indian EMI is.
 *
 * Money stays a [Long] of paise at every boundary. The interior uses doubles, because
 * compound interest is a power function and there is no honest way around it — but nothing
 * leaves this file as a double, and every exit rounds once, half-up.
 */
object LoanCalculator {

    /**
     * A thousandth of a month — about three quarters of an hour.
     *
     * Both the EMI and the outstanding balance are rounded to whole paise before they reach
     * these formulas, and that rounding alone moves the computed month count by around 1e-5.
     * Anything smaller than this is that noise; anything a borrower would recognise as a part
     * month is at least 1/30, thirty times larger, and still rounds up to a payment they owe.
     */
    private const val EPSILON = 1e-3

    /** A monthly rate from an annual percentage. 11.5% a year is 0.00958… a month. */
    fun monthlyRate(annualPercent: Double): Double = annualPercent / 12.0 / 100.0

    /**
     * The level payment that clears [principalMinor] in [months] at [annualPercent].
     *
     * At zero interest this is just the principal split evenly, which is the limit of the
     * formula and worth special-casing rather than dividing by zero.
     */
    fun emi(principalMinor: Long, annualPercent: Double, months: Int): Long {
        if (principalMinor <= 0 || months <= 0) return 0
        val rate = monthlyRate(annualPercent)
        if (rate <= 0.0) return ceil(principalMinor.toDouble() / months).roundToLong()
        val growth = (1.0 + rate).pow(months)
        return (principalMinor * rate * growth / (growth - 1.0)).roundToLong()
    }

    /** What is still owed after [paymentsMade] payments of [emiMinor]. */
    fun outstanding(
        emiMinor: Long,
        annualPercent: Double,
        months: Int,
        paymentsMade: Int,
    ): Long {
        val left = (months - paymentsMade).coerceAtLeast(0)
        if (left == 0 || emiMinor <= 0) return 0
        val rate = monthlyRate(annualPercent)
        if (rate <= 0.0) return emiMinor * left
        val discount = 1.0 - (1.0 + rate).pow(-left)
        return (emiMinor * discount / rate).roundToLong()
    }

    /** Everything the loan screen states, from the four facts a user actually knows. */
    fun standing(
        principalMinor: Long,
        annualPercent: Double,
        months: Int,
        emiMinor: Long,
        paymentsMade: Int,
    ): LoanStanding {
        val paid = paymentsMade.coerceIn(0, months)
        val left = months - paid
        val owed = outstanding(emiMinor, annualPercent, months, paid)
        val principalPaid = (principalMinor - owed).coerceAtLeast(0)
        val interestPaid = (emiMinor * paid - principalPaid).coerceAtLeast(0)
        val interestRemaining = (emiMinor * left - owed).coerceAtLeast(0)
        return LoanStanding(
            outstandingMinor = owed,
            principalPaidMinor = principalPaid,
            interestPaidMinor = interestPaid,
            interestRemainingMinor = interestRemaining,
            paymentsMade = paid,
            paymentsLeft = left,
        )
    }

    /**
     * How long [outstandingMinor] takes to clear when each payment is [emiMinor] + [extraMinor],
     * and what that saves against carrying on as you are.
     *
     * Returns null when the payment cannot cover even the interest, because then the loan never
     * clears and any figure would be a lie.
     */
    fun payoffWithExtra(
        outstandingMinor: Long,
        annualPercent: Double,
        emiMinor: Long,
        extraMinor: Long,
        paymentsLeft: Int,
    ): Payoff? {
        val payment = emiMinor + extraMinor
        if (payment <= 0 || outstandingMinor <= 0) return null
        val rate = monthlyRate(annualPercent)

        // The last payment is almost never a whole EMI, so the count rounds up — but a power
        // function lands on 28.9999999 as readily as on 29.0000001, and ceil on the second
        // would quietly invent an extra month. The epsilon absorbs that, and nothing else:
        // a genuine part-month still rounds up to a payment you really have to make.
        val months = if (rate <= 0.0) {
            ceil(outstandingMinor.toDouble() / payment - EPSILON).toInt()
        } else {
            val interestOnly = outstandingMinor * rate
            if (payment <= interestOnly) return null
            val ratio = 1.0 - outstandingMinor * rate / payment
            ceil(-ln(ratio) / ln(1.0 + rate) - EPSILON).toInt()
        }.coerceAtLeast(1)

        val asIs = emiMinor * paymentsLeft - outstandingMinor
        val withExtra = payment.toLong() * months - outstandingMinor
        return Payoff(
            months = months,
            monthsSaved = (paymentsLeft - months).coerceAtLeast(0),
            interestSavedMinor = (asIs - withExtra).coerceAtLeast(0),
        )
    }
}
