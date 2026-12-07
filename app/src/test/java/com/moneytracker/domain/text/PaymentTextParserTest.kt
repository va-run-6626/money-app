package com.moneytracker.domain.text

import com.moneytracker.domain.model.Direction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SmsParserTest {

    private val rules = PaymentTextParser.defaultRules()

    private fun parse(body: String, sender: String = "HDFCBK") =
        PaymentTextParser.parse(sender, body, rules)

    @Test
    fun `reads a UPI debit with payee and reference`() {
        val sms = "Rs.250.00 debited from a/c XX4521 on 07-12-26 to RAJU TEA STALL " +
            "UPI Ref 412345678901. Avl Bal Rs.14,230.55 -HDFC Bank"
        val parsed = parse(sms)
        assertNotNull(parsed)
        assertEquals(25_000L, parsed!!.amountMinor)
        assertEquals(Direction.DEBIT, parsed.direction)
        assertEquals("4521", parsed.accountHint)
        assertEquals("RAJU TEA STALL", parsed.counterparty)
        assertEquals("412345678901", parsed.upiRef)
        assertEquals(1_423_055L, parsed.availableBalanceMinor)
    }

    @Test
    fun `reads a salary credit`() {
        val sms = "INR 85,000.00 credited to A/c XX1234 on 01-12-26. Info: SALARY DEC. " +
            "Avl Bal INR 92,310.00"
        val parsed = parse(sms, "SBIINB")
        assertNotNull(parsed)
        assertEquals(8_500_000L, parsed!!.amountMinor)
        assertEquals(Direction.CREDIT, parsed.direction)
        assertEquals("1234", parsed.accountHint)
        assertEquals(9_231_000L, parsed.availableBalanceMinor)
    }

    @Test
    fun `reads a card spend where the verb comes first`() {
        val sms = "Spent Rs 1,249 on HDFC Bank Card x9087 at AMAZON on 06-12-26."
        val parsed = parse(sms)
        assertNotNull(parsed)
        assertEquals(124_900L, parsed!!.amountMinor)
        assertEquals(Direction.DEBIT, parsed.direction)
        assertEquals("AMAZON", parsed.counterparty)
    }

    @Test
    fun `lakh grouping and paise survive the trip`() {
        val parsed = parse("Rs.1,00,000.50 debited from a/c XX1111 to LANDLORD")
        assertEquals(10_000_050L, parsed!!.amountMinor)
    }

    @Test
    fun `a refund is a credit, not a debit`() {
        val sms = "Your refund of Rs.499 has been credited to a/c XX4521 on 05-12-26."
        val parsed = parse(sms)
        assertEquals(Direction.CREDIT, parsed!!.direction)
        assertEquals(49_900L, parsed.amountMinor)
    }

    @Test
    fun `an OTP is not a payment`() {
        val sms = "123456 is your OTP for login. Do not share it with anyone."
        assertNull(parse(sms))
        assertFalse(PaymentTextParser.looksFinancial(sms))
    }

    @Test
    fun `a promo with a price is not treated as a payment`() {
        val sms = "Flat Rs.500 off on your next order! Shop now."
        assertNull(parse(sms))
        assertFalse(PaymentTextParser.looksFinancial(sms))
    }

    @Test
    fun `a financial message no rule can read is still recognised as financial`() {
        // Deliberately odd shape: amount and verb present, but not in any rule's order.
        val sms = "Payment towards your bill: amount 2,500.00 was debited successfully."
        assertTrue(PaymentTextParser.looksFinancial(sms))
    }

    @Test
    fun `balance is not mistaken for the amount`() {
        val sms = "Rs.120 debited from a/c XX4521. Avl Bal Rs.9,880.00"
        val parsed = parse(sms)
        assertEquals(12_000L, parsed!!.amountMinor)
        assertEquals(988_000L, parsed.availableBalanceMinor)
    }

    @Test
    fun `missing pieces stay null instead of being guessed`() {
        val parsed = parse("Rs.75 debited")
        assertNotNull(parsed)
        assertEquals(7_500L, parsed!!.amountMinor)
        assertNull(parsed.upiRef)
        assertNull(parsed.accountHint)
        assertNull(parsed.availableBalanceMinor)
    }

    @Test
    fun `a sender specific rule beats the generic ones`() {
        val custom = ParseRule(
            id = 7,
            label = "My bank's odd format",
            sender = "MYBANK",
            priority = 1,
            regex = "AMT:(?<amount>[\\d,.]+);DR;REF:(?<ref>[0-9]+)",
        )
        val parsed = PaymentTextParser.parse("MYBANK", "AMT:340.00;DR;REF:998877665544", listOf(custom) + rules)
        assertEquals(34_000L, parsed!!.amountMinor)
        assertEquals("998877665544", parsed.upiRef)
        assertEquals(7L, parsed.ruleId)
        assertEquals(Direction.DEBIT, parsed.direction)
    }

    @Test
    fun `a rule for another sender is not applied`() {
        val other = ParseRule(id = 8, label = "other", sender = "OTHERBANK", priority = 1, regex = "X(?<amount>\\d+)")
        val parsed = PaymentTextParser.parse("MYBANK", "X500", listOf(other))
        assertNull(parsed)
    }

    @Test
    fun `a broken user regex is skipped rather than crashing capture`() {
        val broken = ParseRule(id = 9, label = "broken", sender = null, priority = 1, regex = "(?<amount>[0-9")
        val parsed = PaymentTextParser.parse("HDFCBK", "Rs.250 debited from a/c XX1", listOf(broken) + rules)
        assertEquals(25_000L, parsed!!.amountMinor)
    }
}
