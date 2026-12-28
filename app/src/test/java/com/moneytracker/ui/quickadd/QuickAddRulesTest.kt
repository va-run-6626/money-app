package com.moneytracker.ui.quickadd

import com.moneytracker.data.local.TransactionEntity
import com.moneytracker.domain.MoneyClock
import com.moneytracker.domain.model.CategoryGroup
import com.moneytracker.domain.model.TxKind
import com.moneytracker.domain.model.TxSource
import com.moneytracker.nudge.NudgeLog
import com.moneytracker.ui.common.utcMidnightOf
import java.time.LocalDate
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class QuickAddRulesTest {

    private val today = LocalDate.of(2026, 12, 20)

    private fun at(day: LocalDate, hour: Int, minute: Int): Long =
        day.atTime(LocalTime.of(hour, minute)).atZone(MoneyClock.ZONE).toInstant().toEpochMilli()

    private fun paid(payee: String?, note: String?, minute: Int, amount: Long = 4_000) = TransactionEntity(
        kind = TxKind.SPENDING,
        amountMinor = amount,
        accountId = 1,
        inflow = false,
        occurredAt = at(today, 12, minute),
        categoryGroup = CategoryGroup.DAILY,
        counterparty = payee,
        note = note,
        source = TxSource.MANUAL,
        createdAt = at(today, 12, minute),
    )

    @Test
    fun `one-tap answers from two apps stay two payments under Again`() {
        val again = recentsOf(listOf(paid("Google Pay", NudgeLog.NOTE, 1), paid("PhonePe", NudgeLog.NOTE, 2)))
        assertEquals(listOf("PhonePe", "Google Pay"), again.map { it.name })
    }

    @Test
    fun `again never fills in the nudge's own label`() {
        // Saved by hand, that label would make a real one-tap answer look like a repeat.
        assertNull(recentsOf(listOf(paid("Slice", NudgeLog.NOTE, 1))).single().whatFor)
    }

    @Test
    fun `again goes by what was typed, and then by the payee`() {
        val again = recentsOf(listOf(paid("Slice", "Tea", 1), paid("Slice", null, 2)))
        assertEquals(listOf("Slice", "Tea"), again.map { it.name })
    }

    @Test
    fun `picking today for a payment from late last night does not land in the future`() {
        val lastNight = at(today.minusDays(1), 23, 50)
        val now = at(today, 0, 20)
        assertEquals(now, entryTime(lastNight, utcMidnightOf(now), now))
    }

    @Test
    fun `an earlier day keeps the time, and no day picked keeps the suggestion`() {
        val now = at(today, 14, 0)
        assertEquals(at(today.minusDays(2), 13, 30), entryTime(at(today, 13, 30), utcMidnightOf(at(today.minusDays(2), 9, 0)), now))
        assertEquals(at(today, 13, 30), entryTime(at(today, 13, 30), null, now))
    }
}
