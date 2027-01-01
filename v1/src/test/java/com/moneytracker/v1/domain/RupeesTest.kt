package com.moneytracker.v1.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class RupeesTest {
    @Test fun `groups the Indian way`() {
        assertEquals("\u20B90", Rupees.show(0))
        assertEquals("\u20B9999", Rupees.show(99_900))
        assertEquals("\u20B91,000", Rupees.show(1_000_00))
        assertEquals("\u20B91,00,000", Rupees.show(1_00_000_00))
        assertEquals("\u20B912,34,56,789.05", Rupees.show(12_34_56_789_05))
        assertEquals("\u2212\u20B9250.50", Rupees.show(-250_50))
        assertEquals("+\u20B95", Rupees.signed(500))
    }

    @Test fun `reads what was typed`() {
        assertEquals(0, Rupees.read(""))
        assertEquals(0, Rupees.read("."))
        assertEquals(50, Rupees.read(".5"))
        assertEquals(1_234_50, Rupees.read("1234.5"))
        assertEquals(1_00_000_00, Rupees.read("\u20B91,00,000"))
    }

    @Test fun `cleans as it is typed`() {
        assertEquals("12.34", Rupees.clean("12.3.45"))
        assertEquals("12.", Rupees.clean("12."))
        assertEquals("170", Rupees.clean("-170 rs"))
        assertEquals("123456789", Rupees.clean("12345678901"))
    }

    @Test fun `a field gives back the same amount`() {
        for (paise in listOf(0L, 5L, 50L, 100L, 1_234_50L, 1_00_000_01L)) {
            assertEquals(paise, Rupees.read(Rupees.forField(paise)))
        }
    }
}
