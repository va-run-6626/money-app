package com.moneytracker.domain.nudge

import com.moneytracker.domain.Money
import com.moneytracker.domain.MoneyClock
import com.moneytracker.domain.model.CategoryGroup
import java.time.LocalTime

/** The rules behind the end-of-day sheet: who is listed, and the one line about the day. */
object EndOfDay {

    /** Half past nine: late enough that the day is done, early enough to still be awake. */
    val ASK_AT: LocalTime = LocalTime.of(21, 30)

    /**
     * How long from [now] until the next [ASK_AT] in the app's zone, wherever the phone thinks
     * it is.
     *
     * This lives here rather than on the worker because it is the part that was silently
     * discarded: the worker handed WorkManager a fresh delay on every launch and KEEP threw it
     * away, so on any install that already had the work the ask stayed anchored to whatever time
     * it was first scheduled. The delay is only correct if something checks it.
     */
    fun millisUntilNextAsk(now: Long): Long {
        val here = MoneyClock.zoned(now)
        val todayAsk = here.toLocalDate().atTime(ASK_AT).atZone(MoneyClock.ZONE)
        val next = if (here.isBefore(todayAsk)) todayAsk else todayAsk.plusDays(1)
        return next.toInstant().toEpochMilli() - now
    }

    /** Positive when today stayed under its share of the plan, negative when it went over. */
    fun underBy(spentMinor: Long, todayPlanMinor: Long): Long = todayPlanMinor - spentMinor

    /**
     * The right-hand side of "Spent today": "₹131 under" or "₹50 over" today's share of the
     * plan, measured on [dailySpentMinor], to the rupee. "no plan yet" when the plan gives today
     * nothing: a plan line at ₹0 reads as no plan, as the States board has it.
     */
    fun planLine(dailySpentMinor: Long, todayPlanMinor: Long?): String {
        if (todayPlanMinor == null) return "no plan yet"
        val left = underBy(dailySpentMinor, todayPlanMinor)
        // Rounded on the size of the gap, so under and over round the same way.
        return if (left >= 0) Money.format(roundRupee(left)) + " under" else Money.format(roundRupee(-left)) + " over"
    }

    /** To the nearest rupee: the sheet shows no paise. */
    fun roundRupee(minor: Long): Long = Math.floorDiv(minor + 50, 100L) * 100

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
