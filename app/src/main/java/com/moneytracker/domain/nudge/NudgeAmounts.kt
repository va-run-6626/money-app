package com.moneytracker.domain.nudge

/**
 * The amounts the nudge offers as one-tap answers: what you usually pay right after leaving that
 * payment app, then, to fill the rest, what you usually pay at all.
 */
object NudgeAmounts {

    /** A payment this long after leaving the app counts as one made with it. */
    const val AFTER_VISIT_MS: Long = 90 * 60 * 1000L

    /** How many visits per app are remembered. */
    const val VISITS_KEPT: Int = 30

    /**
     * Up to [limit] amounts, most usual first. [visitEnds] are when you left the app;
     * [spending] is (when, amount) for each payment in the window looked at. A tie goes to the
     * smaller amount, so the order is the same every time.
     */
    fun usual(visitEnds: List<Long>, spending: List<Pair<Long, Long>>, limit: Int = 2): List<Long> {
        val afterApp = spending.filter { (at, _) ->
            visitEnds.any { end -> at >= end && at - end <= AFTER_VISIT_MS }
        }.map { it.second }
        return (rank(afterApp) + rank(spending.map { it.second }))
            .filter { it > 0 }
            .distinct()
            .take(limit)
    }

    private fun rank(amounts: List<Long>): List<Long> =
        amounts.groupingBy { it }.eachCount().entries
            .sortedWith(compareByDescending<Map.Entry<Long, Int>> { it.value }.thenBy { it.key })
            .map { it.key }

    /** The remembered visit ends, newest [VISITS_KEPT] kept, as stored in one text value. */
    fun remember(stored: String?, newEnds: List<Long>): String =
        (parse(stored) + newEnds).distinct().sorted().takeLast(VISITS_KEPT).joinToString(",")

    fun parse(stored: String?): List<Long> =
        stored?.split(',')?.mapNotNull { it.trim().toLongOrNull() }.orEmpty()
}
