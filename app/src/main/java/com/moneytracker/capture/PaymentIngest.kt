package com.moneytracker.capture

import com.moneytracker.data.local.TransactionEntity
import com.moneytracker.data.repo.AccountRepository
import com.moneytracker.data.repo.CaptureRepository
import com.moneytracker.data.repo.TransactionRepository
import com.moneytracker.domain.MoneyClock
import com.moneytracker.domain.model.Direction
import com.moneytracker.domain.model.TxKind
import com.moneytracker.domain.model.TxSource
import com.moneytracker.domain.text.Capture
import com.moneytracker.domain.text.CaptureCandidate
import com.moneytracker.domain.text.ExistingTx
import com.moneytracker.domain.text.MerchantMatcher

sealed interface IngestResult {
    /** The app isn't linked to an account, or the screen wasn't about money. */
    data object Ignored : IngestResult

    /** Already recorded — the same screen was read twice, or the user typed it in first. */
    data class Duplicate(val existingId: Long) : IngestResult

    /** The payment the user had already typed in, now filled out with what the screen said. */
    data class MergedIntoManual(val txId: Long) : IngestResult

    /** Looked like money but nothing readable came out of it. */
    data class Unreadable(val reviewId: Long?) : IngestResult

    data class Captured(
        val txId: Long,
        val amountMinor: Long,
        val inflow: Boolean,
        val counterparty: String?,
        val pairedWith: Long? = null,
        val autoClassified: Boolean = false,
    ) : IngestResult
}

/**
 * Turns a receipt the user shared into at most one transaction.
 *
 * Every decision is made by the pure rules in [PaymentTextParser], [Capture] and [MerchantMatcher];
 * this class only talks to the database around them. In particular it will **merge into** a row the
 * user typed by hand moments earlier rather than adding a second one, because a payment recorded
 * twice is worse than one recorded late.
 */
class PaymentIngest(
    private val accounts: AccountRepository,
    private val transactions: TransactionRepository,
    private val capture: CaptureRepository,
) {

    /**
     * Saves a receipt the user shared and confirmed, with whatever corrections they made. The
     * fields are taken as given rather than re-parsed, because the user had the receipt in front
     * of them and the parser did not.
     */
    suspend fun saveReceipt(
        amountMinor: Long,
        inflow: Boolean,
        payee: String?,
        reference: String?,
        accountId: Long,
        occurredAt: Long,
        sourceLabel: String,
    ): IngestResult {
        if (amountMinor <= 0) return IngestResult.Ignored

        val candidate = CaptureCandidate(
            accountId = accountId,
            amountMinor = amountMinor,
            direction = if (inflow) Direction.CREDIT else Direction.DEBIT,
            occurredAt = occurredAt,
            upiRef = reference,
        )
        val nearby = nearbyRows(candidate)

        Capture.duplicateOf(candidate, nearby)?.let { return IngestResult.Duplicate(it.id) }

        // The user may have recorded this at the till; fill that row in rather than adding another.
        Capture.manualMatch(candidate, nearby)?.let { typed ->
            transactions.byId(typed.id)?.let { row ->
                transactions.save(
                    row.copy(
                        upiRef = reference ?: row.upiRef,
                        counterparty = row.counterparty ?: payee,
                        smsSender = sourceLabel,
                    ),
                )
                return IngestResult.MergedIntoManual(row.id)
            }
        }

        val learned = MerchantMatcher.match(
            counterparty = payee,
            inflow = inflow,
            rules = capture.activeMerchantRules(),
        )
        val kind = learned?.kind ?: if (inflow) TxKind.MONEY_IN else TxKind.SPENDING

        val txId = transactions.save(
            TransactionEntity(
                kind = kind,
                amountMinor = amountMinor,
                accountId = accountId,
                inflow = inflow,
                occurredAt = occurredAt,
                categoryGroup = if (kind == TxKind.SPENDING) learned?.categoryGroup else null,
                categoryId = if (kind == TxKind.SPENDING) learned?.categoryId else null,
                incomeKind = if (kind == TxKind.MONEY_IN) learned?.incomeKind else null,
                counterparty = payee,
                source = TxSource.SHARED,
                upiRef = reference,
                needsCategory = learned == null,
                smsSender = sourceLabel,
                createdAt = MoneyClock.now(),
            ),
        )

        return IngestResult.Captured(
            txId = txId,
            amountMinor = amountMinor,
            inflow = inflow,
            counterparty = payee,
            autoClassified = learned != null,
        )
    }

    /** Rows close enough in time to matter for dedupe, pairing, or merging a hand-typed entry. */
    private suspend fun nearbyRows(candidate: CaptureCandidate): List<ExistingTx> {
        val reach = maxOf(Capture.PAIR_WINDOW_MS, Capture.MANUAL_MERGE_WINDOW_MS)
        val byRef = candidate.upiRef?.let { transactions.findByUpiRef(it) }
        val window = transactions.monthWindow(candidate.occurredAt - reach, candidate.occurredAt + reach)
        return (listOfNotNull(byRef) + window)
            .distinctBy { it.id }
            .map {
                ExistingTx(
                    id = it.id,
                    accountId = it.accountId,
                    amountMinor = it.amountMinor,
                    inflow = it.inflow,
                    occurredAt = it.occurredAt,
                    upiRef = it.upiRef,
                    transferGroupId = it.transferGroupId,
                    manual = it.source == TxSource.MANUAL,
                )
            }
    }
}
