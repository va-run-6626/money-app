package com.moneytracker.domain.nudge

import org.junit.Assert.assertEquals
import org.junit.Test

class NudgeAmountsTest {

    private val min = 60_000L

    @Test
    fun `amounts paid right after the app come first`() {
        val left = listOf(1_000 * min, 2_000 * min)
        val spending = listOf(
            1_000 * min + 4 * min to 40_00L,
            2_000 * min + 10 * min to 40_00L,
            2_000 * min + 30 * min to 170_00L,
            // Not near a visit, but the most common amount overall.
            500 * min to 250_00L,
            600 * min to 250_00L,
            700 * min to 250_00L,
        )
        assertEquals(listOf(40_00L, 170_00L), NudgeAmounts.usual(left, spending))
    }

    @Test
    fun `a payment more than ninety minutes later does not count as made with the app`() {
        val left = listOf(1_000 * min)
        val spending = listOf(1_000 * min + 91 * min to 99_00L, 10 * min to 20_00L, 20 * min to 20_00L)
        assertEquals(listOf(20_00L, 99_00L), NudgeAmounts.usual(left, spending))
    }

    @Test
    fun `with no history there is nothing to offer`() {
        assertEquals(emptyList<Long>(), NudgeAmounts.usual(listOf(5L), emptyList()))
    }

    @Test
    fun `the same amount is never offered twice`() {
        val left = listOf(0L)
        val spending = listOf(min to 50_00L, 2 * min to 50_00L)
        assertEquals(listOf(50_00L), NudgeAmounts.usual(left, spending))
    }

    @Test
    fun `remembered visits keep the newest thirty`() {
        val stored = (1L..30L).joinToString(",")
        val next = NudgeAmounts.parse(NudgeAmounts.remember(stored, listOf(31L, 5L)))
        assertEquals(30, next.size)
        assertEquals(2L, next.first())
        assertEquals(31L, next.last())
    }
}
