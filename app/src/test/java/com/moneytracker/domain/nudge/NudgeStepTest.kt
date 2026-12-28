package com.moneytracker.domain.nudge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Plays an evening through the checks, in the order the phone would make them. */
class NudgeStepTest {

    private val t0 = 1_765_000_000_000L
    private fun at(seconds: Int) = t0 + seconds * 1_000L

    private inner class Evening(val settleMs: Long = NudgeRules.FAST_SETTLE_MS) {
        val steps = mutableListOf<ScreenStep>()
        val ledger = mutableListOf<Long>()
        var state = NudgeState(since = at(-60))
        var nextLookAt: Long? = null

        fun opens(s: Int, screen: String = "main", app: String = "pay") = steps.add(ScreenStep(app, screen, true, at(s)))
        fun closes(s: Int, screen: String = "main", app: String = "pay") = steps.add(ScreenStep(app, screen, false, at(s)))
        fun visit(from: Int, to: Int, app: String = "pay") { opens(from, app = app); closes(to, app = app) }

        /** One check at [s], reading only what the phone would have logged, and could still see. */
        fun check(s: Int): AppVisit? {
            val now = at(s)
            val seen = steps.filter { it.at in (state.since - NudgeStep.CONTEXT_MS)..now }.sortedBy { it.at }
            val outcome = NudgeStep.check(state, VisitLog.of(seen, now), ledger.filter { it <= now }, now, settleMs)
            state = outcome.state
            nextLookAt = outcome.nextLookAt
            return outcome.ask
        }

        fun notYet(s: Int, visit: AppVisit) {
            state = NudgeStep.notYet(state, visit.startedAt, visit.endedAt, at(s))
        }

        /** Checks every five seconds, as the watcher does, and says when it asked about what. */
        fun watch(from: Int, to: Int): List<Pair<Int, AppVisit>> =
            (from..to step 5).mapNotNull { s -> check(s)?.let { s to it } }
    }

    private fun visit(from: Int, to: Int, app: String = "pay") = AppVisit(app, at(from), at(to))

    // --- a check while the app is open -------------------------------------------------------

    @Test
    fun `a check while the app is open does not lose the visit`() {
        val e = Evening()
        e.opens(0)
        assertNull(e.check(20))
        assertEquals(at(0), e.state.since)
        e.closes(40)
        assertNull(e.check(60))
        assertEquals(visit(0, 40), e.check(70))
    }

    @Test
    fun `a PIN page open for minutes is not leaving the app`() {
        val e = Evening()
        e.visit(0, 10)
        e.opens(10, "pin")
        assertEquals(emptyList<Any>(), e.watch(15, 180))
        e.closes(185, "pin")
        assertEquals(listOf(215 to visit(0, 185)), e.watch(185, 400))
    }

    @Test
    fun `many short screens are asked about once, half a minute after the last`() {
        val e = Evening()
        listOf(0 to 1, 1 to 4, 4 to 10, 10 to 14, 14 to 19, 31 to 35, 35 to 37, 37 to 43)
            .forEachIndexed { i, (from, to) -> e.opens(from, "screen$i"); e.closes(to, "screen$i") }
        assertEquals(listOf(75 to visit(0, 43)), e.watch(0, 900))
    }

    @Test
    fun `an app never seen to close is given up on, and does not repeat other nudges`() {
        val e = Evening()
        e.opens(0, app = "crashed")
        e.visit(100, 120)
        assertEquals(listOf(150 to visit(100, 120)), e.watch(0, 3_600))
        assertEquals(at(3_600), e.state.since)
    }

    // --- "Not yet" ---------------------------------------------------------------------------

    @Test
    fun `not yet asks about the same visit again ninety seconds later, once`() {
        val e = Evening()
        e.visit(0, 100)
        val asked = e.watch(100, 135).single().second
        e.notYet(140, asked)
        assertEquals(listOf(230 to visit(0, 100)), e.watch(145, 1_800))
    }

