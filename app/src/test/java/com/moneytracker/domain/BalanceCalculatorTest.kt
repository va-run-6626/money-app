package com.moneytracker.domain

import com.moneytracker.domain.model.AccountType
import com.moneytracker.domain.model.TxKind
import org.junit.Assert.assertEquals
import org.junit.Test

class BalanceCalculatorTest {

    private val opening = 1_000_000L // ₹10,000
    private val day1 = 1_765_000_000_000L
    private val day2 = day1 + 86_400_000

    private val hub = AccountSnapshot(1, AccountType.HUB, opening, day1)
    private val spend = AccountSnapshot(2, AccountType.SPEND, opening, day1)
    private val card = AccountSnapshot(3, AccountType.CARD, 0, day1)
    private val cash = AccountSnapshot(4, AccountType.CASH, 50_000, day1)

    private fun spending(account: Long, amount: Long, at: Long = day2) =
        TxLine(TxKind.SPENDING, amount, account, null, false, at)

    private fun move(from: Long, to: Long, amount: Long, at: Long = day2) =
        TxLine(TxKind.MOVE, amount, from, to, false, at)

    private fun moneyIn(account: Long, amount: Long, at: Long = day2) =
        TxLine(TxKind.MONEY_IN, amount, account, null, true, at)

    @Test
    fun `an account with no transactions is its opening balance`() {
        assertEquals(opening, BalanceCalculator.balance(spend, emptyList()))
    }

    @Test
    fun `spending lowers the account it was paid from`() {
        val txs = listOf(spending(spend.id, 25_000))
        assertEquals(opening - 25_000, BalanceCalculator.balance(spend, txs))
        assertEquals(opening, BalanceCalculator.balance(hub, txs))
    }

    @Test
    fun `a hub to spend move lowers hub and raises spend by the same amount`() {
        val txs = listOf(move(hub.id, spend.id, 200_000))
        assertEquals(opening - 200_000, BalanceCalculator.balance(hub, txs))
        assertEquals(opening + 200_000, BalanceCalculator.balance(spend, txs))
    }

    @Test
    fun `salary raises the hub`() {
        val txs = listOf(moneyIn(hub.id, 8_500_000))
        assertEquals(opening + 8_500_000, BalanceCalculator.balance(hub, txs))
    }

    @Test
    fun `card spending raises what is owed on the day it is charged`() {
        val txs = listOf(spending(card.id, 124_900))
        assertEquals(124_900, BalanceCalculator.balance(card, txs))
    }

    @Test
    fun `paying the card bill lowers hub and owed, and is not spending`() {
        val txs = listOf(
            spending(card.id, 124_900, day1),
            move(hub.id, card.id, 124_900, day2),
        )
        assertEquals(0L, BalanceCalculator.balance(card, txs))
        assertEquals(opening - 124_900, BalanceCalculator.balance(hub, txs))
    }

    @Test
    fun `a card purchase is never counted twice when the bill is paid`() {
        // ₹1,249 charged, then the bill paid: the hub is down ₹1,249 exactly once.
        val txs = listOf(
            spending(card.id, 124_900, day1),
            move(hub.id, card.id, 124_900, day2),
        )
        assertEquals(opening - 124_900, BalanceCalculator.balance(hub, txs))
    }

    @Test
    fun `saving and loan payments leave the hub`() {
        val txs = listOf(
            TxLine(TxKind.MOVE, 500_000, hub.id, null, false, day2),
            TxLine(TxKind.MOVE, 300_000, hub.id, null, false, day2),
        )
        assertEquals(opening - 800_000, BalanceCalculator.balance(hub, txs))
    }

    @Test
    fun `a settled pass through nets to zero`() {
        val txs = listOf(
            TxLine(TxKind.PASS_THROUGH, 60_000, spend.id, null, false, day1),
            TxLine(TxKind.PASS_THROUGH, 60_000, spend.id, null, true, day2),
        )
        assertEquals(opening, BalanceCalculator.balance(spend, txs))
    }

    @Test
    fun `an unsettled pass through still lowers the balance`() {
        val txs = listOf(TxLine(TxKind.PASS_THROUGH, 60_000, spend.id, null, false, day1))
        assertEquals(opening - 60_000, BalanceCalculator.balance(spend, txs))
    }

    @Test
    fun `adjustments are applied with their own sign`() {
        val up = listOf(TxLine(TxKind.ADJUSTMENT, 5_000, spend.id, null, false, day2))
        assertEquals(opening + 5_000, BalanceCalculator.balance(spend, up))

        val down = listOf(TxLine(TxKind.ADJUSTMENT, -5_000, spend.id, null, false, day2))
        assertEquals(opening - 5_000, BalanceCalculator.balance(spend, down))
    }

    @Test
    fun `a card adjustment moves what is owed in the direction given`() {
        val txs = listOf(TxLine(TxKind.ADJUSTMENT, 20_000, card.id, null, false, day2))
        assertEquals(20_000, BalanceCalculator.balance(card, txs))
    }

    @Test
    fun `anything before the opening date is ignored`() {
        val txs = listOf(spending(spend.id, 25_000, day1 - 1))
        assertEquals(opening, BalanceCalculator.balance(spend, txs))
    }

    @Test
    fun `a transaction exactly on the opening instant counts`() {
        val txs = listOf(spending(spend.id, 25_000, day1))
        assertEquals(opening - 25_000, BalanceCalculator.balance(spend, txs))
    }

    @Test
    fun `cash behaves like any other non card account`() {
        val txs = listOf(spending(cash.id, 10_000), moneyIn(cash.id, 2_000))
        assertEquals(50_000 - 10_000 + 2_000, BalanceCalculator.balance(cash, txs))
    }

    @Test
    fun `every account is computed in one pass`() {
        val txs = listOf(
            moneyIn(hub.id, 8_500_000, day1),
            move(hub.id, spend.id, 2_000_000, day1),
            spending(spend.id, 25_000, day2),
            spending(card.id, 124_900, day2),
        )
        val result = BalanceCalculator.balances(listOf(hub, spend, card, cash), txs)
        assertEquals(opening + 8_500_000 - 2_000_000, result[hub.id])
        assertEquals(opening + 2_000_000 - 25_000, result[spend.id])
        assertEquals(124_900L, result[card.id])
        assertEquals(50_000L, result[cash.id])
    }
}
