package com.moneytracker.domain

import com.moneytracker.domain.model.CategoryGroup
import com.moneytracker.domain.model.MoveKind
import com.moneytracker.domain.model.TxKind
import java.time.YearMonth

/** One group's spending in two months. [group] is null for spending that has no group yet. */
data class GroupChange(val group: CategoryGroup?, val now: Long, val before: Long) {
    /** Positive means more was spent this time. */
    val change: Long get() = now - before
}

/**
 * Two months side by side. [throughDay] is the last day of each month counted, so a month still
 * under way is set against the same days of the one before, never against the whole of it.
 */
data class MonthComparison(
    val month: YearMonth,
    val previous: YearMonth,
    val throughDay: Int,
    val rows: List<GroupChange>,
) {
    /**
     * For a month under way, the days of [previous] that count: all of it when it is shorter
     * than [throughDay]. Only the under-way label reads it; a finished month counts both whole.
     */
    val previousThroughDay: Int get() = minOf(throughDay, previous.lengthOfMonth())
    val totalNow: Long get() = rows.sumOf { it.now }
    val totalBefore: Long get() = rows.sumOf { it.before }
    val change: Long get() = totalNow - totalBefore
}

/** What one month came to, for the monthly summary. */
data class MonthInShort(
    val month: YearMonth,
    val spent: Long,
    /** The whole month's plan; zero when there is no plan. */
    val plan: Long,
    /** The groups that cost the most, biggest first, only those with spending in them. */
    val biggest: List<Pair<CategoryGroup, GroupFigures>>,
    /** Moves marked as saving: money that left the spendable accounts on purpose. */
    val movedToSavings: Long,
    /** Money in less spending. Negative when the month cost more than came in. */
    val kept: Long,
) {
    /** Positive means over plan. */
    val drift: Long get() = spent - plan
}

/**
 * The sums behind the month comparison and the monthly summary. Everything here is a plain
 * sum over transaction lines; the plan side comes from [PlanCalculator.report].
 */
object MonthSummary {

    private val groups = listOf(
        CategoryGroup.DAILY,
        CategoryGroup.FUN,
        CategoryGroup.BILLS,
        CategoryGroup.ONE_OFF,
    )

    /** Only the lines on days 1..[day] of whatever month they fall in. */
    fun upToDay(lines: List<TxLine>, day: Int): List<TxLine> =
        lines.filter { MoneyClock.dayOfMonth(it.occurredAt) <= day }

    /**
     * Each group's spending in [nowLines] next to [beforeLines]. Both lists are taken as they
     * are, so the caller decides which days count. The four groups are always there, in plan
     * order; spending with no group gets a row only when either month has some.
     */
    fun compare(
        month: YearMonth,
        previous: YearMonth,
        throughDay: Int,
        nowLines: List<TxLine>,
        beforeLines: List<TxLine>,
    ): MonthComparison {
        val now = PlanCalculator.actuals(nowLines)
        val before = PlanCalculator.actuals(beforeLines)
        val rows = groups.map { GroupChange(it, now[it] ?: 0L, before[it] ?: 0L) }.toMutableList()
        val looseNow = uncategorised(nowLines)
        val looseBefore = uncategorised(beforeLines)
        if (looseNow > 0 || looseBefore > 0) rows += GroupChange(null, looseNow, looseBefore)
        return MonthComparison(month, previous, throughDay, rows)
    }

    /**
     * [month] against the month before. While [month] is under way (today is [today]), only days
     * 1..[today] of each count; once it has ended, both months count whole, whatever their
     * lengths, so a finished February is set against all 31 days of January.
     */
    fun againstLast(
        month: YearMonth,
        underWay: Boolean,
        today: Int,
        monthLines: List<TxLine>,
        previousLines: List<TxLine>,
    ): MonthComparison {
        val previous = month.minusMonths(1)
        return if (underWay) {
            compare(month, previous, today, upToDay(monthLines, today), upToDay(previousLines, today))
        } else {
            compare(month, previous, month.lengthOfMonth(), monthLines, previousLines)
        }
    }

    /** Moves into savings. A move is one line, so each is counted once. */
    fun movedToSavings(lines: List<TxLine>): Long =
        lines.filter { it.kind == TxKind.MOVE && it.moveKind == MoveKind.SAVED }.sumOf { it.amountMinor }

    /** Money in less spending. Moves and pass-through are neither. */
    fun kept(lines: List<TxLine>): Long {
        val moneyIn = lines.filter { it.kind == TxKind.MONEY_IN }.sumOf { it.amountMinor }
        val spent = lines.filter { it.kind == TxKind.SPENDING }.sumOf { it.amountMinor }
        return moneyIn - spent
    }

    /** The groups that cost the most, biggest first; empty groups are left out. */
    fun biggest(report: MonthReport, limit: Int = 3): List<Pair<CategoryGroup, GroupFigures>> =
        listOf(
            CategoryGroup.DAILY to report.daily,
            CategoryGroup.FUN to report.fun_,
            CategoryGroup.BILLS to report.bills,
            CategoryGroup.ONE_OFF to report.oneOff,
        )
            .filter { it.second.actual > 0 }
            .sortedByDescending { it.second.actual }
            .take(limit)

    /** A whole month in short. [report] must be the whole month's report for [lines]. */
    fun inShort(report: MonthReport, lines: List<TxLine>): MonthInShort = MonthInShort(
        month = report.month,
        spent = report.total.actual,
        plan = report.total.plan,
        biggest = biggest(report),
        movedToSavings = movedToSavings(lines),
        kept = kept(lines),
    )

    /** What was kept in each month from [from] to [to], inclusive, oldest first. */
    fun keptByMonth(lines: List<TxLine>, from: YearMonth, to: YearMonth): List<Pair<YearMonth, Long>> {
        if (to.isBefore(from)) return emptyList()
        val byMonth = lines.groupBy { MoneyClock.monthOf(it.occurredAt) }
        val out = mutableListOf<Pair<YearMonth, Long>>()
        var month = from
        while (!month.isAfter(to)) {
            out += month to kept(byMonth[month].orEmpty())
            month = month.plusMonths(1)
        }
        return out
    }

    private fun uncategorised(lines: List<TxLine>): Long =
        lines.filter { it.kind == TxKind.SPENDING && it.categoryGroup == null }.sumOf { it.amountMinor }
}
