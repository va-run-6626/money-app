@file:UseSerializers(DaySerializer::class)

package com.moneytracker.v1.domain

import androidx.room.Entity
import androidx.room.PrimaryKey
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers

/**
 * A single row. [first] and [gap] are fixed when the game begins, so that later edits can't move the
 * levels, and [level] only ever goes up. Nights before [from] count as already closed.
 */
@Serializable
@Entity(tableName = "game")
data class Game(
    @PrimaryKey val id: Int = 1,
    val from: LocalDate,
    /** Net worth at the start, which is level 1. */
    val first: Long,
    val gap: Long = gapFor(0),
    /** What comes in each month, or 0 when it was never typed. */
    val income: Long = 0,
    val level: Int = 1,
) {
    /** The first income typed sets the gap, unless a level was already won with the gap as it was. */
    fun withIncome(typed: Long): Game = copy(income = typed, gap = if (income == 0L && typed > 0 && level == 1) gapFor(typed) else gap)

    /** Money in of this much makes it a salary day. */
    val salary: Long get() = (if (income > 0) income else gap * 4) / 2

    /** What net worth has to reach for level 2, 3 and so on. Zero is always one of them. */
    val steps: List<Long> by lazy {
        val up = mutableListOf<Long>()
        // In tenths of a gap: each step, and how far up it is used.
        for ((step, to) in listOf(10 to 100, 20 to 300, 25 to 500, 50 to 1000, 100 to 2500, 250 to 5000, 500 to 10_000)) {
            var at = (up.lastOrNull() ?: 0) + gap * step / 10
            while (at <= gap * to / 10) { up += at; at += gap * step / 10 }
        }
        (up.map { -it }.reversed() + 0L + up).filter { it > first }
    }

    /** The level a net worth is worth, whatever was won so far. */
    fun levelAt(worth: Long): Int = 1 + steps.count { it <= worth }

    /** What [level] + 1 takes, or null at the last level. */
    val next: Long? get() = steps.getOrNull(level - 1)

    companion object {
        private val GAPS = listOf(1_000L, 2_000, 2_500, 5_000, 10_000, 20_000, 25_000, 50_000, 100_000).map { it * 100 }

        /** About a quarter of a month's income, so that most months can win a level. */
        fun gapFor(income: Long): Long = (if (income > 0) income else 40_000_00L).let { m -> GAPS.minBy { abs(it - m / 4) } }
    }
}

/** A night on which the balances were checked and matched. */
@Entity(tableName = "closed_nights")
data class ClosedNight(@PrimaryKey val date: LocalDate)

/** Where the game stands on [today]. A check that matches proves every night before it too. */
data class Standing(
    val closed: Boolean,
    /** Nights before today still open. */
    val open: Int,
    val streak: Int,
    val month: YearMonth,
    /** Squares of the month's boss already knocked off. */
    val gone: Int,
    val firstOpen: LocalDate,
) {
    val left: Int get() = month.lengthOfMonth() - gone
}

fun Ledger.standing(today: LocalDate): Standing? {
    val game = game ?: return null
    val last = nights.maxOrNull() ?: game.from.minusDays(1)
    val first = last.plusDays(1)
    val open = (today.toEpochDay() - first.toEpochDay()).toInt().coerceAtLeast(0)
    var run = 0
    // One missed night is still covered by the next check. Two or more start the count again.
    if (open <= 1) { var day = last; while (day in nights) { run++; day = day.minusDays(1) } }
    return Standing(last >= today, open, run, YearMonth.from(first), first.dayOfMonth - 1, first)
}

/** The next number of days in a row to aim for. */
fun target(streak: Int): Int = listOf(3, 7, 14, 21, 30, 45, 60, 75, 90).find { it > streak } ?: ((streak / 30 + 1) * 30)

fun Ledger.worthOn(day: LocalDate): Long = copy(entries = entries.filter { it.date <= day }).netWorth

/** The account that paid for most of the last week's Daily spending. That one is checked every night. */
fun Ledger.spender(today: LocalDate): Long? = entries
    .filter { it.isDaily && it.date > today.minusDays(7) && it.date <= today }
    .groupingBy { it.from }.eachCount().entries.sortedBy { it.key }.maxByOrNull { it.value }?.key

/** What to compare with the bank apps tonight: everything when it matters, otherwise only the [spender]. */
fun Ledger.toCheck(today: LocalDate): List<Account> {
    val all = accounts.filter { it.kind != AccountKind.INVESTMENT }
    val one = spender(today)
    val salary = game?.salary ?: Long.MAX_VALUE
    val everything = one == null || today.dayOfWeek == DayOfWeek.SUNDAY || today == YearMonth.from(today).atEndOfMonth() ||
        (standing(today)?.open ?: 0) > 1 || entries.any { it.type == EntryType.IN && it.date == today && it.amount >= salary }
    return if (everything) all else all.filter { it.id == one }
}

