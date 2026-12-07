package com.moneytracker.domain.sms

import com.moneytracker.domain.model.Direction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Text as the payment apps actually hand it to a share target. Sharing a receipt is the capture
 * channel that needs no permission, so these shapes have to read cleanly.
 */
class ShareCaptureTest {

    private val rules = SmsParser.defaultRules()

    private fun share(text: String) = SmsParser.parse("share", text, rules)

    @Test
    fun `reads a Google Pay receipt`() {
        val parsed = share("₹100\nPaid to Rahul Sharma\nUPI transaction ID 412345678901\n8 Dec 2026, 12:04 am")
        assertNotNull(parsed)
        assertEquals(10_000L, parsed!!.amountMinor)
        assertEquals(Direction.DEBIT, parsed.direction)
        assertEquals("Rahul Sharma", parsed.counterparty)
        assertEquals("412345678901", parsed.upiRef)
    }

    @Test
    fun `reads a PhonePe receipt`() {
        val parsed = share("Paid ₹100 to Rahul Sharma\nTransaction ID T2612072359012345\nDebited from SBI XXXX1234")
        assertEquals(10_000L, parsed!!.amountMinor)
        assertEquals(Direction.DEBIT, parsed.direction)
        assertEquals("1234", parsed.accountHint)
    }

    @Test
    fun `reads a Slice receipt`() {
        val parsed = share("slice · You paid ₹1,249 to AMAZON on 7 Dec")
        assertEquals(124_900L, parsed!!.amountMinor)
        assertEquals("AMAZON", parsed.counterparty)
    }

    @Test
    fun `a masked account number is recognised without an a slash c keyword`() {
        assertEquals("5678", share("Paid ₹250 from **** 5678")!!.accountHint)
        assertEquals("1234", share("₹250 debited · SBI XXXX1234")!!.accountHint)
        // A plain number must not be mistaken for an account.
        assertNull(share("Paid ₹250 to Rahul on 7 Dec 2026")!!.accountHint)
    }

    @Test
    fun `reads money received`() {
        val parsed = share("₹500 received from Rahul Sharma\nUPI Ref 998877665544")
        assertEquals(Direction.CREDIT, parsed!!.direction)
        assertEquals(50_000L, parsed.amountMinor)
    }

    @Test
    fun `a self transfer between own accounts still reads as a debit`() {
        val parsed = share("₹100 transferred · Paid to SELF · SBI XXXX1234")
        assertEquals(10_000L, parsed!!.amountMinor)
        assertEquals(Direction.DEBIT, parsed.direction)
    }

    @Test
    fun `sharing a link with no amount captures nothing`() {
        assertNull(share("https://pay.google.com/receipt/abcdef"))
        assertNull(share("Check out this payment!"))
    }

    @Test
    fun `an empty share captures nothing`() {
        assertNull(share(""))
        assertNull(share("   "))
    }
}
