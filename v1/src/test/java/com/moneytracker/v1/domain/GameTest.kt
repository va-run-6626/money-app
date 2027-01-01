package com.moneytracker.v1.domain

import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GameTest {
    private fun jan(d: Int) = LocalDate.of(2027, 1, d)
    private val game = Game(from = jan(2), first = -25_500_00)
    private val ledger = Ledger(
        jan(2), listOf(Account(1, AccountKind.BANK, "SBI", 4_500_00), Account(2, AccountKind.BANK, "Slice", 0), Account(3, AccountKind.INVESTMENT, "Groww", 0)),
        listOf(Loan(1, "Lender A", 30_000_00, 0, date = jan(2))), game = game,
    )
    private fun spend(id: Long, day: LocalDate, from: Long = 2) = Entry(id, EntryType.OUT, 100_00, from, date = day, addedAt = id)
    private fun income(amount: Long, day: LocalDate) = Entry(99, EntryType.IN, amount, to = 1, date = day)
    private fun nights(days: IntRange) = ledger.copy(nights = days.map(::jan).toSet())

    @Test fun `levels start at the first net worth and pass zero`() {
        assertEquals(listOf(-20_000_00L, -10_000_00L, 0L, 10_000_00L), game.steps.take(4))
        assertEquals(1, game.levelAt(-25_500_00)); assertEquals(4, game.levelAt(0)); assertEquals(3, game.levelAt(-1))
        // Gaps widen only after ten steps up.
        assertTrue(120_000_00L in game.steps); assertFalse(110_000_00L in game.steps)
    }

    @Test fun `income sets the gap once`() {
        assertEquals(10_000_00, Game.gapFor(0)); assertEquals(10_000_00, Game.gapFor(42_000_00)); assertEquals(5_000_00, Game.gapFor(18_000_00))
        val typed = game.withIncome(100_000_00)
        assertEquals(25_000_00, typed.gap); assertEquals(25_000_00, typed.withIncome(10_000_00).gap)
        assertEquals(10_000_00, game.copy(level = 2).withIncome(100_000_00).gap)
    }

    @Test fun `each boss has a square for every night of every month`() {
        for (level in 1..6) for (month in listOf(YearMonth.of(2027, 1), YearMonth.of(2027, 2), YearMonth.of(2028, 2), YearMonth.of(2027, 4))) {
            val art = bossArt(level, month, 5, 2)
            fun n(s: Square) = art.squares.count { it == s }
            assertEquals("$level $month", listOf(month.lengthOfMonth() - 5, 3, 2), listOf(n(Square.LEFT), n(Square.GONE), n(Square.FRESH)))
        }
    }

    @Test fun `one missed night is covered, two start the streak again`() {
        assertEquals(Standing(false, 0, 0, YearMonth.of(2027, 1), 1, jan(2)), ledger.standing(jan(2)))
        val five = nights(2..6)
        assertEquals(5, five.standing(jan(6))!!.streak); assertTrue(five.standing(jan(6))!!.closed); assertEquals(25, five.standing(jan(6))!!.left)
        assertEquals(5, five.standing(jan(8))!!.streak); assertEquals(listOf(jan(7), jan(8)), five.close(jan(8))!!.nights)
        assertEquals(0, five.standing(jan(9))!!.streak); assertEquals(2, five.standing(jan(9))!!.open)
        val back = five.close(jan(9))!!
        assertEquals(listOf(jan(9)), back.nights); assertEquals(3, back.fresh)
        val after = five.copy(nights = five.nights + back.nights).standing(jan(9))!!
        assertEquals(1, after.streak); assertEquals(9, after.gone)
        assertNull(five.close(jan(6)))
    }

    @Test fun `the last square falls only above the line on the last night`() {
        val open = nights(2..30)
        assertEquals(1, open.close(jan(31))!!.level); assertEquals(listOf(jan(31)), open.close(jan(31))!!.ends)
        assertEquals(2, open.copy(entries = listOf(income(6_000_00, jan(17)))).close(jan(31))!!.level)
        // Money that came in after the month's last night doesn't count for it, whenever it is checked.
        val feb = open.copy(entries = listOf(income(40_000_00, LocalDate.of(2027, 2, 1))))
        assertEquals(1, feb.close(LocalDate.of(2027, 2, 1))!!.level)
        // Every finished month is counted, and a level is never lost.
        val late = feb.close(LocalDate.of(2027, 3, 3))!!
        assertEquals(listOf(jan(31), LocalDate.of(2027, 2, 28)), late.ends); assertEquals(5, late.level)
        assertEquals(7, open.copy(game = game.copy(level = 7)).close(jan(31))!!.level)
    }

    @Test fun `most nights check only the account spent from`() {
        val l = nights(2..18).copy(entries = listOf(spend(1, jan(15)), spend(2, jan(16)), spend(3, jan(16), from = 1)))
        fun ids(l: Ledger, d: Int) = l.toCheck(jan(d)).map { it.id }
        assertEquals(listOf(2L), ids(l, 19))
        assertEquals(listOf(1L, 2L), ids(l, 17)) // a Sunday
        assertEquals(listOf(1L, 2L), ids(l, 21)) // two open nights
        assertEquals(listOf(1L, 2L), ids(l.copy(entries = l.entries + income(20_000_00, jan(19))), 19))
        assertEquals(listOf(1L, 2L), ids(ledger, 4)) // nothing spent yet
    }

    @Test fun `a loan keeps its last square until the last rupee`() {
        fun paid(vararg n: Long) = ledger.copy(entries = n.mapIndexed { i, a -> Entry(i + 1L, EntryType.LOAN, a, 1, loan = 1, date = jan(3), addedAt = i.toLong()) })
        fun left(l: Ledger) = l.loanArt(l.loans[0]).squares.count { it == Square.LEFT }
        assertEquals("\u20B90 of \u20B930,000 paid", ledger.loanAhead(ledger.loans[0]))
        assertEquals(1, left(paid(29_999_00))); assertEquals(0, left(paid(30_000_00))); assertEquals("Beaten", paid(30_000_00).let { it.loanAhead(it.loans[0]) })
        assertEquals("3 more payments of \u20B97,000", paid(10_000_00, 7_000_00).copy(loans = listOf(ledger.loans[0].copy(total = 37_000_00))).let { it.loanAhead(it.loans[0]) })
    }
}
