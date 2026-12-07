package com.moneytracker.domain

import com.moneytracker.domain.model.AccountType
import com.moneytracker.domain.model.IncomeKind
import com.moneytracker.domain.model.MoveKind
import com.moneytracker.domain.model.TxKind

/** The parts of an account the balance maths needs. */
data class AccountSnapshot(
    val id: Long,
    val type: AccountType,
    /** For CARD this is the opening amount **owed**. */
    val openingMinor: Long,
    val openingAt: Long,
)

/** The parts of a transaction the balance maths needs. */
data class TxLine(
    val kind: TxKind,
    val amountMinor: Long,
    val accountId: Long,
    val counterAccountId: Long?,
    /** Money arrives in [accountId] when true. */
    val inflow: Boolean,
    val occurredAt: Long,
    /** Only set for spending; the plan maths groups by it, balances ignore it. */
    val categoryGroup: com.moneytracker.domain.model.CategoryGroup? = null,
    val incomeKind: IncomeKind? = null,
    val moveKind: MoveKind? = null,
)

/**
 * Expected balance for an account: opening balance plus everything that happened to it since
 * its opening date.
 *
 * One code path covers every account type. A transaction is a **debit** of the account it names
 * and a **credit** of the account it moves to. For a card, "balance" means **owed**, so a debit
 * raises it and a credit lowers it — which is why a card purchase increases owed on the day it is
 * charged, while paying the bill lowers both the hub and the card without being spending at all.
 */
object BalanceCalculator {

    fun balance(account: AccountSnapshot, transactions: List<TxLine>): Long {
        var total = account.openingMinor
        for (tx in transactions) {
            if (tx.occurredAt < account.openingAt) continue
            total += delta(account, tx)
        }
        return total
    }

    fun balances(
        accounts: List<AccountSnapshot>,
        transactions: List<TxLine>,
    ): Map<Long, Long> = accounts.associate { it.id to balance(it, transactions) }

    private fun delta(account: AccountSnapshot, tx: TxLine): Long {
        val card = account.type == AccountType.CARD
        var change = 0L

        if (tx.accountId == account.id) {
            change += when {
                // Reconcile adjustments are already signed in the direction the user confirmed.
                tx.kind == TxKind.ADJUSTMENT -> tx.amountMinor
                tx.inflow -> if (card) -tx.amountMinor else tx.amountMinor
                else -> if (card) tx.amountMinor else -tx.amountMinor
            }
        }

        // The far side of a move: money arriving is a credit, which on a card pays it down.
        if (tx.counterAccountId == account.id && tx.kind != TxKind.ADJUSTMENT) {
            change += if (card) -tx.amountMinor else tx.amountMinor
        }

        return change
    }
}
