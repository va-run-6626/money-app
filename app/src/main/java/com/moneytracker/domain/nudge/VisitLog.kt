package com.moneytracker.domain.nudge

/** One screen of a watched app coming to the front, or leaving it. */
data class ScreenStep(
    val packageName: String,
    val screen: String,
    val opened: Boolean,
    val at: Long,
)

/**
 * What the usage log says about the watched apps: visits that are over, and visits still going on,
 * whose [AppVisit.endedAt] is only the moment we looked.
 */
data class VisitLog(val finished: List<AppVisit>, val open: List<AppVisit>) {

    /** A visit is going on, or its wait before the nudge is still running. */
    fun isUnderWay(now: Long, settleMs: Long): Boolean =
        open.any { now - it.startedAt <= NudgeRules.MAX_OPEN_MS } ||
            finished.any { it.lengthMs >= NudgeRules.MIN_VISIT_MS && now - it.endedAt < NudgeRules.waitFor(it, settleMs) }

    companion object {
        /**
         * How long an app may be away from the front and still be on the same visit.
         *
         * Android logs screens, not visits. One payment is a home screen, a PIN, a confirmation
         * and a receipt, each closing as the next opens, sometimes with the phone's own lock
         * screen in between. Measured a screen at a time, a 43-second payment came out as eight
         * pieces of six seconds or less, and all eight were thrown away as glances.
         *
         * It is longer than [NudgeRules.QUICK_SETTLE_MS], so a visit can be continued after it was
         * asked about. [NudgeStep.check] is what puts that right.
         */
        const val JOIN_GAP_MS: Long = 15_000

        /**
         * Joins [steps], oldest first, into visits.
         *
         * @param elsewhere when something came to the front, or the screen went off. The app's own
         * screens may be among them; only what came after the last of those counts.
         */
        fun of(steps: List<ScreenStep>, now: Long, elsewhere: List<Long> = emptyList()): VisitLog {
            val lastElsewhere = elsewhere.maxOrNull() ?: Long.MIN_VALUE
            val finished = mutableListOf<AppVisit>()
            val current = HashMap<String, Running>()

            for (step in steps) {
                val running = current[step.packageName]
                if (step.opened) {
                    if (running != null && running.isOverBy(step.at)) {
                        finished += running.asVisit(step.packageName, lastElsewhere)
                        current.remove(step.packageName)
                    }
                    current.getOrPut(step.packageName) { Running(step.at) }.open(step)
                } else if (running != null && running.screens.remove(step.screen)) {
                    // Screens can overlap, so the app has only left once its last one has.
                    if (running.screens.isEmpty()) running.leftAt = step.at
                }
            }

            val (open, over) = current.entries.partition { it.value.screens.isNotEmpty() }
            finished += over.map { it.value.asVisit(it.key, lastElsewhere) }
            return VisitLog(
                finished = finished.filter { it.lengthMs > 0 }.sortedBy { it.endedAt },
                open = open.map { AppVisit(it.key, it.value.startedAt, now) },
            )
        }

        private class Running(val startedAt: Long) {
            val screens = mutableSetOf<String>()
            var leftAt = startedAt
            private var lastOpenedAt = startedAt

            fun open(step: ScreenStep) {
                screens += step.screen
                lastOpenedAt = step.at
            }

            fun isOverBy(at: Long) = screens.isEmpty() && at - leftAt > JOIN_GAP_MS

            // Measured from the app's last screen opening, not from it closing: going home, Android
            // logs the home screen opening first and the app closing a moment later.
            fun asVisit(packageName: String, lastElsewhere: Long) =
                AppVisit(packageName, startedAt, leftAt, clear = lastElsewhere > lastOpenedAt)
        }
    }
}
