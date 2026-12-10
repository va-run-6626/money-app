package com.moneytracker.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A rule somebody set for themselves. The app's only job is to honour it exactly — not to
 * round it, soften it, or decide it knows better.
 */
class AccountAlertTest {

    @Test
    fun `no rule means no nagging, whatever the balance does`() {
        assertFalse(AccountAlert.tripped(9_99_999_00, alertAtMinor = null, whenAbove = true))
        assertFalse(AccountAlert.tripped(0, alertAtMinor = null, whenAbove = false))
    }

    @Test
    fun `a card tells you once you are past your own line`() {
        val line = 3_500_00L
        assertFalse(AccountAlert.tripped(3_499_00, line, whenAbove = true))
        assertTrue("on the line counts as reaching it", AccountAlert.tripped(line, line, whenAbove = true))
        assertTrue(AccountAlert.tripped(20_225_00, line, whenAbove = true))
    }

    @Test
    fun `an account you spend from tells you once it drops below`() {
        val line = 500_00L
        assertFalse(AccountAlert.tripped(501_00, line, whenAbove = false))
        assertTrue(AccountAlert.tripped(line, line, whenAbove = false))
        assertTrue(AccountAlert.tripped(120_00, line, whenAbove = false))
    }

    @Test
    fun `the distance is how far the wrong side of the line you are`() {
        assertEquals(16_725_00, AccountAlert.distance(20_225_00, 3_500_00, whenAbove = true))
        assertEquals(380_00, AccountAlert.distance(120_00, 500_00, whenAbove = false))
    }

    @Test
    fun `a line of zero is a real line, not a missing one`() {
        assertTrue("overdrawn", AccountAlert.tripped(-50_00, 0, whenAbove = false))
        assertTrue("any balance at all", AccountAlert.tripped(1_00, 0, whenAbove = true))
    }
}
