package com.moneytracker.domain.nudge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NudgeRulesTest {

    private val now = 1_765_000_000_000L

    private fun visit(
        pkg: String = "com.google.android.apps.nbu.paisa.user",
        endedAgo: Long = 60_000,
        length: Long = 45_000,
    ) = AppVisit(pkg, now - endedAgo - length, now - endedAgo)

    @Test
    fun `a real visit with nothing recorded is worth asking about`() {
        val v = visit()
        assertEquals(v, NudgeRules.decide(listOf(v), emptyList(), null, now))
    }

    @Test
    fun `a glance at the app is not a payment`() {
        val glance = visit(length = 3_000)
        assertNull(NudgeRules.decide(listOf(glance), emptyList(), null, now))
    }

    @Test
    fun `nothing is asked when a payment is already recorded around that time`() {
        val v = visit()
        // The user typed it in at the till, a minute before leaving the app.
        assertNull(NudgeRules.decide(listOf(v), listOf(v.endedAt - 60_000), null, now))
    }

    @Test
    fun `a payment recorded well outside the window does not silence the nudge`() {
        val v = visit()
        val longAgo = v.endedAt - NudgeRules.COVERED_WINDOW_MS - 1
        assertEquals(v, NudgeRules.decide(listOf(v), listOf(longAgo), null, now))
    }

    @Test
    fun `the user is not asked twice in quick succession`() {
        val v = visit()
        assertNull(NudgeRules.decide(listOf(v), emptyList(), now - 60_000, now))
        assertEquals(v, NudgeRules.decide(listOf(v), emptyList(), now - NudgeRules.QUIET_PERIOD_MS, now))
    }

    @Test
    fun `an old visit is left alone`() {
        val stale = visit(endedAgo = NudgeRules.STALE_AFTER_MS + 1)
        assertNull(NudgeRules.decide(listOf(stale), emptyList(), null, now))
    }

    @Test
    fun `the most recent qualifying visit is the one asked about`() {
        val older = visit(pkg = "com.phonepe.app", endedAgo = 40 * 60_000)
        val newer = visit(pkg = "indwin.c3.shareapp", endedAgo = 2 * 60_000)
        assertEquals(newer, NudgeRules.decide(listOf(older, newer), emptyList(), null, now))
    }

    @Test
    fun `several visits all covered by recorded payments stay quiet`() {
        val a = visit(endedAgo = 5 * 60_000)
        val b = visit(pkg = "com.phonepe.app", endedAgo = 50 * 60_000)
        val recorded = listOf(a.endedAt + 60_000, b.endedAt - 120_000)
        assertNull(NudgeRules.decide(listOf(a, b), recorded, null, now))
    }
}
