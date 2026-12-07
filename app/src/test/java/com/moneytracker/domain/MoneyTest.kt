package com.moneytracker.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MoneyTest {

    @Test
    fun `formats whole rupees without paise`() {
        assertEquals("₹250", Money.format(25_000))
        assertEquals("₹0", Money.format(0))
    }

    @Test
    fun `shows paise only when present`() {
        assertEquals("₹250.75", Money.format(25_075))
        assertEquals("₹250.05", Money.format(25_005))
        assertEquals("₹250.00", Money.format(25_000, forcePaise = true))
    }

    @Test
    fun `groups in the Indian style`() {
        assertEquals("₹999", Money.format(99_900))
        assertEquals("₹1,000", Money.format(100_000))
        assertEquals("₹99,999", Money.format(9_999_900))
        assertEquals("₹1,00,000", Money.format(10_000_000))
        assertEquals("₹12,34,567", Money.format(123_456_700))
        assertEquals("₹1,23,45,678", Money.format(1_234_567_800))
    }

    @Test
    fun `negative amounts keep the sign ahead of the symbol`() {
        assertEquals("-₹1,00,000", Money.format(-10_000_000))
        assertEquals("-₹45.50", Money.format(-4_550))
    }

    @Test
    fun `signed formatting marks overspend`() {
        assertEquals("+₹500", Money.formatSigned(50_000))
        assertEquals("-₹500", Money.formatSigned(-50_000))
        assertEquals("₹0", Money.formatSigned(0))
    }

    @Test
    fun `parses the shapes banks and humans actually write`() {
        assertEquals(25_000L, Money.parse("250"))
        assertEquals(25_000L, Money.parse("250.00"))
        assertEquals(25_075L, Money.parse("250.75"))
        assertEquals(25_070L, Money.parse("250.7"))
        assertEquals(123_456_700L, Money.parse("12,34,567"))
        assertEquals(123_456_700L, Money.parse("1234567"))
        assertEquals(25_000L, Money.parse("₹250"))
        assertEquals(25_000L, Money.parse("Rs.250"))
        assertEquals(25_000L, Money.parse("Rs 250"))
        assertEquals(25_000L, Money.parse("INR 250"))
        assertEquals(50L, Money.parse("0.50"))
        assertEquals(5L, Money.parse(".05"))
    }

    @Test
    fun `rounds a third decimal half up`() {
        assertEquals(25_076L, Money.parse("250.755"))
        assertEquals(25_075L, Money.parse("250.754"))
    }

    @Test
    fun `refuses junk instead of guessing`() {
        assertNull(Money.parse(null))
        assertNull(Money.parse(""))
        assertNull(Money.parse("   "))
        assertNull(Money.parse("abc"))
        assertNull(Money.parse("12a3"))
        assertNull(Money.parse("₹"))
    }

    @Test
    fun `round trips through parse and format`() {
        listOf(0L, 1L, 99L, 100L, 25_075L, 10_000_000L, 1_234_567_800L).forEach { minor ->
            assertEquals(minor, Money.parse(Money.format(minor, withSymbol = false, forcePaise = true)))
        }
    }
}
