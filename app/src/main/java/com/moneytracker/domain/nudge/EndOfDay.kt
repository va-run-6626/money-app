package com.moneytracker.domain.nudge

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
}
