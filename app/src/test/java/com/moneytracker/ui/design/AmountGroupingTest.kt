package com.moneytracker.ui.design

import androidx.compose.ui.text.AnnotatedString
import org.junit.Assert.assertEquals
import org.junit.Test

class AmountGroupingTest {

    private val grouping = AmountGrouping()

    @Test
    fun groupsTheIndianWay() {
        assertEquals("₹0", grouping.display("0"))
        assertEquals("₹425", grouping.display("425"))
        assertEquals("₹6,400", grouping.display("6400"))
        assertEquals("₹42,000", grouping.display("42000"))
        assertEquals("₹1,00,000", grouping.display("100000"))
        assertEquals("₹12,34,567.5", grouping.display("1234567.5"))
        assertEquals("", grouping.display(""))
    }

    @Test
    fun leavesAnythingElseAsTyped() {
        assertEquals("₹1,200", grouping.display("1,200"))
        assertEquals("₹-50", grouping.display("-50"))
    }

    @Test
    fun cursorPositionsSurviveTheCommas() {
        val t = grouping.filter(AnnotatedString("100000"))
        assertEquals("₹1,00,000", t.text.text)
        val map = t.offsetMapping
        assertEquals(1, map.originalToTransformed(0))
        assertEquals(2, map.originalToTransformed(1))
        assertEquals(4, map.originalToTransformed(2))
        assertEquals(9, map.originalToTransformed(6))
        for (o in 0..6) assertEquals(o, map.transformedToOriginal(map.originalToTransformed(o)))
        assertEquals(0, map.transformedToOriginal(0))
        assertEquals(6, map.transformedToOriginal(9))
    }
}
