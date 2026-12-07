package com.moneytracker.data.repo

import com.moneytracker.data.local.CaptureDao
import com.moneytracker.data.local.NeedsReviewEntity
import com.moneytracker.data.local.ParserRuleEntity
import com.moneytracker.data.local.ScanStateEntity
import com.moneytracker.domain.MoneyClock
import com.moneytracker.domain.sms.SmsParser
import com.moneytracker.domain.sms.SmsRule
import kotlinx.coroutines.flow.Flow

class CaptureRepository(private val dao: CaptureDao) {

    val rules: Flow<List<ParserRuleEntity>> = dao.observeRules()
    val openReviews: Flow<List<NeedsReviewEntity>> = dao.observeOpenReviews()
    val openReviewCount: Flow<Int> = dao.observeOpenReviewCount()

    /** Seeds the built-in patterns the first time, so parsing is never rule-less. */
    suspend fun seedDefaultRulesIfEmpty() {
        if (dao.ruleCount() > 0) return
        SmsParser.defaultRules().forEach { rule ->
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

    suspend fun activeRules(): List<SmsRule> {
        val stored = dao.activeRules().map { it.toDomain() }
        return stored.ifEmpty { SmsParser.defaultRules() }
    }

    suspend fun saveRule(rule: ParserRuleEntity): Long = dao.upsertRule(rule)

    suspend fun deleteRule(rule: ParserRuleEntity) = dao.deleteRule(rule)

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

    private fun ParserRuleEntity.toDomain() = SmsRule(
        id = id,
        label = label,
        sender = sender,
        regex = regex,
        priority = priority,
    )
}
