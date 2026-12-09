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

    /** A payment already recorded this close to the visit means there is nothing to ask about. */
    const val COVERED_WINDOW_MS: Long = 30 * 60 * 1000

    /** Never ask twice inside this window, however many apps were opened. */
    const val QUIET_PERIOD_MS: Long = 10 * 60 * 1000

    /** A visit older than this is history; asking about it now would be noise. */
    const val STALE_AFTER_MS: Long = 2 * 60 * 60 * 1000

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
    ): AppVisit? {
        if (lastNudgeAt != null && now - lastNudgeAt < QUIET_PERIOD_MS) return null

        return visits
            .filter { it.lengthMs >= MIN_VISIT_MS }
            .filter { now - it.endedAt >= SETTLE_MS }
            .filter { now - it.endedAt <= STALE_AFTER_MS }
            .filterNot { visit ->
                recordedAt.any { recorded ->
                    kotlin.math.abs(recorded - visit.endedAt) <= COVERED_WINDOW_MS
                }
            }
            .maxByOrNull { it.endedAt }
    }
}
