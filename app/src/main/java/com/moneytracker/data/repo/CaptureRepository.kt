package com.moneytracker.data.repo

import com.moneytracker.data.local.CaptureDao
import com.moneytracker.data.local.MerchantRuleEntity
import com.moneytracker.data.local.NeedsReviewEntity
import com.moneytracker.data.local.ParserRuleEntity
import com.moneytracker.data.local.ScanStateEntity
import com.moneytracker.domain.MoneyClock
import com.moneytracker.domain.model.CategoryGroup
import com.moneytracker.domain.model.IncomeKind
import com.moneytracker.domain.model.TxKind
import com.moneytracker.domain.text.MerchantMatcher
import com.moneytracker.domain.text.MerchantRule
import com.moneytracker.domain.text.PaymentTextParser
import com.moneytracker.domain.text.ParseRule
import kotlinx.coroutines.flow.Flow

class CaptureRepository(private val dao: CaptureDao) {

    val rules: Flow<List<ParserRuleEntity>> = dao.observeRules()
    val merchantRules: Flow<List<MerchantRuleEntity>> = dao.observeMerchantRules()
    val openReviews: Flow<List<NeedsReviewEntity>> = dao.observeOpenReviews()
    val openReviewCount: Flow<Int> = dao.observeOpenReviewCount()

    /**
     * Seeds the built-in patterns, and adds any that a later version introduced. Rules the user
     * wrote are never touched: only built-ins missing by label are inserted.
     */
    suspend fun seedDefaultRulesIfEmpty() {
        val existingLabels = dao.allRules().map { it.label }.toSet()
        PaymentTextParser.defaultRules().filter { it.label !in existingLabels }.forEach { rule ->
            dao.upsertRule(
                ParserRuleEntity(
                    label = rule.label,
                    sender = rule.sender,
                    regex = rule.regex,
                    priority = rule.priority,
                    builtIn = true,
                ),
            )
        }
    }

    suspend fun activeRules(): List<ParseRule> {
        val stored = dao.activeRules().map { it.toDomain() }
        return stored.ifEmpty { PaymentTextParser.defaultRules() }
    }

    suspend fun saveRule(rule: ParserRuleEntity): Long = dao.upsertRule(rule)

    suspend fun deleteRule(rule: ParserRuleEntity) = dao.deleteRule(rule)

    suspend fun activeMerchantRules(): List<MerchantRule> =
        dao.activeMerchantRules().map { it.toDomain() }

    suspend fun rememberMerchant(
        rawPattern: String,
        kind: TxKind,
        categoryGroup: CategoryGroup? = null,
        categoryId: Long? = null,
        incomeKind: IncomeKind? = null,
    ): Long? {
        val pattern = MerchantMatcher.normalize(rawPattern)
        if (pattern.isEmpty()) return null
        val existing = dao.merchantRuleByPattern(pattern)
        return dao.upsertMerchantRule(
            MerchantRuleEntity(
                id = existing?.id ?: 0,
                pattern = pattern,
                kind = kind,
                categoryGroup = categoryGroup,
                categoryId = categoryId,
                incomeKind = incomeKind,
                enabled = true,
                createdAt = existing?.createdAt ?: MoneyClock.now(),
            ),
        )
    }

    suspend fun deleteMerchantRule(rule: MerchantRuleEntity) = dao.deleteMerchantRule(rule)

    /** A financial-looking message that no rule could read. Never dropped. */
    suspend fun addReview(sender: String, body: String, receivedAt: Long, reason: String): Long? {
        if (dao.reviewExists(sender, body) > 0) return null
        return dao.addReview(
            NeedsReviewEntity(
                sender = sender,
                body = body,
                receivedAt = receivedAt,
                reason = reason,
            ),
        )
    }

    suspend fun resolveReview(id: Long, txId: Long?) =
        dao.resolveReview(id, MoneyClock.now(), txId)

    suspend fun lastScannedAt(): Long = dao.scanState()?.lastScannedAt ?: 0L

    suspend fun setLastScannedAt(at: Long) {
        val current = dao.scanState() ?: ScanStateEntity()
        dao.upsertScanState(current.copy(lastScannedAt = at))
    }

    suspend fun backfilledAt(): Long? = dao.scanState()?.backfilledAt

    suspend fun markBackfilled(at: Long) {
        val current = dao.scanState() ?: ScanStateEntity()
        dao.upsertScanState(current.copy(backfilledAt = at))
    }

    private fun ParserRuleEntity.toDomain() = ParseRule(
        id = id,
        label = label,
        sender = sender,
        regex = regex,
        priority = priority,
    )

    private fun MerchantRuleEntity.toDomain() = MerchantRule(
        id = id,
        pattern = pattern,
        kind = kind,
        categoryGroup = categoryGroup,
        categoryId = categoryId,
        incomeKind = incomeKind,
        enabled = enabled,
    )
}
