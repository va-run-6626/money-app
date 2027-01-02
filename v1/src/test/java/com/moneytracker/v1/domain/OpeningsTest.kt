package com.moneytracker.v1.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class OpeningsTest {
    private val none = emptyList<String>()
    private fun openings() = Openings(setOf("pay", "slice"), "money")

    @Test fun `asks once, eight seconds after a payment app is opened`() = with(openings()) {
        front("home", 0); front("pay", 1_000); front("pay", 5_000)
        assertEquals(none, due(8_999))
        assertEquals(listOf("pay"), due(9_000))
        assertEquals(none, due(60_000))
    }

    @Test fun `still asks when the app was left before the eight seconds`() = with(openings()) {
        front("pay", 0); front("home", 3_000)
        assertEquals(listOf("pay"), due(8_000))
    }

    @Test fun `a short trip away is the same visit, a longer one is not`() = with(openings()) {
        front("pay", 0); due(8_000)
        front("messages", 20_000); front("pay", 30_000)
        assertEquals(none, due(40_000))
        front(null, 50_000); front("pay", 110_000)
        assertEquals(listOf("pay"), due(118_000))
    }

    @Test fun `other apps are ignored, and two payment apps are both asked about`() = with(openings()) {
        front("chat", 0); front("pay", 1_000); front("slice", 2_000)
        assertEquals(listOf("pay", "slice"), due(20_000))
    }

    @Test fun `stays quiet when this app is already open`() = with(openings()) {
        front("pay", 0); front("money", 5_000)
        assertEquals(none, due(8_000))
        front("home", 9_000)
        assertEquals(none, due(9_000))
    }
}