    @Test
    fun `not yet books its own return`() {
        val e = Evening()
        e.visit(0, 100)
        e.notYet(140, e.check(130)!!)
        assertNull(e.check(145))
        assertEquals(at(230), e.nextLookAt)
    }

    @Test
    fun `not yet, then logged by hand, is not asked again`() {
        val e = Evening()
        e.visit(0, 100)
        e.notYet(140, e.check(130)!!)
        e.ledger += at(200)
        assertEquals(emptyList<Any>(), e.watch(145, 1_800))
    }

    @Test
    fun `not yet on the first of two nudges does not bring back the second`() {
        val e = Evening()
        e.visit(0, 20)
        val first = e.check(50)!!
        e.visit(300, 320)
        assertEquals(visit(300, 320), e.check(350))
        e.notYet(360, first)
        assertEquals(listOf(450 to visit(0, 20)), e.watch(365, 3_000))
    }

    // --- logging late ------------------------------------------------------------------------

    @Test
    fun `a payment logged more than three minutes after leaving is not asked about`() {
        // The phone slept, so the first check came long after the payment was logged.
        for (loggedAfter in listOf(181, 600, 3_000)) {
            val e = Evening()
            e.visit(0, 20)
            e.ledger += at(20 + loggedAfter)
            assertNull("logged ${loggedAfter}s after", e.check(20 + loggedAfter + 5))
        }
    }

    @Test
    fun `logging one of two payments still asks about the other`() {
        val e = Evening()
        e.visit(0, 20)
        e.visit(300, 320)
        e.ledger += at(400)
        assertEquals(visit(0, 20), e.check(420))
        assertEquals(emptyList<Any>(), e.watch(425, 3_000))
    }

    @Test
    fun `logging both asks about neither`() {
        val e = Evening()
        e.visit(0, 20)
        e.visit(300, 320)
        e.ledger += listOf(at(400), at(410))
        assertEquals(emptyList<Any>(), e.watch(420, 3_000))
    }

    // --- a second payment soon after a nudge -------------------------------------------------

    @Test
    fun `a second payment minutes after a nudge is asked about on time`() {
        val e = Evening()
        e.visit(0, 20)
        e.visit(300, 320)
        assertEquals(listOf(50 to visit(0, 20), 350 to visit(300, 320)), e.watch(0, 3_000))
    }

    @Test
    fun `answering the first nudge does not count for the second payment`() {
        val e = Evening()
        e.visit(0, 20)
        assertEquals(visit(0, 20), e.check(50))
        e.ledger += at(20) // One tap logs it at the moment you left the app.
        e.visit(60, 80)
        assertEquals(listOf(170 to visit(60, 80)), e.watch(55, 3_000))
    }

    @Test
    fun `two nudges are kept apart, and the one held back still comes`() {
        val e = Evening()
        e.visit(0, 20)
        e.visit(40, 60)
        assertEquals(visit(0, 20), e.check(50))
        assertNull(e.check(95))
        assertEquals(at(170), e.nextLookAt)
        assertEquals(visit(40, 60), e.check(170))
    }

    @Test
    fun `two payments found together are both asked about`() {
        val e = Evening()
        e.visit(0, 20)
        e.visit(300, 320, "other")
        assertEquals(listOf(600 to visit(300, 320, "other"), 720 to visit(0, 20)), e.watch(600, 3_000))
    }

    @Test
    fun `without the watcher the wait is still four minutes`() {
        val e = Evening(NudgeRules.SETTLE_MS)
        e.visit(0, 20)
        assertNull(e.check(200))
        assertEquals(at(260), e.nextLookAt)
        assertEquals(visit(0, 20), e.check(260))
    }

    @Test
    fun `the retry fits inside the quiet period it uses`() {
        assertTrue(NudgeStep.RETRY_MS <= NudgeRules.QUIET_PERIOD_MS)
    }
}
