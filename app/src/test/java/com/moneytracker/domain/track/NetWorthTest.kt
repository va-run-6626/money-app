package com.moneytracker.domain.track

import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NetWorthTest {

    private val parts = NetWorthParts(
        spendableMinor = 2556000,
        parkedMinor = 5500000,
        investmentsMinor = 4890000,
        holdings = listOf("EPF" to 6240000),
        lentMinor = 850000,
        cardOwedMinor = 748000,
    )

    @Test
    fun `the design's figures add up to its total`() {
        assertEquals(19288000, NetWorth.total(parts))
    }

    @Test
    fun `owned lines run largest first, then what is owed`() {
        val labels = NetWorth.lines(parts).map { it.label }
        assertEquals(
            listOf("EPF", "FD & sweep", "Investments", "Spendable & cash", "Lent to friends", "Owed on the card"),
            labels,
        )
        assertEquals(-748000, NetWorth.lines(parts).last().amountMinor)
    }

    @Test
    fun `a loan and money borrowed come off the total`() {
        val withDebts = parts.copy(loans = listOf("Bike loan" to 10590000), borrowedMinor = 100000)
        assertEquals(19288000 - 10590000 - 100000, NetWorth.total(withDebts))
        val owed = NetWorth.lines(withDebts).filter { it.owed }.map { it.label }
        assertEquals(listOf("Owed on Bike loan", "Owed on the card", "Owed to friends"), owed)
    }

    @Test
    fun `empty parts are left out`() {
        val labels = NetWorth.lines(NetWorthParts(spendableMinor = 100)).map { it.label }
        assertEquals(listOf("Spendable & cash"), labels)
    }

    @Test
    fun `a card in credit counts as owned`() {
        val credit = NetWorthParts(cardOwedMinor = -5000)
        assertEquals(5000, NetWorth.total(credit))
        assertEquals("Credit on the card", NetWorth.lines(credit).single().label)
    }

    @Test
    fun `the lines add up to the total, even with parts below zero`() {
        val mixed = parts.copy(
            spendableMinor = -20000,
            holdings = listOf("EPF" to 6240000, "Shares" to -150000),
            loans = listOf("Bike loan" to 500000),
        )
        val lines = NetWorth.lines(mixed)
        assertEquals(NetWorth.total(mixed), lines.sumOf { it.amountMinor })
        assertEquals(listOf("Shares", "Spendable & cash"), lines.takeLast(2).map { it.label })
    }

    @Test
    fun `change this month needs last month on record`() {
        val dec = YearMonth.of(2026, 12)
        assertNull(NetWorth.changeThisMonth(emptyMap(), dec, 100))
        assertEquals(842000L, NetWorth.changeThisMonth(mapOf(YearMonth.of(2026, 11) to 18446000L), dec, 19288000))
    }

    @Test
    fun `change this year counts from last December, else the earliest month this year`() {
        val dec = YearMonth.of(2026, 12)
        val fromLastYear = NetWorth.changeThisYear(mapOf(YearMonth.of(2025, 12) to 13048000L), dec, 19288000)
        assertEquals(NetWorth.Change(6240000, YearMonth.of(2025, 12)), fromLastYear)

        val fromMarch = NetWorth.changeThisYear(
            mapOf(YearMonth.of(2026, 3) to 100L, YearMonth.of(2026, 7) to 200L),
            dec,
            500,
        )
        assertEquals(NetWorth.Change(400, YearMonth.of(2026, 3)), fromMarch)
        assertNull(NetWorth.changeThisYear(mapOf(dec to 1L), dec, 5))
    }

    @Test
    fun `the year's line ends on the live figure`() {
        val dec = YearMonth.of(2026, 12)
        val line = NetWorth.yearLine(
            mapOf(YearMonth.of(2025, 12) to 1L, YearMonth.of(2026, 2) to 10L, dec to 999L),
            dec,
            50,
        )
        assertEquals(listOf(YearMonth.of(2026, 2) to 10L, dec to 50L), line)
    }

    @Test
    fun `stored keys read back as months, and junk is skipped`() {
        val history = NetWorth.parseHistory(
            listOf("net_worth_2026-11" to "18446000", "net_worth_oops" to "1", "net_worth_2026-10" to "x"),
            "net_worth_",
        )
        assertEquals(mapOf(YearMonth.of(2026, 11) to 18446000L), history)
    }
}
