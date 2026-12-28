package com.moneytracker.domain.nudge

/**
 * What one check leaves for the next.
 *
 * @param since the moment up to which every visit has been dealt with
 * @param lastNudgeAt when the user was last asked, if ever
 * @param asked the ends of the visits already asked about, so that none is asked about twice
 */
data class NudgeState(
    val since: Long,
    val lastNudgeAt: Long? = null,
    val asked: Set<Long> = emptySet(),
)

/**
 * @param ask the visit to ask about now, or null to stay quiet
 * @param state what to remember
 * @param nextLookAt when something already seen will need another look, or null if nothing will
 */
data class NudgeOutcome(val ask: AppVisit?, val state: NudgeState, val nextLookAt: Long?)

/**
 * One check, from what the logs say to what to do about it, with nothing of Android in it: the
 * mistakes this can make are in the order things happen, so a test has to be able to play a whole
 * evening through it.
 */
object NudgeStep {

    /** "Not yet" asks again this much later: long enough to clear, still the same errand. */
    const val RETRY_MS: Long = 90_000

    /**
     * How far behind [NudgeState.since] the log is read. The visits there are over and dealt
     * with; they are read so that a payment already in the ledger can be matched to the visit it
     * belongs to, and not mistaken for the next one.
     */
    const val CONTEXT_MS: Long = 10 * 60 * 1000

    fun check(state: NudgeState, log: VisitLog, recordedAt: List<Long>, now: Long, settleMs: Long): NudgeOutcome {
        val waiting = NudgeRules.worthAsking(log.finished, recordedAt, now, settleMs)
            .filter { it.endedAt >= state.since && it.endedAt !in state.asked }
        val quietUntil = state.lastNudgeAt?.let { it + NudgeRules.QUIET_PERIOD_MS } ?: Long.MIN_VALUE
        val ask = if (now >= quietUntil) waiting.maxByOrNull { it.endedAt } else null

        val left = waiting - setOfNotNull(ask)
        val settling = log.finished.filter { now - it.endedAt < settleMs }
        val open = log.open.filter { now - it.startedAt <= NudgeRules.MAX_OPEN_MS }
        val nudgedAt = if (ask != null) now else state.lastNudgeAt

        return NudgeOutcome(
            ask = ask,
            state = NudgeState(
                // Anything undecided is read again from its beginning: the log only rebuilds a
                // visit whose opening it can see.
                since = (left + settling + open).minOfOrNull { it.startedAt } ?: now,
                lastNudgeAt = nudgedAt,
                asked = (state.asked + setOfNotNull(ask?.endedAt))
                    .filter { now - it <= NudgeRules.STALE_AFTER_MS }.toSet(),
            ),
            nextLookAt = listOfNotNull(
                settling.minOfOrNull { it.endedAt + settleMs },
                if (left.isEmpty() || nudgedAt == null) null else nudgedAt + NudgeRules.QUIET_PERIOD_MS,
            ).minOrNull(),
        )
    }

    /** "Not yet": forget that this visit was asked about, and let the question return in [RETRY_MS]. */
    fun notYet(state: NudgeState, visitStart: Long, visitEnd: Long, now: Long): NudgeState = NudgeState(
        since = when {
            visitStart > 0 -> minOf(state.since, visitStart)
            visitEnd > 0 -> minOf(state.since, visitEnd - 60_000)
            else -> state.since
        },
        lastNudgeAt = now + RETRY_MS - NudgeRules.QUIET_PERIOD_MS,
        asked = state.asked - visitEnd,
    )
}
