package com.moneytracker.domain.text

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenGateTest {

    @Test
    fun `a finished payment is recognised`() {
        assertTrue(ScreenGate.isCompletedPayment("₹100 · Completed · Paid to Rahul Sharma"))
        assertTrue(ScreenGate.isCompletedPayment("Payment successful · ₹1,249 · AMAZON"))
        assertTrue(ScreenGate.isCompletedPayment("Transfer successful · Self transfer of 100"))
        assertTrue(ScreenGate.isCompletedPayment("₹250 debited from your account"))
    }

    @Test
    fun `the amount being typed is never a payment`() {
        // The single most important case: this screen shows the amount before anything happens.
        assertFalse(ScreenGate.isCompletedPayment("Enter amount · ₹100 · Proceed to pay"))
        assertFalse(ScreenGate.isCompletedPayment("₹100 · Pay now"))
        assertFalse(ScreenGate.isCompletedPayment("Confirm payment · ₹100 · Paid to Rahul"))
    }

    @Test
    fun `a failed or pending payment is never recorded`() {
        assertFalse(ScreenGate.isCompletedPayment("Payment failed · ₹100 · Try again"))
        assertFalse(ScreenGate.isCompletedPayment("₹100 · Transaction pending"))
        assertFalse(ScreenGate.isCompletedPayment("Payment successful · but declined by bank"))
        assertFalse(ScreenGate.isCompletedPayment("₹100 · Processing · Paid to Rahul"))
    }

    @Test
    fun `a request for money is not a payment made`() {
        assertFalse(ScreenGate.isCompletedPayment("Rahul is requesting ₹100 · Pay now"))
        assertFalse(ScreenGate.isCompletedPayment("Request money · ₹100"))
    }

    @Test
    fun `an ordinary screen with no completion wording is ignored`() {
        assertFalse(ScreenGate.isCompletedPayment("Home · Balance ₹4,700 · Send money"))
        assertFalse(ScreenGate.isCompletedPayment("Scan any QR · ₹100"))
    }
}
