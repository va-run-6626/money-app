package com.moneytracker.sms

import com.moneytracker.data.local.TransactionEntity
import com.moneytracker.data.repo.AccountRepository
import com.moneytracker.data.repo.CaptureRepository
import com.moneytracker.data.repo.TransactionRepository
import com.moneytracker.domain.MoneyClock
import com.moneytracker.domain.model.Direction
import com.moneytracker.domain.model.TxKind
import com.moneytracker.domain.model.TxSource
import com.moneytracker.domain.sms.Capture
import com.moneytracker.domain.sms.CaptureCandidate
import com.moneytracker.domain.sms.ExistingTx
import com.moneytracker.domain.sms.SenderMatch
import com.moneytracker.domain.sms.SmsParser

sealed interface IngestResult {
    /** Sender isn't linked to an account, or the text isn't about money. */
    data object Ignored : IngestResult

    /** Already have this payment — the same SMS arrived twice, or receiver and scan overlapped. */
    data class Duplicate(val existingId: Long) : IngestResult

    /** Looked financial but no rule could read it. Kept verbatim for the review inbox. */
    data class Unreadable(val reviewId: Long?) : IngestResult

    data class Captured(
        val txId: Long,
        val amountMinor: Long,
        val inflow: Boolean,
        val counterparty: String?,
        val pairedWith: Long? = null,
    ) : IngestResult
}

/**
 * Turns one SMS into at most one transaction. Everything here is decided by the pure rules in
 * [SmsParser] and [Capture]; this class only talks to the database around them.
 */
class SmsIngest(
    private val accounts: AccountRepository,
    private val transactions: TransactionRepository,
    private val capture: CaptureRepository,
) {

    suspend fun handle(sender: String, body: String, receivedAt: Long): IngestResult {
        if (body.isBlank()) return IngestResult.Ignored

        val linked = accounts.allSenders().filter { SenderMatch.matches(it.senderId, sender) }
        if (linked.isEmpty()) return IngestResult.Ignored

        val parsed = SmsParser.parse(sender, body, capture.activeRules())
        if (parsed == null) {
            return if (SmsParser.looksFinancial(body)) {
                IngestResult.Unreadable(
                    capture.addReview(sender, body, receivedAt, "No parser rule matched"),
                )
            } else {
                IngestResult.Ignored
            }
        }

        // Several accounts can share a sender (card + savings at one bank): the last-4 decides.
        val candidates = linked.map { it.accountId }.distinct()
        val accountId = parsed.accountHint
            ?.let { hint ->
                candidates.firstOrNull { id ->
                    accounts.byId(id)?.identifierHint?.takeIf { it.isNotBlank() }
                        ?.let { hint.endsWith(it) || it.endsWith(hint) } == true
                }
            }
            ?: candidates.first()

        val inflow = parsed.direction == Direction.CREDIT
        val candidate = CaptureCandidate(
            accountId = accountId,
            amountMinor = parsed.amountMinor,
            direction = parsed.direction,
            occurredAt = receivedAt,
            upiRef = parsed.upiRef,
        )

        val nearby = nearbyRows(candidate)
        Capture.duplicateOf(candidate, nearby)?.let { return IngestResult.Duplicate(it.id) }

        val pair = Capture.transferMatch(candidate, nearby)
        val txId = transactions.save(
            TransactionEntity(
                kind = if (inflow) TxKind.MONEY_IN else TxKind.SPENDING,
                amountMinor = parsed.amountMinor,
                accountId = accountId,
                inflow = inflow,
                occurredAt = receivedAt,
                counterparty = parsed.counterparty,
                note = pair?.let { "Looks like a move between your own accounts" },
                source = TxSource.SMS,
                upiRef = parsed.upiRef,
                needsCategory = true,
                smsSender = SenderMatch.normalize(sender),
                createdAt = MoneyClock.now(),
            ),
        )

        if (pair != null) transactions.linkTransfer(listOf(txId, pair.id))

        return IngestResult.Captured(
            txId = txId,
            amountMinor = parsed.amountMinor,
            inflow = inflow,
            counterparty = parsed.counterparty,
            pairedWith = pair?.id,
        )
    }

    /** Rows close enough in time to matter for dedupe (±5 min) or pairing (±30 min). */
    private suspend fun nearbyRows(candidate: CaptureCandidate): List<ExistingTx> {
        val from = candidate.occurredAt - Capture.PAIR_WINDOW_MS
        val to = candidate.occurredAt + Capture.PAIR_WINDOW_MS
        val byRef = candidate.upiRef?.let { transactions.findByUpiRef(it) }
        val window = transactions.monthWindow(from, to)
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
                )
            }
    }
}
