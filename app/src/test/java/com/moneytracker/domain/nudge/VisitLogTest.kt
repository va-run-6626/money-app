package com.moneytracker.domain.nudge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
    fun `a visit is clear only once something else is seen after it`() {
        val steps = listOf(open(0, "main"), close(20, "main"))
        fun clear(vararg elsewhere: Int) =
            VisitLog.of(steps, at(60), elsewhere.map { at(it) }).finished.single().clear
        assertFalse(clear())
        assertFalse(clear(-5))
        assertTrue(clear(20))
        assertTrue(clear(-5, 24))
    }

    @Test
    fun `the home screen opening a moment before the app closes still means they left`() {
        // How Android logs going home: the next app opens, and only then does this one close.
        val steps = listOf(open(0, "main"), close(9, "main"), open(9, "receipt"), close(15, "receipt"))
        fun visit(vararg elsewhere: Long) =
            VisitLog.of(steps, at(60), elsewhere.toList()).finished.single()
        val home = visit(at(15) - 40)
        assertTrue(home.clear)
        assertEquals(NudgeRules.QUICK_SETTLE_MS, NudgeRules.waitFor(home, NudgeRules.FAST_SETTLE_MS))
        // The app's own screens opening are not somewhere else.
        assertFalse(visit(at(0), at(9)).clear)
    }

    @Test
    fun `the phone need not stay awake past the quick wait`() {
        val steps = listOf(open(0, "main"), close(20, "main"))
        fun underWay(s: Int) = VisitLog.of(steps, at(s), listOf(at(20))).isUnderWay(at(s), NudgeRules.FAST_SETTLE_MS)
        assertTrue(underWay(25))
        assertFalse(underWay(26))
    }

    @Test
    fun `the phone is kept awake from the app opening until the nudge is due, and no longer`() {
        fun underWay(s: Int) = VisitLog.of(payment.filter { it.at <= at(s) }, at(s))
            .isUnderWay(at(s), NudgeRules.FAST_SETTLE_MS)
        assertTrue(underWay(0))
        assertTrue(underWay(25))
        assertTrue(underWay(72))
        assertFalse(underWay(73))
        assertFalse(VisitLog.of(listOf(open(0, "main"), close(2, "main")), at(5)).isUnderWay(at(5), 30_000))
        assertFalse(VisitLog.of(listOf(open(0, "main")), at(601)).isUnderWay(at(601), 30_000))
    }
}