/** What closing today does: the nights it closes, the months it ends, and the level after them. */
data class Closing(val nights: List<LocalDate>, val ends: List<LocalDate>, val level: Int, val fresh: Int)

fun Ledger.close(today: LocalDate): Closing? {
    val game = game ?: return null
    val now = standing(today)?.takeIf { !it.closed } ?: return null
    val ends = generateSequence(now.firstOpen) { it.plusDays(1) }.takeWhile { it <= today }
        .filter { it == YearMonth.from(it).atEndOfMonth() }.toList()
    val level = ends.fold(game.level) { level, end -> maxOf(level, game.levelAt(worthOn(end))) }
    return Closing(if (now.open == 1) listOf(today.minusDays(1), today) else listOf(today), ends, level, now.open + 1)
}

// The pictures

enum class Square { NONE, GONE, FRESH, LEFT }

/** A boss as rows of [cols] squares. */
data class Art(val cols: Int, val squares: List<Square>)

private fun art(rows: List<String>, gone: (Int) -> Int, fresh: (Int) -> Int): Art {
    val cols = rows.first().length
    val cells = rows.joinToString("")
    fun far(i: Int) = hypot(i / cols - (rows.size - 1) / 2.0, i % cols - (cols - 1) / 2.0)
    // The outer squares go first.
    val order = cells.indices.filter { cells[it] == '#' }.sortedWith(compareByDescending<Int> { far(it) }.thenBy { it })
    val lost = gone(order.size)
    val before = lost - fresh(order.size)
    return Art(cols, cells.indices.map { i ->
        val k = order.indexOf(i)
        if (k < 0) Square.NONE else if (k < before) Square.GONE else if (k < lost) Square.FRESH else Square.LEFT
    })
}

private val bosses = listOf(
    "#.....# .#####. ####### #.###.# ####### .#.#.#. #.....#",
    "..###.. .#####. #.###.# ####### .#####. .#...#. #.#.#.#",
    "##...## ####### #.###.# ####### ..###.. ##.#.##",
    "...#... ..###.. ####### #.#.#.# ####### #.###.# #.#.#.#",
    "#.....# #.###.# ####### .#####. ####### #.###.#",
    "..###.. .#####. #.###.# ####### ####### #.#.#.#",
).map { it.split(" ") }

/** The month's boss, with one square for each night. It looks the same until its level is won. */
fun bossArt(level: Int, month: YearMonth, gone: Int, fresh: Int = 0): Art {
    val rows = bosses[(level - 1) % bosses.size]
    val cells = rows.joinToString("").toCharArray()
    val size = month.lengthOfMonth()
    // Drawn with 31 squares; shorter months lose the lowest middle one, the lowest pair, or both.
    if (size % 2 == 0) cells[cells.indices.last { cells[it] == '#' && it % 7 == 3 }] = '.'
    if (size < 30) {
        val low = cells.indices.last { cells[it] == '#' && it % 7 < 3 }
        cells[low] = '.'
        cells[low + 6 - 2 * (low % 7)] = '.'
    }
    return art(String(cells).chunked(7), { gone }, { fresh })
}

private val bigLoan = "#.........# ##..###..## .#########. ########### ##..###..## ##..###..## ########### .###...###. .#########. ..#######.. ..##...##..".split(" ")
private val smallLoan = "#.....# .#####. ##.#.## ####### .##.##. .#...#.".split(" ")

/** A loan as a boss. The squares that the [latest] repayment cleared are fresh. */
fun Ledger.loanArt(loan: Loan, latest: Long = 0): Art {
    val paid = repaid(loan)
    // The last square stays until the last rupee is paid.
    fun gone(p: Long, all: Int) = if (p >= loan.total) all else (p.toDouble() / loan.total * all).roundToInt().coerceAtMost(all - 1)
    return art(if (loan.total >= 20_000_00) bigLoan else smallLoan, { gone(paid, it) }, { gone(paid, it) - gone(paid - latest, it) })
}

/** How far a loan has to go, in payments like the last one. */
fun Ledger.loanAhead(loan: Loan): String {
    val last = entries.filter { it.loan == loan.id }.maxByOrNull { it.addedAt }?.amount
    val left = left(loan)
    if (left <= 0) return "Beaten"
    if (last == null) return "${Rupees.show(repaid(loan))} of ${Rupees.show(loan.total)} paid"
    val n = (left + last - 1) / last
    return "$n more ${if (n == 1L) "payment" else "payments"} of ${Rupees.show(last)}"
}
