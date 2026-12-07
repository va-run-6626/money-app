package com.moneytracker.domain.sms

import com.moneytracker.domain.model.AccountType
import com.moneytracker.domain.model.Direction
import com.moneytracker.domain.model.MoveKind

/** A payment read from SMS, before it becomes a row. */
data class CaptureCandidate(
    val accountId: Long,
    val amountMinor: Long,
    val direction: Direction,
    val occurredAt: Long,
    val upiRef: String? = null,
)

/** The parts of an existing transaction that dedupe and pairing care about. */
data class ExistingTx(
    val id: Long,
    val accountId: Long,
    val amountMinor: Long,
    val inflow: Boolean,
    val occurredAt: Long,
    val upiRef: String? = null,
    val transferGroupId: Long? = null,
)

/**
 * The two rules that keep the ledger honest when the same payment arrives twice, or when one
 * payment shows up as two messages from two of your own accounts.
 */
object Capture {

    /** Same account, amount and direction inside this window is the same payment. */
    const val DEDUPE_WINDOW_MS: Long = 5 * 60 * 1000

    /** A debit here and a credit there inside this window is one transfer between own accounts. */
    const val PAIR_WINDOW_MS: Long = 30 * 60 * 1000

    /**
     * The UPI reference number is identity when the bank prints one: same ref is the same payment,
     * and two different refs are two payments however close together they land. Without a ref,
     * fall back to account + amount + direction inside [DEDUPE_WINDOW_MS].
     */
    fun duplicateOf(candidate: CaptureCandidate, existing: List<ExistingTx>): ExistingTx? {
        val ref = candidate.upiRef
        if (!ref.isNullOrBlank()) {
            return existing.firstOrNull { it.upiRef.equals(ref, ignoreCase = true) }
        }
        return existing.firstOrNull { row ->
            row.accountId == candidate.accountId &&
                row.amountMinor == candidate.amountMinor &&
                row.inflow == (candidate.direction == Direction.CREDIT) &&
                row.upiRef.isNullOrBlank() &&
                kotlin.math.abs(row.occurredAt - candidate.occurredAt) <= DEDUPE_WINDOW_MS
        }
    }

    /**
     * The other leg of a move between the user's own accounts: same amount, opposite direction,
     * a different account, inside [PAIR_WINDOW_MS], and not already paired with something else.
     */
    fun transferMatch(candidate: CaptureCandidate, existing: List<ExistingTx>): ExistingTx? =
        existing
            .filter { row ->
                row.accountId != candidate.accountId &&
                    row.amountMinor == candidate.amountMinor &&
                    row.inflow != (candidate.direction == Direction.CREDIT) &&
                    row.transferGroupId == null &&
                    kotlin.math.abs(row.occurredAt - candidate.occurredAt) <= PAIR_WINDOW_MS
            }
            .minByOrNull { kotlin.math.abs(it.occurredAt - candidate.occurredAt) }

    /** Infers the move kind from the source and destination account types. */
    fun inferMoveKind(fromType: AccountType?, toType: AccountType?): MoveKind = when {
        toType == AccountType.CARD -> MoveKind.CARD_PAYMENT
        fromType == AccountType.HUB && toType == AccountType.SPEND -> MoveKind.HUB_TO_SPEND
        else -> MoveKind.OTHER_TRANSFER
    }
}
