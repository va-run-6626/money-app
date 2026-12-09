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
    fun `neither receipt mistakes a reference number for the amount`() {
        listOf("slice-payment", "gpay-payment").forEach { name ->
            val reading = ReceiptReader.read(load(name), rules)
            val amount = reading.amountMinor ?: error("no amount in $name")
            assertTrue("$name read an implausible amount: $amount", amount < 10_000_00L)
        }
    }
}
