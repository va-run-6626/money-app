package com.moneytracker.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.moneytracker.data.local.TransactionEntity
import com.moneytracker.domain.Money
import com.moneytracker.domain.MoneyClock
import com.moneytracker.domain.model.TxKind
import com.moneytracker.nudge.NudgeLog
import com.moneytracker.ui.design.LocalMoney
import java.time.format.DateTimeFormatter

/**
 * How one row of the ledger reads. Home and Activity show the same payment, so they say the
 * same things about it — the wording lives here rather than in either screen.
 */

private val timeFormat = DateTimeFormatter.ofPattern("HH:mm")

/**
 * What a payment was for, if anyone said. A one-tap answer to the nudge carries a note of its own,
 * [NudgeLog.NOTE], which says where the row came from and not what it was for.
 */
fun txWhatFor(tx: TransactionEntity): String? =
    tx.note?.trim()?.takeIf { it.isNotEmpty() && it != NudgeLog.NOTE }

fun txTitle(tx: TransactionEntity): String =
    tx.counterparty?.takeIf { it.isNotBlank() }
        ?: txWhatFor(tx)
        ?: when (tx.kind) {
            TxKind.MOVE -> "Move between your accounts"
            TxKind.MONEY_IN -> "Money in"
            TxKind.PASS_THROUGH -> "Paid for someone else"
            TxKind.ADJUSTMENT -> "Reconcile adjustment"
            TxKind.SPENDING -> "Payment"
        }

/**
 * The second line: what it was for, out of which account, and when. A payment the app had to
 * guess at says so first, because that is the one thing the row wants from you.
 */
fun txSub(
    tx: TransactionEntity,
    accountNames: Map<Long, String>,
    withTime: Boolean = true,
): String {
    val parts = mutableListOf<String>()
    when {
        tx.needsCategory -> parts += "needs a category"
        tx.kind == TxKind.MOVE -> parts += "a move, not spending"
        tx.kind == TxKind.ADJUSTMENT -> parts += "never counted as spending"
        tx.kind == TxKind.PASS_THROUGH -> parts += "not your spending"
        tx.kind == TxKind.MONEY_IN -> parts += tx.incomeKind?.label() ?: "money in"
        else -> tx.categoryGroup?.let { parts += it.label() }
    }
    // With no payee the note is already the title.
    if (!tx.counterparty.isNullOrBlank()) txWhatFor(tx)?.let { parts += it }
    accountNames[tx.accountId]?.let { parts += it }
    if (withTime) parts += MoneyClock.zoned(tx.occurredAt).format(timeFormat)
    return parts.joinToString(" · ")
}

/** Spending is negative, money coming back is positive, a move is neither. */
fun txAmount(tx: TransactionEntity): String = when (tx.kind) {
    TxKind.SPENDING -> "−" + Money.format(tx.amountMinor)
    TxKind.PASS_THROUGH, TxKind.MONEY_IN ->
        if (tx.inflow) "+" + Money.format(tx.amountMinor) else "−" + Money.format(tx.amountMinor)
    TxKind.MOVE -> Money.format(tx.amountMinor)
    TxKind.ADJUSTMENT -> Money.formatSigned(tx.amountMinor)
}

@Composable
fun txAmountColor(tx: TransactionEntity): Color {
    val palette = LocalMoney.current
    return when {
        tx.kind == TxKind.MOVE || tx.kind == TxKind.ADJUSTMENT -> palette.dim
        (tx.kind == TxKind.MONEY_IN || tx.kind == TxKind.PASS_THROUGH) && tx.inflow -> palette.good
        else -> palette.ink
    }
}

/** A move is money you still have, so it is never printed as loudly as money you spent. */
@Composable
fun txTitleColor(tx: TransactionEntity): Color {
    val palette = LocalMoney.current
    return if (tx.kind == TxKind.MOVE || tx.kind == TxKind.ADJUSTMENT) palette.muted else palette.ink
}

/** What a day of the ledger adds up to, counting only what you actually spent. */
fun daySpendMinor(rows: List<TransactionEntity>): Long =
    rows.filter { it.kind == TxKind.SPENDING }.sumOf { it.amountMinor }
