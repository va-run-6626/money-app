package com.moneytracker.domain.sms

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SenderMatchTest {

    @Test
    fun `operator prefixes and suffixes are stripped`() {
        assertEquals("HDFCBK", SenderMatch.core("VM-HDFCBK"))
        assertEquals("SBIINB", SenderMatch.core("AD-SBIINB"))
        assertEquals("ICICIB", SenderMatch.core("JD-ICICIB-S"))
        assertEquals("HDFCBK", SenderMatch.core("hdfcbk"))
    }

    @Test
    fun `a linked bank id matches however the operator dresses it up`() {
        assertTrue(SenderMatch.matches("HDFCBK", "VM-HDFCBK"))
        assertTrue(SenderMatch.matches("HDFCBK", "AD-HDFCBK-S"))
        assertTrue(SenderMatch.matches("VM-HDFCBK", "HDFCBK"))
        assertTrue(SenderMatch.matches("hdfcbk", "VM-HDFCBK"))
    }

    @Test
    fun `different banks never match`() {
        assertFalse(SenderMatch.matches("HDFCBK", "VM-SBIINB"))
        assertFalse(SenderMatch.matches("SBIINB", "AD-ICICIB"))
    }
}
