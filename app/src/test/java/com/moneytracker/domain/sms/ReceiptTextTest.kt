package com.moneytracker.domain.sms

import com.moneytracker.domain.model.Direction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Receipt screenshots, as text recognition actually returns them: one line per visual line. */
class ReceiptTextTest {

    private val rules = SmsParser.defaultRules()

    private fun read(lines: List<String>) =
        SmsParser.parse("share", ReceiptText.flatten(lines), rules)

    @Test
    fun `lines are joined with a separator the parser respects`() {
        val body = ReceiptText.flatten(listOf("₹100", "Paid to", "Rahul Sharma"))
        assertEquals("₹100 · Paid to · Rahul Sharma", body)
    }

    @Test
    fun `blank lines, repeats and button labels are dropped`() {
        val body = ReceiptText.flatten(
            listOf("₹100", "", "   ", "₹100", "Share", "Done", "Paid to Rahul"),
        )
        assertEquals("₹100 · Paid to Rahul", body)
    }

    @Test
    fun `reads a Google Pay receipt screenshot`() {
        val parsed = read(
            listOf(
                "₹100",
                "Completed",
                "Paid to",
                "Rahul Sharma",
                "8 Dec 2026, 12:04 am",
                "UPI transaction ID",
                "412345678901",
                "From",
                "SBI XXXX1234",
            ),
        )
        assertNotNull(parsed)
        assertEquals(10_000L, parsed!!.amountMinor)
        assertEquals(Direction.DEBIT, parsed.direction)
        assertEquals("Rahul Sharma", parsed.counterparty)
        assertEquals("412345678901", parsed.upiRef)
        assertEquals("1234", parsed.accountHint)
    }

    @Test
    fun `reads a Slice card receipt screenshot`() {
        val parsed = read(
            listOf("slice", "Payment successful", "₹1,249", "AMAZON", "spent on your card", "7 Dec"),
        )
        assertNotNull(parsed)
        assertEquals(124_900L, parsed!!.amountMinor)
        assertEquals(Direction.DEBIT, parsed.direction)
    }

    @Test
    fun `reads money received on a receipt`() {
        val parsed = read(listOf("₹500", "Received from", "Rahul Sharma", "Completed"))
        assertEquals(Direction.CREDIT, parsed!!.direction)
        assertEquals("Rahul Sharma", parsed.counterparty)
    }

    @Test
    fun `a payee is not swallowed by the words after it`() {
        val parsed = read(listOf("₹250", "Paid to", "RAJU TEA STALL", "Completed", "8 Dec 2026"))
        assertEquals("RAJU TEA STALL", parsed!!.counterparty)
    }

    @Test
    fun `receipt furniture is not mistaken for a payee`() {
        // "Add from receipt", "Paid from your account" and the like must not become the payee.
        val parsed = read(listOf("Add from receipt", "₹237", "Paid to", "CHAI POINT", "Completed"))
        assertEquals("CHAI POINT", parsed!!.counterparty)
    }

    @Test
    fun `reads a slice self transfer whose receipt prints no rupee symbol`() {
        // Exactly as the recogniser returned it from the phone.
        val parsed = read(
            listOf(
                "Self transfer of 100", "To SBI", "07 Dec '26, 11:57 pm", "Notes: self transfer",
                "Details", "From: slice savings", "XX6320", "Transfers", "UPI Transaction ID",
            ),
        )
        assertNotNull(parsed)
        assertEquals(10_000L, parsed!!.amountMinor)
        assertEquals(Direction.DEBIT, parsed.direction)
        assertEquals("6320", parsed.accountHint)
    }

    @Test
    fun `a reference number is never mistaken for an amount`() {
        // The GPay details pane, with no amount visible anywhere in it.
        val parsed = read(
            listOf(
                "UPI transaction ID", "100000000001", "To: Example Payee",
                "Google transaction ID", "CICAgLiO6aubMw", "Completed", "7 Dec 2026, 11:49 pm",
            ),
        )
        assertNull(parsed)
    }

    @Test
    fun `a phrase beginning with the is not a payee`() {
        val parsed = read(listOf("Paid ₹100", "from the screenshot", "to CHAI POINT"))
        assertEquals("CHAI POINT", parsed!!.counterparty)
    }

    @Test
    fun `a screenshot of something that is not a payment reads as nothing`() {
        val body = ReceiptText.flatten(listOf("Settings", "Notifications", "Privacy"))
        assertTrue(SmsParser.parse("share", body, rules) == null)
    }
}
