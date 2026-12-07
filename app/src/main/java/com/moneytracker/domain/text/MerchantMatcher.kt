package com.moneytracker.domain.text

import com.moneytracker.domain.model.CategoryGroup
import com.moneytracker.domain.model.IncomeKind
import com.moneytracker.domain.model.TxKind

data class MerchantRule(
    val id: Long = 0,
    val pattern: String,
    val kind: TxKind,
    val categoryGroup: CategoryGroup? = null,
    val categoryId: Long? = null,
    val incomeKind: IncomeKind? = null,
    val enabled: Boolean = true,
)

/**
 * Pure merchant auto-categorization matcher. Matches a transaction's counterparty against learned
 * patterns (case-insensitive substring), preferring the longest/most specific matching pattern.
 */
object MerchantMatcher {

    private val whitespace = Regex("\\s+")

    fun normalize(raw: String): String =
        raw.trim().replace(whitespace, " ").uppercase()

    fun match(
        counterparty: String?,
        inflow: Boolean,
        rules: List<MerchantRule>,
    ): MerchantRule? {
        val needle = counterparty?.let(::normalize)?.takeIf { it.isNotEmpty() } ?: return null
        return rules
            .asSequence()
            .filter { it.enabled }
            .filter { rule -> isDirectionCompatible(rule.kind, inflow) }
            .mapNotNull { rule ->
                val pat = normalize(rule.pattern)
                if (pat.isNotEmpty() && needle.contains(pat)) rule to pat.length else null
            }
            .maxByOrNull { it.second }
            ?.first
    }

    private fun isDirectionCompatible(kind: TxKind, inflow: Boolean): Boolean = when (kind) {
        TxKind.MONEY_IN -> inflow
        TxKind.SPENDING -> !inflow
        TxKind.PASS_THROUGH -> true
        TxKind.MOVE, TxKind.ADJUSTMENT -> false
    }
}
