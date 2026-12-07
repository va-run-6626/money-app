package com.moneytracker.domain.sms

import com.moneytracker.domain.model.Direction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationCaptureTest {

    private val rules = SmsParser.defaultRules()

    private fun parse(body: String, from: String = "indwin.c3.shareapp") =
        SmsParser.parse(from, body, rules)

    // ---- linking an app to an account -------------------------------------------------

    @Test
    fun `an app source is stored with a prefix and read back`() {
        val linked = NotificationSource.link("indwin.c3.shareapp")
        assertEquals("app:indwin.c3.shareapp", linked)
        assertTrue(NotificationSource.isAppSource(linked))
        assertEquals("indwin.c3.shareapp", NotificationSource.packageOf(linked))
        assertNull(NotificationSource.packageOf("SLICE"))
    }

    @Test
    fun `package matching is exact, not fuzzy`() {
        val linked = NotificationSource.link("indwin.c3.shareapp")
        assertTrue(NotificationSource.matches(linked, "indwin.c3.shareapp"))
        assertTrue(NotificationSource.matches(linked, "INDWIN.C3.SHAREAPP"))
        assertFalse(NotificationSource.matches(linked, "indwin.c3.shareapp.debug"))
        assertFalse(NotificationSource.matches(linked, "com.phonepe.app"))
    }

    @Test
    fun `the two capture channels never read each other's traffic`() {
        // An app source must not swallow an SMS from a similarly named bank sender...
        assertFalse(SenderMatch.matches("app:indwin.c3.shareapp", "VM-SLICE"))
        assertFalse(SenderMatch.matches("app:indwin.c3.shareapp", "SLICE"))
        // ...and an SMS sender id must not match a notification package.
        assertFalse(NotificationSource.matches("SLICE", "indwin.c3.shareapp"))
    }

    @Test
    fun `known payment apps are offered by name`() {
        assertEquals("Slice", NotificationSource.presetFor("indwin.c3.shareapp")?.label)
        assertEquals("PhonePe", NotificationSource.presetFor("com.phonepe.app")?.label)
        assertNull(NotificationSource.presetFor("com.whatsapp"))
    }

    // ---- assembling the text a notification carries -----------------------------------

    @Test
    fun `title and text are joined into one line`() {
        val body = NotificationSource.bodyFrom("Slice", "You paid ₹250 to RAJU TEA STALL", null, null)
        assertEquals("Slice · You paid ₹250 to RAJU TEA STALL", body)
    }

    @Test
    fun `repeated and empty fields are not repeated in the body`() {
        val body = NotificationSource.bodyFrom("Payment successful", "Payment successful", "", null)
        assertEquals("Payment successful", body)
    }

    @Test
    fun `newlines and runs of spaces are flattened`() {
        val body = NotificationSource.bodyFrom(null, "Paid   ₹250\nto RAJU", null)
        assertEquals("Paid ₹250 to RAJU", body)
    }

    // ---- reading real payment-app wording ---------------------------------------------

    @Test
    fun `reads a Google Pay payment`() {
        val parsed = parse(
            NotificationSource.bodyFrom("Google Pay", "You paid ₹250 to Raju Tea Stall", null),
            "com.google.android.apps.nbu.paisa.user",
        )
        assertNotNull(parsed)
        assertEquals(25_000L, parsed!!.amountMinor)
        assertEquals(Direction.DEBIT, parsed.direction)
        assertEquals("Raju Tea Stall", parsed.counterparty)
    }

    @Test
    fun `reads a PhonePe payment in lakhs`() {
        val parsed = parse(
            "₹1,24,900 paid to AMAZON",
            "com.phonepe.app",
        )
        assertEquals(12_490_000L, parsed!!.amountMinor)
        assertEquals(Direction.DEBIT, parsed.direction)
    }

    @Test
    fun `reads money received as a credit`() {
        val parsed = parse("You received ₹500 from Rahul", "com.phonepe.app")
        assertEquals(50_000L, parsed!!.amountMinor)
        assertEquals(Direction.CREDIT, parsed.direction)
        assertEquals("Rahul", parsed.counterparty)
    }

    @Test
    fun `a bare payment confirmation with no verb still reads as money going out`() {
        // Slice-style: nothing in it is "debited" or "spent".
        val parsed = parse("Payment of ₹250 was successful")
        assertNotNull(parsed)
        assertEquals(25_000L, parsed!!.amountMinor)
        assertEquals(Direction.DEBIT, parsed.direction)
    }

    @Test
    fun `payment received is still a credit despite the weak marker`() {
        val parsed = parse("Payment of ₹500 received from Rahul")
        assertEquals(Direction.CREDIT, parsed!!.direction)
    }

    @Test
    fun `a bill reminder is not a payment`() {
        // The amount is real but the money has not moved, so nothing should be captured.
        assertNull(parse("Payment of ₹5,000 is due on 5th Dec"))
        assertFalse(SmsParser.looksFinancial("Reminder: payment of ₹5,000 due tomorrow"))
        assertNull(parse("Your autopay of ₹1,200 is scheduled for tomorrow"))
    }

    @Test
    fun `a real debit still parses even when the word due appears`() {
        // "debited" is a statement of fact and outranks the reminder guard.
        val parsed = parse("Rs.1,200 debited for your electricity bill due this week")
        assertEquals(120_000L, parsed!!.amountMinor)
        assertEquals(Direction.DEBIT, parsed.direction)
    }

    @Test
    fun `a chat or delivery notification is not a payment`() {
        assertFalse(SmsParser.looksFinancial("Your order has been shipped and arrives tomorrow"))
        assertNull(parse("Rahul: are you coming at 7?"))
    }

    // ---- the same payment arriving twice, once per channel ----------------------------

    @Test
    fun `a push and the bank SMS for one payment are deduped`() {
        val at = 1_765_000_000_000L
        // The bank SMS landed first and became a row on the Slice spend account.
        val fromSms = ExistingTx(
            id = 11,
            accountId = 2,
            amountMinor = 25_000,
            inflow = false,
            occurredAt = at,
            upiRef = null,
        )
        // The app's own push arrives 40 seconds later with no reference number.
        val push = CaptureCandidate(
            accountId = 2,
            amountMinor = 25_000,
            direction = Direction.DEBIT,
            occurredAt = at + 40_000,
            upiRef = null,
        )
        assertEquals(11L, Capture.duplicateOf(push, listOf(fromSms))?.id)
    }

    @Test
    fun `the same reference from two channels is one payment, hours apart`() {
        val at = 1_765_000_000_000L
        val fromSms = ExistingTx(
            id = 12,
            accountId = 2,
            amountMinor = 25_000,
            inflow = false,
            occurredAt = at,
            upiRef = "412345678901",
        )
        val push = CaptureCandidate(
            accountId = 2,
            amountMinor = 25_000,
            direction = Direction.DEBIT,
            occurredAt = at + 3 * 60 * 60 * 1000,
            upiRef = "412345678901",
        )
        assertNotNull(Capture.duplicateOf(push, listOf(fromSms)))
    }

    @Test
    fun `two genuinely different payments minutes apart are both kept`() {
        val at = 1_765_000_000_000L
        val first = ExistingTx(13, 2, 25_000, false, at, upiRef = "111111111111")
        val second = CaptureCandidate(2, 25_000, Direction.DEBIT, at + 60_000, upiRef = "222222222222")
        assertNull(Capture.duplicateOf(second, listOf(first)))
    }
}
