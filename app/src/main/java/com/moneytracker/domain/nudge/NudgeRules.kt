package com.moneytracker.domain.nudge

/**
 * A visit to a payment app, as Android's usage statistics report it.
 *
 * @param clear the user is known to have gone: something else came to the front after the app, or
 *   the screen went off. Without that the app has only lost the front to something Android does not
 *   log, the notification shade say, and is as likely as not still in use.
 */
data class AppVisit(
    val packageName: String,
    val startedAt: Long,
    val endedAt: Long,
    val clear: Boolean = false,
) {
    val lengthMs: Long get() = endedAt - startedAt
}

/**
 * Decides whether opening a payment app is worth asking about.
 *
 * Nothing here can see an amount — Android gives no such thing — so the only question is whether a
 * prompt would be useful or merely irritating. A nudge that fires when nothing was paid trains the
 * user to swipe it away, which is worse than no nudge at all, so the rules are deliberately shy:
 * a real visit, nothing already recorded around it, and never twice in quick succession.
 */
object NudgeRules {

    /** Opening an app and closing it again is not a payment. */
    const val MIN_VISIT_MS: Long = 8_000

    /**
     * How long to let a visit settle before asking about it. Four minutes is long enough that
     * the payment is finished and you have put the phone down, and short enough that you still
     * remember what it was for.
     *
     * It is a rule rather than a side effect of the schedule. The nudge used to arrive up to
     * fifteen minutes late only because that is WorkManager's shortest period, which is a
     * scheduler limit and was never a decision about what is useful.
     */
    const val SETTLE_MS: Long = 4 * 60 * 1000

    /**
     * The settle window when the watcher is running: thirty seconds. With a service looking every
     * few seconds there is no scheduler delay to hide behind, so this is the whole of the wait,
     * and it is set where a nudge still feels like part of the payment rather than a memory test.
     *
     * It is short enough that the payment may not have finished clearing, which is why the nudge
     * offers "Not yet" as well as an amount.
     */
    const val FAST_SETTLE_MS: Long = 30_000

    /**
     * The wait when the watcher is running and the user has clearly left the app. Short enough
     * that the nudge comes while the payment is still in hand.
     *
     * Too short to be sure they will not be back: people leave a payment half way to work out a
     * sum, and return. So a nudge this quick can be wrong, and [NudgeStep.check] takes it away
     * again when the app is reopened.
     */
    const val QUICK_SETTLE_MS: Long = 6_000

    /** How long to wait before asking about [visit], when the wait is otherwise [settleMs]. */
    fun waitFor(visit: AppVisit, settleMs: Long): Long =
        if (visit.clear && settleMs <= FAST_SETTLE_MS) minOf(settleMs, QUICK_SETTLE_MS) else settleMs

    /**
     * A payment logged before the visit it was for, at the till say, belongs to it when it is this
     * close to the visit's end. One logged afterwards belongs to it however late it is logged:
     * see [covered].
     */
    const val COVERED_WINDOW_MS: Long = 3 * 60 * 1000

    /**
     * Leave this long between two nudges. It holds the second one back; it does not drop it.
     *
     * It was ten minutes, and a payment made inside them was never asked about at all. Every visit
     * is now asked about once, so this only has to keep two nudges from landing together.
     */
    const val QUIET_PERIOD_MS: Long = 2 * 60 * 1000

    /** A visit older than this is history; asking about it now would be noise. */
    const val STALE_AFTER_MS: Long = 2 * 60 * 60 * 1000

    /**
     * How long an app that has not been seen to close is believed to be open. Android does not
     * always log the close (a crash, a restart), and without a limit one lost event would hold
     * every later check in the past.
     */
    const val MAX_OPEN_MS: Long = 10 * 60 * 1000

    /**
     * @param visits finished visits to watched payment apps
     * @param recordedAt when transactions already in the ledger happened
     * @param lastNudgeAt when the user was last asked, if ever
     * @return the visit worth asking about, or null to stay quiet
     */
    fun decide(
        visits: List<AppVisit>,
        recordedAt: List<Long>,
        lastNudgeAt: Long?,
        now: Long,
        settleMs: Long = SETTLE_MS,
    ): AppVisit? {
        if (lastNudgeAt != null && now - lastNudgeAt < QUIET_PERIOD_MS) return null
        return worthAsking(visits, recordedAt, now, settleMs).maxByOrNull { it.endedAt }
    }

    /** Every visit that was long enough, has settled, is not history, and is not in the ledger. */
    fun worthAsking(visits: List<AppVisit>, recordedAt: List<Long>, now: Long, settleMs: Long): List<AppVisit> {
        val covered = covered(visits, recordedAt)
        return visits
            .filter { it.lengthMs >= MIN_VISIT_MS }
            .filter { now - it.endedAt >= waitFor(it, settleMs) }
            .filter { now - it.endedAt <= STALE_AFTER_MS }
            .filterNot { it in covered }
    }

    /**
     * The visits whose payment is already in the ledger. Each payment answers for one visit: the
     * latest one begun before it was logged that nothing else answers for yet. So logging late
     * still counts, and logging one payment never hides another. Only a payment with no visit
     * before it is taken to have been logged ahead of the next.
     */
    private fun covered(visits: List<AppVisit>, recordedAt: List<Long>): Set<AppVisit> {
        val real = visits.filter { it.lengthMs >= MIN_VISIT_MS }.sortedBy { it.endedAt }
        val covered = mutableSetOf<AppVisit>()
        for (at in recordedAt.sorted()) {
            val before = real.filter { it.startedAt <= at && at - it.endedAt <= STALE_AFTER_MS }
            val match = if (before.isNotEmpty()) {
                before.lastOrNull { it !in covered }
            } else {
                real.firstOrNull { it !in covered && it.startedAt > at && it.endedAt - at <= COVERED_WINDOW_MS }
            }
            if (match != null) covered += match
        }
        return covered
    }
}
