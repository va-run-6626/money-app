package com.moneytracker.domain.receipt

import com.moneytracker.domain.model.Direction
import com.moneytracker.domain.text.PaymentTextParser
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The real thing: recognition output captured from the phone, names and references masked but
 * every quirk kept. These are the receipts the templates exist to read, and they contain mistakes
 * no invented fixture would have thought of — the rupee sign came back as the letter T.
 */
class ReceiptFixtureTest {

    private val json = Json { ignoreUnknownKeys = true }
    private val rules = PaymentTextParser.defaultRules()

    private fun load(name: String): OcrSnapshot {
        val stream = javaClass.getResourceAsStream("/receipts/$name.json")
            ?: error("missing fixture $name")
        return json.decodeFromString(OcrSnapshot.serializer(), stream.bufferedReader().readText())
    }

    @Test
    fun `reads a real Slice payment receipt`() {
        val reading = ReceiptReader.read(load("slice-payment"), rules)

        assertEquals("slice", reading.templateId)
        // The amount line came back as 'T679': the recogniser read ₹ as a capital T.
        assertEquals(67_900L, reading.amountMinor)
        assertEquals(Direction.DEBIT, reading.direction)
        assertEquals("Example Payee", reading.payee)
        assertEquals("100000000001", reading.reference)
        // 'Xx6320' under "From slice savings" — not the payee's masked VPA higher up the receipt.
        assertEquals("6320", reading.accountHint)
        assertTrue(reading.usable)
    }

    @Test
    fun `reads a real Google Pay payment receipt`() {
        val reading = ReceiptReader.read(load("gpay-payment"), rules)

        assertEquals("gpay", reading.templateId)
        // Google Pay's receipt lost its rupee sign entirely: the line is just '170'.
        assertEquals(17_000L, reading.amountMinor)
        assertEquals(Direction.DEBIT, reading.direction)
        assertEquals("Zepto", reading.payee)
        assertEquals("100000000002", reading.reference)
        assertEquals("4415", reading.accountHint)
        assertTrue(reading.usable)
    }

    @Test
    fun `reads a real PhonePe receipt, where the amount sits beside the payee`() {
        val reading = ReceiptReader.read(load("phonepe-payment"), rules)

        assertEquals("phonepe", reading.templateId)
        assertEquals(1_461_500L, reading.amountMinor)   // ₹14,615, on the right of the payee row
        assertEquals(Direction.DEBIT, reading.direction)
        assertEquals("Family Member", reading.payee)
        // The UTR, not PhonePe's own id: the UTR is what a bank would quote for the same payment.
        assertEquals("200000000001", reading.reference)
        assertEquals("4415", reading.accountHint)
    }

    @Test
    fun `reads a real Slice card spend, and flags the ambiguous rupee sign`() {
        val reading = ReceiptReader.read(load("slice-card-spend"), rules)

        assertEquals("slice", reading.templateId)
        assertEquals("Naresh Tea Shop", reading.payee)
        assertEquals("500000000001", reading.reference)
        assertEquals("1234", reading.accountHint)       // the card, not the savings account

        // The receipt says ₹40 but the recogniser returned '740': it read ₹ as a seven. The text
        // cannot settle it, so both readings are offered and the user picks.
        assertEquals(74_000L, reading.amountMinor)
        assertEquals(4_000L, reading.alternativeAmountMinor)
    }

    @Test
    fun `an amount whose currency sign was read correctly offers no alternative`() {
        // 'T679' — the sign became a letter, which is unambiguous once stripped.
        assertEquals(null, ReceiptReader.read(load("slice-payment"), rules).alternativeAmountMinor)
        // '170' with no sign at all and no leading seven: nothing to second-guess.
        assertEquals(null, ReceiptReader.read(load("gpay-payment"), rules).alternativeAmountMinor)
    }

    @Test
    fun `no receipt mistakes a reference number for the amount`() {
        listOf("slice-payment", "gpay-payment", "phonepe-payment", "slice-card-spend").forEach { name ->
            val reading = ReceiptReader.read(load(name), rules)
            val amount = reading.amountMinor ?: error("no amount in $name")
            // A reference number read as money lands in the crores; a real payment does not.
            assertTrue("$name read an implausible amount: $amount", amount < 10_00_000_00L)
        }
    }
}
