package com.moneytracker.v1.domain

import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The sample month the design shows, so these totals can be compared with it. */
class LedgerTest {
    private val start = LocalDate.of(2027, 1, 1)
    private val today = LocalDate.of(2027, 1, 20)
    private fun day(n: Int) = LocalDate.of(2027, 1, n)
    private fun rs(n: Int) = n * 100L

    private val sample = Ledger(
        since = start,
        accounts = listOf(
            Account(1, AccountKind.BANK, "Bank", rs(8000)), Account(2, AccountKind.BANK, "Wallet", rs(1500)),
            Account(3, AccountKind.INVESTMENT, "Funds", rs(40000)), Account(4, AccountKind.INVESTMENT, "Pension", rs(30000)),
            Account(5, AccountKind.CARD, "Card", rs(-5000)),
        ),
        loans = listOf(Loan(6, "Lender A", rs(120000), rs(20000), date = start), Loan(7, "Lender B", rs(5000), rs(2000), date = start)),
        entries = listOf(
            Entry(11, EntryType.IN, rs(40000), to = 1, note = "Salary", date = day(17), addedAt = 1),
            Entry(12, EntryType.OUT, rs(9000), from = 1, note = "Rent", date = day(17), addedAt = 2),
            Entry(13, EntryType.MOVE, rs(5000), from = 1, to = 5, date = day(17), addedAt = 3),
            Entry(14, EntryType.LOAN, rs(7000), from = 1, loan = 6, date = day(18), addedAt = 4),
            Entry(15, EntryType.MOVE, rs(8000), from = 1, to = 2, date = day(18), addedAt = 5),
            Entry(16, EntryType.VALUE, rs(-250), to = 3, date = day(19), addedAt = 6),
            Entry(17, EntryType.OUT, rs(450), from = 2, note = "Groceries", date = day(19), addedAt = 7),
            Entry(18, EntryType.OUT, rs(120), from = 5, note = "Metro", date = day(20), addedAt = 8),
            Entry(19, EntryType.OUT, rs(100), from = 2, note = "Lunch", date = day(20), addedAt = 9),
        ),
    )

    @Test fun `balances add up`() {
        assertEquals(listOf(19000, 8950, 39750, 30000, -120).map(::rs), sample.accounts.map { sample.balance(it.id) })
        assertEquals(rs(-28500), sample.copy(entries = emptyList()).netWorth)
        assertEquals(rs(1580), sample.netWorth)
    }

    @Test fun `net worth moves by exactly what was earned, spent and gained in value`() {
        assertEquals(rs(30330), sample.gain)
        assertEquals(
            sample.netWorth,
            sample.copy(entries = emptyList()).netWorth + sample.gain + sample.sum(EntryType.VALUE),
        )
    }

    @Test fun `card bills, investing and repaying are not spending`() {
        assertEquals(rs(9670), sample.sum(EntryType.OUT, YearMonth.of(2027, 1)))
        assertEquals(0, sample.sum(EntryType.OUT, YearMonth.of(2027, 2)))
        for (type in listOf(EntryType.MOVE, EntryType.LOAN)) {
            val without = sample.copy(entries = sample.entries.filter { it.type != type })
            assertEquals(without.netWorth, sample.netWorth)
        }
    }

    @Test fun `loans count what was paid before and since`() {
        assertEquals(rs(29000), sample.cleared)
        assertEquals(rs(93000), sample.left(sample.loans[0]))
    }

    @Test fun `borrowing raises the bank but not net worth or what was earned`() {
        val after = sample.copy(loans = sample.loans + Loan(8, "Lender C", rs(3000), 0, into = 2, date = today, addedAt = 10))
        assertEquals(rs(11950), after.balance(2))
        assertEquals(sample.netWorth, after.netWorth)
        assertEquals(sample.gain, after.gain)
        assertEquals("Borrowed from Lender C", after.rows(today).first().title)
        assertTrue(after.isUsed(2))
    }

    private fun why(e: Entry) = sample.problem(e, today)

    @Test fun `says what is missing`() {
        val ok = Entry(type = EntryType.OUT, amount = 100, from = 1, date = today)
        assertNull(why(ok))
        assertEquals("Type how much first.", why(ok.copy(amount = 0)))
        assertEquals("Pick today or an earlier day.", why(ok.copy(date = today.plusDays(1))))
        assertTrue(why(ok.copy(date = start.minusDays(1)))!!.startsWith("Pick 1 January or later."))
        assertEquals("Pick where the money came from.", why(ok.copy(from = null)))
        assertEquals("Pick where the money went.", why(Entry(type = EntryType.IN, amount = 1, date = today)))
        assertEquals("Pick two different accounts.", why(ok.copy(type = EntryType.MOVE, to = 1)))
        assertEquals("Only \u20B93,000 is left on this loan.", why(ok.copy(type = EntryType.LOAN, loan = 7, amount = rs(3001))))
    }

    @Test fun `a repayment being changed does not count against itself`() {
        val all = sample.entries.first { it.id == 14L }.copy(amount = rs(100000))
        assertNull(why(all))
        assertEquals("Only \u20B91,00,000 is left on this loan.", why(all.copy(amount = rs(100001))))
    }

    @Test fun `previews what will change`() {
        assertEquals(
            "Card will be \u20B9290 owed. Net worth goes down by \u20B9170.",
            sample.preview(Entry(type = EntryType.OUT, amount = rs(170), from = 5, date = today), today),
        )
        assertEquals(
            "Bank will be \u20B912,000. You will still owe Lender A \u20B986,000. Net worth stays the same.",
            sample.preview(Entry(type = EntryType.LOAN, amount = rs(7000), from = 1, loan = 6, date = today), today),
        )
        // Changing an entry replaces it; it is not added a second time.
        assertEquals(
            "Wallet will be \u20B99,000. Net worth goes down by \u20B950.",
            sample.preview(sample.entries.last().copy(amount = rs(50)), today),
        )
    }

    @Test fun `lists newest first, and shows the year only for another year`() {
        assertEquals(listOf("Lunch", "Metro", "Groceries"), sample.rows(today).take(3).map { it.title })
        assertEquals("20 January, from Wallet", sample.rows(today).first().sub)
        assertEquals("20 January 2027, from Wallet", sample.rows(today.plusYears(1)).first().sub)
    }
}
