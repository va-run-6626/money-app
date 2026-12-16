package com.moneytracker.domain.nudge

import com.moneytracker.domain.model.CategoryGroup

/** The figures under "What today looks like so far" on the end-of-day screen. */
object EndOfDay {

    private val WORDS = listOf("no", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten")

    /** "out, across three payments": the count in words up to ten, then in figures. */
    fun acrossPayments(count: Int): String {
        if (count <= 0) return "nothing out today"
        val n = if (count in WORDS.indices) WORDS[count] else count.toString()
        return "out, across $n " + if (count == 1) "payment" else "payments"
    }

    /** Positive when today stayed under its share of the plan, negative when it went over. */
    fun underBy(spentMinor: Long, todayPlanMinor: Long): Long = todayPlanMinor - spentMinor

    /**
     * What today's day-type budget is measured against: daily spending, plus payments still
     * waiting for a category, counted as daily until they get one. Bills, fun and one-offs have
     * plans of their own.
     */
    fun dailySpent(spending: List<Pair<CategoryGroup?, Long>>): Long =
        spending.filter { (group, _) -> group == null || group == CategoryGroup.DAILY }.sumOf { it.second }

    /** A lending is listed while it is still out, and on the day money came back, even in full. */
    fun showsLending(settled: Boolean, cleared: Boolean, backTodayMinor: Long): Boolean =
        (!settled && !cleared) || backTodayMinor > 0
}
