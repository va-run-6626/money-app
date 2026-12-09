package com.moneytracker.domain

import com.moneytracker.domain.model.AccountType
import com.moneytracker.domain.model.MoveKind
import com.moneytracker.domain.model.TxKind
import com.moneytracker.domain.model.isOwed
import com.moneytracker.domain.model.isParked
import com.moneytracker.domain.model.isSpendable
import com.moneytracker.domain.text.Capture
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A deposit is the newest account type and the easiest to get wrong, because it is money you
 * own that you cannot spend. These pin down the three questions every screen asks of a type.
 */
class AccountTypeTest {

    @Test
    fun `only hub spend and cash are spendable`() {
        assertTrue(AccountType.HUB.isSpendable)
        assertTrue(AccountType.SPEND.isSpendable)
        assertTrue(AccountType.CASH.isSpendable)
        assertFalse("a deposit is not reachable today", AccountType.DEPOSIT.isSpendable)
        assertFalse("a card balance is a debt, not money", AccountType.CARD.isSpendable)
    }

    @Test
    fun `a deposit is parked and nothing else is`() {
        assertTrue(AccountType.DEPOSIT.isParked)
        AccountType.entries.filter { it != AccountType.DEPOSIT }.forEach {
            assertFalse(it.name, it.isParked)
        }
    }

    @Test
    fun `a card is the only type whose balance is owed`() {
        assertTrue(AccountType.CARD.isOwed)
        AccountType.entries.filter { it != AccountType.CARD }.forEach {
            assertFalse(it.name, it.isOwed)
        }
    }

    @Test
    fun `every type is exactly one of spendable parked or owed`() {
        AccountType.entries.forEach { type ->
            val count = listOf(type.isSpendable, type.isParked, type.isOwed).count { it }
            assertEquals("${type.name} must fall in exactly one bucket", 1, count)
        }
    }

    @Test
    fun `moving money into a deposit is saving`() {
        assertEquals(
            MoveKind.SAVED,
            Capture.inferMoveKind(AccountType.HUB, AccountType.DEPOSIT),
        )
    }

    @Test
    fun `paying the card still wins over every other rule`() {
        assertEquals(
            MoveKind.CARD_PAYMENT,
            Capture.inferMoveKind(AccountType.HUB, AccountType.CARD),
        )
    }

    @Test
    fun `a deposit balance behaves like any holding, not like a card`() {
        val deposit = AccountSnapshot(id = 1, type = AccountType.DEPOSIT, openingMinor = 55_000_00, openingAt = 0)
        val paidIn = TxLine(
            kind = TxKind.MOVE,
            amountMinor = 5_000_00,
            accountId = 9,
            counterAccountId = 1,
            inflow = false,
            occurredAt = 10,
        )
        assertEquals(60_000_00, BalanceCalculator.balance(deposit, listOf(paidIn)))
    }
}
