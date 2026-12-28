package com.moneytracker.domain.nudge

/**
 * What one check leaves for the next.
 *
 * @param since the moment up to which every visit has been dealt with
 * @param lastNudgeAt when the user was last asked, if ever
 * @param asked the visits already asked about, so that none is asked about twice
 */
data class NudgeState(
    val since: Long,
    val lastNudgeAt: Long? = null,
    val asked: Set<AppVisit> = emptySet(),
) {
    fun wasAsked(visit: AppVisit) = asked.any { it.endedAt == visit.endedAt }
}

/**
 * @param ask the visit to ask about now, or null to stay quiet
 * @param withdraw nudges to take away: their visit was not over after all
 * @param state what to remember
 * @param nextLookAt when something already seen will need another look, or null if nothing will
 */
data class NudgeOutcome(
    val ask: AppVisit?,
    val withdraw: Set<AppVisit>,
    val state: NudgeState,
    val nextLookAt: Long?,
)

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

    /**
     * Which of [asked] turned out not to be over: the same app came back soon enough for it to be
     * one visit, which now ends later or is still going on.
     */
    fun continued(asked: Set<AppVisit>, log: VisitLog): Set<AppVisit> = asked.filter { then ->
        (log.open + log.finished).any {
            it.packageName == then.packageName && it.startedAt <= then.endedAt && then.endedAt < it.endedAt
        }
    }.toSet()

    fun check(before: NudgeState, log: VisitLog, recordedAt: List<Long>, now: Long, settleMs: Long): NudgeOutcome {
        // A nudge that came too soon never happened: it is taken away, and neither its quiet
        // period nor its having been asked stands in the way of asking when the visit is over.
        val withdraw = continued(before.asked, log)
        val state = if (withdraw.isEmpty()) before else before.copy(lastNudgeAt = null, asked = before.asked - withdraw)

        val waiting = NudgeRules.worthAsking(log.finished, recordedAt, now, settleMs)
            .filter { it.endedAt >= state.since && !state.wasAsked(it) }
        val quietUntil = state.lastNudgeAt?.let { it + NudgeRules.QUIET_PERIOD_MS } ?: Long.MIN_VALUE
        val ask = if (now >= quietUntil) waiting.maxByOrNull { it.endedAt } else null

        val left = waiting - setOfNotNull(ask)
        val settling = log.finished.filter { now - it.endedAt < NudgeRules.waitFor(it, settleMs) }
        val open = log.open.filter { now - it.startedAt <= NudgeRules.MAX_OPEN_MS }
        val nudgedAt = if (ask != null) now else state.lastNudgeAt

        return NudgeOutcome(
            ask = ask,
            withdraw = withdraw,
            state = NudgeState(
                // Anything undecided is read again from its beginning: the log only rebuilds a
                // visit whose opening it can see.
                since = (left + settling + open).minOfOrNull { it.startedAt } ?: now,
                lastNudgeAt = nudgedAt,
                asked = (state.asked + setOfNotNull(ask))
                    .filter { now - it.endedAt <= NudgeRules.STALE_AFTER_MS }.toSet(),
            ),
            nextLookAt = listOfNotNull(
                settling.minOfOrNull { it.endedAt + NudgeRules.waitFor(it, settleMs) },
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
        asked = state.asked.filterNot { it.endedAt == visitEnd }.toSet(),
    )
}
