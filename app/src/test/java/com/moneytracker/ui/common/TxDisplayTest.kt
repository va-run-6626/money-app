package com.moneytracker.ui.common

import com.moneytracker.data.local.TransactionEntity
import com.moneytracker.domain.model.CategoryGroup
import com.moneytracker.domain.model.TxKind
import com.moneytracker.domain.model.TxSource
import com.moneytracker.nudge.NudgeLog
import java.time.LocalDate
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Test

class TxDisplayTest {

    private fun payment(payee: String?, note: String?) = TransactionEntity(
        kind = TxKind.SPENDING,
        amountMinor = 4_000,
        accountId = 1,
        inflow = false,
        occurredAt = 1_700_000_000_000,
        categoryGroup = CategoryGroup.DAILY,
        counterparty = payee,
        note = note,
        source = TxSource.MANUAL,
        createdAt = 1_700_000_000_000,
    )

    private fun sub(payee: String?, note: String?) =
        txSub(payment(payee, note), mapOf(1L to "Savings"), withTime = false)

    @Test
    fun `what a payment was for shows beside the app it was paid from`() {
        assertEquals("Slice", txTitle(payment("Slice", "Tea")))
        assertEquals("Daily · Tea · Savings", sub("Slice", "Tea"))
    }

    @Test
    fun `with no payee what it was for is the title and is not said twice`() {
        assertEquals("Tea", txTitle(payment(null, "Tea")))
        assertEquals("Daily · Savings", sub(null, "Tea"))
    }

    @Test
    fun `the label on a one-tap answer is not what the payment was for`() {
        assertEquals("Daily · Savings", sub("Slice", NudgeLog.NOTE))
        assertEquals("Payment", txTitle(payment(null, NudgeLog.NOTE)))
    }

    @Test
    fun `nothing typed leaves no gap`() {
        assertEquals("Daily · Savings", sub("Slice", null))
        assertEquals("Daily · Savings", sub("Slice", "  "))
    }

    @Test
    fun `a picked day moves the date and keeps the time`() {
        val picked = LocalDate.of(2026, 12, 20).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val moved = withPickedDate(1_700_000_000_000, picked)
        assertEquals(formatTime(1_700_000_000_000), formatTime(moved))
        assertEquals(picked, utcMidnightOf(moved))
    }
}
