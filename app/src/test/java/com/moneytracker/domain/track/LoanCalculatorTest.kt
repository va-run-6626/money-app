package com.moneytracker.domain.track

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Loan arithmetic, checked against figures you can verify in any EMI calculator. These are the
 * numbers someone will hold up against their bank's statement, so being a few rupees out is not
 * acceptable — a few paise, from rounding once at the end, is.
 */
class LoanCalculatorTest {

    private val borrowed = 1_60_000_00L
    private val rate = 11.5
    private val term = 48

    @Test
    fun `the EMI is the one a bank would quote`() {
        val emi = LoanCalculator.emi(borrowed, rate, term)
        assertTrue("got ${emi / 100.0}", emi in 4_170_00..4_180_00)
    }

    @Test
    fun `no interest means the principal split evenly`() {
        assertEquals(10_000_00L, LoanCalculator.emi(1_20_000_00L, 0.0, 12))
        assertEquals(1_20_000_00L, LoanCalculator.outstanding(10_000_00L, 0.0, 12, 0))
        assertEquals(20_000_00L, LoanCalculator.outstanding(10_000_00L, 0.0, 12, 10))
    }

    @Test
    fun `nothing is owed once every payment is made`() {
        val emi = LoanCalculator.emi(borrowed, rate, term)
        assertEquals(0L, LoanCalculator.outstanding(emi, rate, term, term))
        assertEquals(0L, LoanCalculator.outstanding(emi, rate, term, term + 5))
    }

    @Test
    fun `before the first payment the whole principal is owed`() {
        val emi = LoanCalculator.emi(borrowed, rate, term)
        val owed = LoanCalculator.outstanding(emi, rate, term, 0)
        assertTrue("within a rupee of the principal", kotlin.math.abs(owed - borrowed) < 100)
    }

    @Test
    fun `what is owed only ever falls`() {
        val emi = LoanCalculator.emi(borrowed, rate, term)
        var previous = Long.MAX_VALUE
        for (paid in 0..term) {
            val owed = LoanCalculator.outstanding(emi, rate, term, paid)
            assertTrue("payment $paid went up", owed <= previous)
            previous = owed
        }
    }

    @Test
    fun `principal paid plus what is owed is what you borrowed`() {
        val emi = LoanCalculator.emi(borrowed, rate, term)
        val standing = LoanCalculator.standing(borrowed, rate, term, emi, paymentsMade = 19)
        assertEquals(borrowed, standing.principalPaidMinor + standing.outstandingMinor)
        assertEquals(29, standing.paymentsLeft)
    }

    @Test
    fun `interest paid plus principal paid is what has actually left your account`() {
        val emi = LoanCalculator.emi(borrowed, rate, term)
        val standing = LoanCalculator.standing(borrowed, rate, term, emi, paymentsMade = 19)
        assertEquals(emi * 19, standing.principalPaidMinor + standing.interestPaidMinor)
    }

    @Test
    fun `interest still to come plus what is owed is what is still to pay`() {
        val emi = LoanCalculator.emi(borrowed, rate, term)
        val standing = LoanCalculator.standing(borrowed, rate, term, emi, paymentsMade = 19)
        assertEquals(emi * 29, standing.outstandingMinor + standing.interestRemainingMinor)
    }

    @Test
    fun `paying more clears it sooner and costs less`() {
        val emi = LoanCalculator.emi(borrowed, rate, term)
        val standing = LoanCalculator.standing(borrowed, rate, term, emi, paymentsMade = 19)
        val payoff = LoanCalculator.payoffWithExtra(
            outstandingMinor = standing.outstandingMinor,
            annualPercent = rate,
            emiMinor = emi,
            extraMinor = 1_000_00,
            paymentsLeft = standing.paymentsLeft,
        )!!
        assertTrue("sooner", payoff.months < standing.paymentsLeft)
        assertTrue("months saved reported", payoff.monthsSaved > 0)
        assertTrue("some interest saved", payoff.interestSavedMinor > 0)
        assertTrue(
            "and not more than there was to save",
            payoff.interestSavedMinor < standing.interestRemainingMinor,
        )
    }

    @Test
    fun `paying nothing extra changes nothing`() {
        val emi = LoanCalculator.emi(borrowed, rate, term)
        val standing = LoanCalculator.standing(borrowed, rate, term, emi, paymentsMade = 19)
        val payoff = LoanCalculator.payoffWithExtra(
            standing.outstandingMinor, rate, emi, extraMinor = 0, paymentsLeft = standing.paymentsLeft,
        )!!
        assertEquals(standing.paymentsLeft, payoff.months)
        assertEquals(0, payoff.monthsSaved)
    }

    @Test
    fun `a payment that cannot cover the interest is refused rather than guessed at`() {
        assertNull(
            "this loan never clears, so no figure would be honest",
            LoanCalculator.payoffWithExtra(
                outstandingMinor = 10_00_000_00L,
                annualPercent = 24.0,
                emiMinor = 100_00,
                extraMinor = 0,
                paymentsLeft = 240,
            ),
        )
    }

    @Test
    fun `a loan with nothing left asks nothing of you`() {
        assertNull(LoanCalculator.payoffWithExtra(0, rate, 4_175_00, 0, 0))
        assertEquals(0L, LoanCalculator.emi(0, rate, term))
        assertEquals(0L, LoanCalculator.emi(borrowed, rate, 0))
    }
}
