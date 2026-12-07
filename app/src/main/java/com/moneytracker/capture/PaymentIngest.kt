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
import com.moneytracker.domain.text.AppSource
import com.moneytracker.domain.text.PaymentTextParser

sealed interface IngestResult {
    /** The app isn't linked to an account, or the screen wasn't about money. */
    data object Ignored : IngestResult

    /** Already recorded — the same screen was read twice, or the user typed it in first. */
    data class Duplicate(val existingId: Long) : IngestResult

    /** The payment the user had already typed in, now filled out with what the screen said. */
    data class MergedIntoManual(val txId: Long) : IngestResult

    /** Looked like money but no rule could read it. */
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
 * Turns the text read off a payment app's screen into at most one transaction.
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

    suspend fun fromApp(packageName: String, text: String, at: Long): IngestResult {
        if (text.isBlank()) return IngestResult.Ignored

        val linked = accounts.allSenders()
            .filter { AppSource.matches(it.senderId, packageName) }
            .map { it.accountId }
            .distinct()
        if (linked.isEmpty()) return IngestResult.Ignored

        val parsed = PaymentTextParser.parse(packageName, text, capture.activeRules())
            ?: return if (PaymentTextParser.looksFinancial(text)) {
                IngestResult.Unreadable(
                    capture.addReview(AppSource.link(packageName), text, at, "No rule matched this screen"),
                )
            } else {
                IngestResult.Ignored
            }

        // One app can feed two accounts (a card and a savings balance): the last four digits decide.
        val accountId = parsed.accountHint
            ?.let { hint ->
                linked.firstOrNull { id ->
                    accounts.byId(id)?.identifierHint?.takeIf { it.isNotBlank() }
                        ?.let { hint.endsWith(it) || it.endsWith(hint) } == true
                }
            }
            ?: linked.first()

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

        // The user may have recorded this at the till; fill that row in instead of adding another.
        Capture.manualMatch(candidate, nearby)?.let { typed ->
            val row = transactions.byId(typed.id)
            if (row != null) {
                transactions.save(
                    row.copy(
                        upiRef = parsed.upiRef ?: row.upiRef,
                        counterparty = row.counterparty ?: parsed.counterparty,
                        smsSender = AppSource.link(packageName),
                    ),
                )
                return IngestResult.MergedIntoManual(row.id)
            }
        }

        val pair = Capture.transferMatch(candidate, nearby)
        if (pair != null) {
            val existingRow = transactions.byId(pair.id)
            if (existingRow != null) {
                val fromAccountId = if (inflow) existingRow.accountId else accountId
                val toAccountId = if (inflow) accountId else existingRow.accountId
                val moveKind = Capture.inferMoveKind(
                    accounts.byId(fromAccountId)?.type,
                    accounts.byId(toAccountId)?.type,
                )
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
                source = TxSource.SCREEN,
                upiRef = parsed.upiRef,
                needsCategory = !autoClassified,
                smsSender = AppSource.link(packageName),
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
