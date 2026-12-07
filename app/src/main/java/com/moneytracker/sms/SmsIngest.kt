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
import com.moneytracker.domain.sms.MerchantMatcher
import com.moneytracker.domain.sms.NotificationSource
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
        val autoClassified: Boolean = false,
    ) : IngestResult
}

/**
 * Turns one captured message into at most one transaction, whichever channel it arrived on: a bank
 * SMS, or a push notification from a payment app such as Slice, GPay or PhonePe. Both channels run
 * the same parser, dedupe, pairing and merchant rules, so a payment that arrives twice — once as a
 * bank SMS and once as the app's own push — is recognised as one payment.
 *
 * Everything here is decided by the pure rules in [SmsParser], [Capture], and [MerchantMatcher];
 * this class only talks to the database around them.
 */
class SmsIngest(
    private val accounts: AccountRepository,
    private val transactions: TransactionRepository,
    private val capture: CaptureRepository,
) {

    /** A bank SMS. [sender] is the message's originating address, e.g. `VM-HDFCBK`. */
    suspend fun handle(sender: String, body: String, receivedAt: Long): IngestResult {
        val linked = accounts.allSenders()
            .filter { SenderMatch.matches(it.senderId, sender) }
            .map { it.accountId }
        return ingest(
            parserSender = sender,
            sourceLabel = SenderMatch.normalize(sender),
            body = body,
            at = receivedAt,
            source = TxSource.SMS,
            linkedAccountIds = linked,
        )
    }

    /**
     * A notification posted by a payment app. [packageName] is the posting app, linked to an
     * account as `app:<package>`; [body] is its title and text already joined by
     * [NotificationSource.bodyFrom].
     */
    suspend fun handleNotification(
        packageName: String,
        body: String,
        postedAt: Long,
    ): IngestResult {
        val linked = accounts.allSenders()
            .filter { NotificationSource.matches(it.senderId, packageName) }
            .map { it.accountId }
        return ingest(
            parserSender = packageName,
            sourceLabel = NotificationSource.link(packageName),
            body = body,
            at = postedAt,
            source = TxSource.NOTIFICATION,
            linkedAccountIds = linked,
        )
    }

    /**
     * Text the user shared into the app from a payment app's receipt. There is no sender to match,
     * so the account is chosen by the user; everything else — parsing, dedupe against a payment the
     * bank already texted about, pairing and merchant rules — is identical.
     */
    suspend fun handleShared(text: String, sharedAt: Long, accountId: Long): IngestResult = ingest(
        parserSender = SHARE_SENDER,
        sourceLabel = SHARE_SENDER,
        body = text,
        at = sharedAt,
        source = TxSource.SHARED,
        linkedAccountIds = listOf(accountId),
        // The review inbox is for messages that arrived on their own; the user is standing right
        // here, so an unreadable share is reported to them instead of filed away.
        keepForReview = false,
    )

    private suspend fun ingest(
        parserSender: String,
        sourceLabel: String,
        body: String,
        at: Long,
        source: TxSource,
        linkedAccountIds: List<Long>,
        keepForReview: Boolean = true,
    ): IngestResult {
        if (body.isBlank()) return IngestResult.Ignored
        if (linkedAccountIds.isEmpty()) return IngestResult.Ignored

        val parsed = SmsParser.parse(parserSender, body, capture.activeRules())
        if (parsed == null) {
            return when {
                !keepForReview -> IngestResult.Unreadable(null)
                SmsParser.looksFinancial(body) -> IngestResult.Unreadable(
                    capture.addReview(sourceLabel, body, at, "No parser rule matched"),
                )
                else -> IngestResult.Ignored
            }
        }

        // Several accounts can share a source (card + savings at one bank): the last-4 decides.
        val candidates = linkedAccountIds.distinct()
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
            occurredAt = at,
            upiRef = parsed.upiRef,
        )

        val nearby = nearbyRows(candidate)
        Capture.duplicateOf(candidate, nearby)?.let { return IngestResult.Duplicate(it.id) }

        val pair = Capture.transferMatch(candidate, nearby)
        if (pair != null) {
            val existingRow = transactions.byId(pair.id)
            if (existingRow != null) {
                val fromAccountId = if (inflow) existingRow.accountId else accountId
                val toAccountId = if (inflow) accountId else existingRow.accountId
                val fromAccount = accounts.byId(fromAccountId)
                val toAccount = accounts.byId(toAccountId)
                val moveKind = Capture.inferMoveKind(fromAccount?.type, toAccount?.type)

                transactions.save(
                    existingRow.copy(
                        kind = TxKind.MOVE,
                        accountId = fromAccountId,
                        counterAccountId = toAccountId,
                        inflow = false,
                        moveKind = moveKind,
                        categoryGroup = null,
                        categoryId = null,
                        incomeKind = null,
                        needsCategory = false,
                        upiRef = existingRow.upiRef ?: parsed.upiRef,
                        note = existingRow.note ?: "Auto-paired transfer",
                    ),
                )
                transactions.linkTransfer(listOf(existingRow.id))
                return IngestResult.Captured(
                    txId = existingRow.id,
                    amountMinor = parsed.amountMinor,
                    inflow = false,
                    counterparty = parsed.counterparty ?: existingRow.counterparty,
                    pairedWith = existingRow.id,
                    autoClassified = true,
                )
            }
        }

        val learnedRule = MerchantMatcher.match(
            counterparty = parsed.counterparty,
            inflow = inflow,
            rules = capture.activeMerchantRules(),
        )

        val kind = learnedRule?.kind ?: if (inflow) TxKind.MONEY_IN else TxKind.SPENDING
        val autoClassified = learnedRule != null

        val txId = transactions.save(
            TransactionEntity(
                kind = kind,
                amountMinor = parsed.amountMinor,
                accountId = accountId,
                inflow = inflow,
                occurredAt = at,
                categoryGroup = if (kind == TxKind.SPENDING) learnedRule?.categoryGroup else null,
                categoryId = if (kind == TxKind.SPENDING) learnedRule?.categoryId else null,
                incomeKind = if (kind == TxKind.MONEY_IN) learnedRule?.incomeKind else null,
                counterparty = parsed.counterparty,
                note = null,
                source = source,
                upiRef = parsed.upiRef,
                needsCategory = !autoClassified,
                smsSender = sourceLabel,
                createdAt = MoneyClock.now(),
            ),
        )

        return IngestResult.Captured(
            txId = txId,
            amountMinor = parsed.amountMinor,
            inflow = inflow,
            counterparty = parsed.counterparty,
            autoClassified = autoClassified,
        )
    }

    private companion object {
        /** Stored in `smsSender` so a shared receipt is distinguishable from a bank message. */
        const val SHARE_SENDER = "share"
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
