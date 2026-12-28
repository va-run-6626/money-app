package com.moneytracker.domain.nudge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VisitLogTest {

    private val app = "pay.app"
    private val t0 = 1_765_000_000_000L

    private fun at(seconds: Int) = t0 + seconds * 1_000L
    private fun open(s: Int, screen: String, pkg: String = app) = ScreenStep(pkg, screen, true, at(s))
    private fun close(s: Int, screen: String, pkg: String = app) = ScreenStep(pkg, screen, false, at(s))

    /** The shape of a real UPI payment, as Android logged it: 43 seconds, no screen up for 8. */
    private val payment = listOf(
        open(0, "main"), close(1, "main"),
        open(1, "pin"), close(4, "pin"),
        open(4, "main"), close(10, "main"),
        open(10, "status"), close(14, "status"),
        open(14, "main"), close(19, "main"),
        open(31, "main"), close(35, "main"),
        open(35, "upi pin"), close(37, "upi pin"),
        open(37, "main"), close(37, "main"),
        open(37, "status"), close(43, "status"),
    )

    private fun ask(steps: List<ScreenStep>, now: Long) =
        NudgeRules.decide(VisitLog.of(steps, now).finished, emptyList(), null, now, NudgeRules.FAST_SETTLE_MS)

    @Test
    fun `a payment made of short screens is one visit, and is asked about`() {
        val visit = AppVisit(app, at(0), at(43))
        assertEquals(listOf(visit), VisitLog.of(payment, at(80)).finished)
        assertEquals(visit, ask(payment, at(73)))
    }

    @Test
    fun `the wait runs from the last screen closing, not the first`() {
        assertNull(ask(payment, at(72)))
    }

    @Test
    fun `nothing is asked while a later screen is still open`() {
        val steps = listOf(open(0, "main"), close(10, "main"), open(12, "pin"))
        val log = VisitLog.of(steps, at(60))
        assertEquals(emptyList<AppVisit>(), log.finished)
        assertEquals(listOf(AppVisit(app, at(0), at(60))), log.open)
        assertNull(ask(steps, at(60)))
    }

    @Test
    fun `overlapping screens end when the last one closes`() {
        val steps = listOf(open(0, "main"), open(3, "pin"), close(4, "main"), close(20, "pin"))
        assertEquals(listOf(AppVisit(app, at(0), at(20))), VisitLog.of(steps, at(60)).finished)
    }

    @Test
    fun `a longer time away starts a new visit`() {
        val steps = listOf(open(0, "main"), close(5, "main"), open(21, "main"), close(26, "main"))
        assertEquals(2, VisitLog.of(steps, at(90)).finished.size)
        assertNull(ask(steps, at(90)))
    }

    @Test
    fun `one glance is still only a glance`() {
        assertNull(ask(listOf(open(0, "main"), close(1, "main")), at(60)))
    }

    @Test
    fun `two apps are never joined`() {
        val steps = listOf(open(0, "main"), close(5, "main"), open(6, "main", "other"), close(11, "main", "other"))
        assertEquals(2, VisitLog.of(steps, at(60)).finished.size)
        assertNull(ask(steps, at(60)))
    }

    @Test
    fun `a visit old enough to ask about can no longer be continued`() {
        assertTrue(VisitLog.JOIN_GAP_MS < NudgeRules.FAST_SETTLE_MS)
    }

    // --- where the next check starts reading --------------------------------------------------

    private fun mark(steps: List<ScreenStep>, now: Long, asked: AppVisit? = null, retry: Boolean = false) =
        NudgeRules.watermark(VisitLog.of(steps, now), asked, now, NudgeRules.FAST_SETTLE_MS, at(-5), retry)

    @Test
    fun `a check during a payment does not lose how it began`() {
        assertEquals(at(0), mark(listOf(open(0, "main")), at(40)))
        assertEquals(at(0), mark(payment.takeWhile { it.at < at(31) }, at(25)))
    }

    @Test
    fun `an app never seen to close is given up on`() {
        val now = at(0) + NudgeRules.MAX_OPEN_MS + 1
        assertEquals(now, mark(listOf(open(0, "main")), now))
    }

    @Test
    fun `a visit asked about is never read again, whatever else is open`() {
        val steps = listOf(open(0, "main", "other")) + listOf(open(5, "main"), close(20, "main"))
        val asked = AppVisit(app, at(5), at(20))
        assertEquals(asked.endedAt + 1, mark(steps, at(60), asked))
    }

    @Test
    fun `a waiting retry keeps the reading where it was wound back to`() {
        assertEquals(at(-5), mark(emptyList(), at(60), retry = true))
    }
}
