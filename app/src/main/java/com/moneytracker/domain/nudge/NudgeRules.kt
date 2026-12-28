package com.moneytracker.domain.nudge

/** A visit to a payment app, as Android's usage statistics report it. */
data class AppVisit(
    val packageName: String,
    val startedAt: Long,
    val endedAt: Long,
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
     * A payment already recorded this close to the visit means there is nothing to ask about.
     *
     * Three minutes, not thirty. At thirty a single payment logged by hand silenced every other
     * payment for the next half hour — pay, log it, pay again at the next shop, and the second one
     * was never asked about.
     */
    const val COVERED_WINDOW_MS: Long = 3 * 60 * 1000

    /** Never ask twice inside this window, however many apps were opened. */
    const val QUIET_PERIOD_MS: Long = 10 * 60 * 1000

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

        return visits
            .filter { it.lengthMs >= MIN_VISIT_MS }
            .filter { now - it.endedAt >= settleMs }
            .filter { now - it.endedAt <= STALE_AFTER_MS }
            .filterNot { visit ->
                recordedAt.any { recorded ->
                    kotlin.math.abs(recorded - visit.endedAt) <= COVERED_WINDOW_MS
                }
            }
            .maxByOrNull { it.endedAt }
    }

    /**
     * Where the next check should start reading, so that nothing undecided is skipped and nothing
     * already asked about is offered twice.
     *
     * A visit still settling, or still going on, is read again from its beginning: the log only
     * rebuilds a visit whose opening it can see. While a "Not yet" is waiting ([retryWaiting]),
     * the quiet period it set keeps this check from asking, so reading stays at [since], where the
     * rewind put it. And once a visit has been [asked] about, reading always moves past it.
     */
    fun watermark(
        log: VisitLog,
        asked: AppVisit?,
        now: Long,
        settleMs: Long,
        since: Long,
        retryWaiting: Boolean,
    ): Long {
        val settling = log.finished.filter { now - it.endedAt < settleMs }
        val goingOn = log.open.filter { now - it.startedAt <= MAX_OPEN_MS }
        val pending = (settling + goingOn).minOfOrNull { it.startedAt } ?: now
        val held = if (retryWaiting) minOf(pending, since) else pending
        return if (asked != null) maxOf(held, asked.endedAt + 1) else held
    }
}
