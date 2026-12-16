package com.moneytracker.domain.track

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GoalsTest {

    @Test
    fun `percent rounds, but reads 100 only once it is there`() {
        assertEquals(74, Goals.percent(1_03_900_00, 1_41_120_00))
        assertEquals(99, Goals.percent(99_999, 1_00_000))
        assertEquals(100, Goals.percent(2_00_000, 1_00_000))
        assertEquals(0, Goals.percent(5, 0))
    }

    @Test
    fun `fraction stays between nothing and full`() {
        assertEquals(0.5f, Goals.fraction(50, 100), 0.0001f)
        assertEquals(1f, Goals.fraction(150, 100), 0.0001f)
        assertEquals(0f, Goals.fraction(-10, 100), 0.0001f)
    }

    @Test
    fun `what the passbook added this year, and where the year began`() {
        val added = Passbook.addedThisYear(2_340_00, 2_340_00, 1_870_00)
        assertEquals(6_550_00L, added)
        assertEquals(55_850_00L, Passbook.atStartOfYear(62_400_00, added))
    }

    @Test
    fun `the passbook is asked for again three months on`() {
        val checked = LocalDate.of(2026, 12, 12)
        assertEquals(LocalDate.of(2027, 3, 12), Passbook.nextCheck(checked))
        assertFalse(Passbook.due(checked, LocalDate.of(2027, 3, 11)))
        assertTrue(Passbook.due(checked, LocalDate.of(2027, 3, 12)))
    }
}
