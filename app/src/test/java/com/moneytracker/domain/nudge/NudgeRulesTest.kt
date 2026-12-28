package com.moneytracker.domain.nudge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NudgeRulesTest {

    private val now = 1_765_000_000_000L

    private fun visit(
        pkg: String = "com.google.android.apps.nbu.paisa.user",
        // Far enough back to be settled, so each test exercises its own rule and not this one.
        endedAgo: Long = 5 * 60_000,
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
        // Both have settled; this test is about which one wins, not about the settle window.
        val newer = visit(pkg = "indwin.c3.shareapp", endedAgo = 6 * 60_000)
        assertEquals(newer, NudgeRules.decide(listOf(older, newer), emptyList(), null, now))
    }

    @Test
    fun `several visits all covered by recorded payments stay quiet`() {
        val a = visit(endedAgo = 5 * 60_000)
        val b = visit(pkg = "com.phonepe.app", endedAgo = 50 * 60_000)
        val recorded = listOf(a.endedAt + 60_000, b.endedAt - 120_000)
        assertNull(NudgeRules.decide(listOf(a, b), recorded, null, now))
    }

    @Test
    fun `a visit is left to settle before anyone is asked about it`() {
        val justNow = visit(endedAgo = 90_000)
        assertNull(
            "asking while they are still at the counter trains them to swipe it away",
            NudgeRules.decide(listOf(justNow), emptyList(), null, now),
        )
    }

    @Test
    fun `four minutes after leaving the app is the moment to ask`() {
        val settled = visit(endedAgo = NudgeRules.SETTLE_MS)
        assertEquals(settled, NudgeRules.decide(listOf(settled), emptyList(), null, now))
    }

    @Test
    fun `an unsettled visit does not hide a settled one`() {
        val settled = visit(endedAgo = 6 * 60_000)
        val tooRecent = visit(pkg = "com.phonepe.app", endedAgo = 30_000)
        assertEquals(settled, NudgeRules.decide(listOf(settled, tooRecent), emptyList(), null, now))
    }

    @Test
    fun `with the watcher running, thirty seconds is enough to ask`() {
        val justPaid = visit(endedAgo = 35_000)
        // The four-minute rule would still be waiting.
        assertNull(NudgeRules.decide(listOf(justPaid), emptyList(), null, now))
        assertEquals(
            justPaid,
            NudgeRules.decide(listOf(justPaid), emptyList(), null, now, NudgeRules.FAST_SETTLE_MS),
        )
    }

    @Test
    fun `a visit inside the fast settle window still waits`() {
        val tooFresh = visit(endedAgo = 20_000)
        assertNull(
            NudgeRules.decide(listOf(tooFresh), emptyList(), null, now, NudgeRules.FAST_SETTLE_MS),
        )
    }

    @Test
    fun `a payment logged a few minutes earlier no longer silences the next one`() {
        // The window used to be half an hour, so one entry by hand hid every payment after it.
        val v = visit()
        val loggedEarlier = listOf(v.endedAt - 5 * 60_000)
        assertEquals(v, NudgeRules.decide(listOf(v), loggedEarlier, null, now))
    }

    @Test
    fun `a payment logged right beside the visit still covers it`() {
        val v = visit()
        val loggedThen = listOf(v.endedAt - 60_000)
        assertNull(NudgeRules.decide(listOf(v), loggedThen, null, now))
    }
}
