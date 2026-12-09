package com.moneytracker.domain.receipt

import com.moneytracker.domain.model.Direction
import com.moneytracker.domain.text.PaymentTextParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Fixtures mirror what the recogniser actually produced on the phone, mangled text and all —
 * `NEFO53a…` for a NEFT reference, `POWERED E` from decorative artwork. Reading a tidy invented
 * receipt would prove nothing.
 */
class ReceiptReaderTest {

    private val rules = PaymentTextParser.defaultRules()

    /** Builds a snapshot from (text, top, bottom) rows; left/right rarely matter. */
    private fun snapshot(vararg rows: Triple<String, Float, Float>) = OcrSnapshot(
        rows.map { (text, top, bottom) -> OcrLine(text, 0.05f, top, 0.95f, bottom) },
    )

    private fun read(s: OcrSnapshot) = ReceiptReader.read(s, rules)

    // ---- Google Pay -------------------------------------------------------------------

    private val gpayFromTheTop = snapshot(
        Triple("₹1", 0.12f, 0.19f),
        Triple("Completed", 0.21f, 0.23f),
        Triple("To: Example Payee", 0.26f, 0.28f),
        Triple("7 Dec 2026, 11:49 pm", 0.30f, 0.32f),
        Triple("UPI transaction ID", 0.40f, 0.42f),
        Triple("100000000001", 0.43f, 0.45f),
        Triple("From: ACCOUNT HOLDER (State Bank of India)", 0.50f, 0.52f),
        Triple("State Bank of India 4415", 0.53f, 0.55f),
        Triple("Google Pay", 0.95f, 0.97f),
    )

    @Test
    fun `reads a Google Pay receipt framed from the top`() {
        val reading = read(gpayFromTheTop)
        assertEquals("gpay", reading.templateId)
        assertEquals(100L, reading.amountMinor)          // ₹1
        assertEquals(Direction.DEBIT, reading.direction)
        assertEquals("Example Payee", reading.payee)
        assertEquals("100000000001", reading.reference)
        assertEquals("4415", reading.accountHint)
        assertTrue(reading.usable)
    }

    @Test
    fun `the amount is the biggest text, not the first number on the receipt`() {
        // The reference number is longer and lower; the amount is the tall line near the top.
        assertEquals(100L, read(gpayFromTheTop).amountMinor)
    }

    @Test
    fun `a details pane with no amount says so instead of guessing`() {
        // Exactly what the phone produced when the screenshot missed the top of the receipt.
        val cropped = snapshot(
            Triple("UPI transaction ID", 0.10f, 0.12f),
            Triple("100000000001", 0.13f, 0.15f),
            Triple("To: Example Payee", 0.18f, 0.20f),
            Triple("State Bank of India 4415", 0.26f, 0.28f),
            Triple("Completed", 0.34f, 0.36f),
            Triple("7 Dec 2026, 11:49 pm", 0.38f, 0.40f),
            Triple("Google Pay", 0.95f, 0.97f),
        )
        val reading = read(cropped)
        assertNull(reading.amountMinor)
        assertTrue("amount" in reading.missing)
        assertTrue(!reading.usable)
        // It still gets everything else, so the user types one number rather than all of them.
        assertEquals("Example Payee", reading.payee)
        assertEquals("100000000001", reading.reference)
    }

    // ---- Slice ------------------------------------------------------------------------

    @Test
    fun `reads a Slice transfer that prints no rupee symbol`() {
        val reading = read(
            snapshot(
                Triple("Self transfer of 100", 0.10f, 0.14f),
                Triple("To SBI", 0.16f, 0.18f),
                Triple("07 Dec '26, 11:57 pm", 0.19f, 0.21f),
                Triple("Notes: self transfer", 0.23f, 0.25f),
                Triple("From: slice savings", 0.30f, 0.32f),
                Triple("XX6320", 0.33f, 0.35f),
                Triple("UPI Transaction ID", 0.40f, 0.42f),
                Triple("NEFO53a6101849b4a9380e Off8b4e6509 cb", 0.43f, 0.45f),
                Triple("POWERED E", 0.60f, 0.62f),
                Triple("slice", 0.95f, 0.97f),
            ),
        )
        assertEquals("slice", reading.templateId)
        assertEquals(10_000L, reading.amountMinor)       // ₹100, no symbol anywhere
        assertEquals(Direction.DEBIT, reading.direction)
        assertEquals("SBI", reading.payee)
        assertEquals("6320", reading.accountHint)
    }

    @Test
    fun `decorative noise never becomes the payee`() {
        val reading = read(
            snapshot(
                Triple("Self transfer of 100", 0.10f, 0.14f),
                Triple("From: slice savings", 0.30f, 0.32f),
                Triple("POWERED E", 0.60f, 0.62f),
                Triple("slice", 0.95f, 0.97f),
            ),
        )
        assertEquals(10_000L, reading.amountMinor)
        assertNull(reading.payee)
    }

    // ---- PhonePe ----------------------------------------------------------------------

    @Test
    fun `reads a PhonePe payment`() {
        val reading = read(
            snapshot(
                Triple("₹1,249", 0.11f, 0.18f),
                Triple("Paid to Rahul Sharma", 0.22f, 0.24f),
                Triple("Transaction ID T2612072359012345", 0.40f, 0.42f),
                Triple("PhonePe", 0.95f, 0.97f),
            ),
        )
        assertEquals("phonepe", reading.templateId)
        assertEquals(124_900L, reading.amountMinor)
        assertEquals("Rahul Sharma", reading.payee)
    }

    // ---- fallbacks --------------------------------------------------------------------

    @Test
    fun `an unknown app still reads a plain receipt`() {
        val reading = read(
            snapshot(
                Triple("Payment receipt", 0.10f, 0.12f),
                Triple("Rs.450 paid to CHAI POINT", 0.20f, 0.23f),
                Triple("Ref 998877665544", 0.30f, 0.32f),
            ),
        )
        assertEquals(ReceiptReading.GENERIC, reading.templateId)
        assertEquals(45_000L, reading.amountMinor)
        assertEquals("CHAI POINT", reading.payee)
        assertEquals("998877665544", reading.reference)
    }

    @Test
    fun `money received reads as a credit`() {
        val reading = read(
            snapshot(
                Triple("₹500", 0.12f, 0.19f),
                Triple("Received from Rahul Sharma", 0.22f, 0.24f),
                Triple("Google Pay", 0.95f, 0.97f),
            ),
        )
        assertEquals(Direction.CREDIT, reading.direction)
        assertEquals(50_000L, reading.amountMinor)
    }

    @Test
    fun `an empty reading is reported, not invented`() {
        val reading = read(OcrSnapshot(emptyList()))
        assertNull(reading.amountMinor)
        assertTrue(!reading.usable)
    }
}
