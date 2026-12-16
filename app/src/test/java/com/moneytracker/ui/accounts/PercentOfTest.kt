package com.moneytracker.ui.accounts

import org.junit.Assert.assertEquals
import org.junit.Test

class PercentOfTest {

    @Test
    fun `a balance that exists never reads as nothing`() {
        // 2,000 of 2,50,000 is 0.8%, which integer division floors to zero. A card carrying a
        // balance reported as "0% used" is the kind of wrong that is believed.
        assertEquals("under 1%", percentOf(200_000L, 25_000_000L))
    }

    @Test
    fun `nothing owed really is zero`() {
        assertEquals("0%", percentOf(0L, 25_000_000L))
    }

    @Test
    fun `ordinary shares round down as before`() {
        assertEquals("40%", percentOf(40L, 100L))
        assertEquals("1%", percentOf(1L, 100L))
    }

    @Test
    fun `no limit means no claim`() {
        assertEquals("", percentOf(500L, 0L))
    }
}
