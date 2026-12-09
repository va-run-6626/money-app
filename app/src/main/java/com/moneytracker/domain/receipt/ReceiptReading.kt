package com.moneytracker.domain.receipt

import com.moneytracker.domain.model.Direction

/**
 * What a receipt yielded, and — just as important — what it did not.
 *
 * A receipt that is missing its amount because the screenshot was cropped must say so, rather than
 * silently reading nothing. That was the exact failure with the Google Pay details pane.
 */
data class ReceiptReading(
    val templateId: String,
    val appLabel: String,
    val amountMinor: Long? = null,
    val direction: Direction? = null,
    val payee: String? = null,
    val reference: String? = null,
    val accountHint: String? = null,
    val occurredAt: Long? = null,
) {
    val missing: List<String>
        get() = buildList {
            if (amountMinor == null) add("amount")
            if (direction == null) add("direction")
            if (payee.isNullOrBlank()) add("payee")
        }

    val usable: Boolean get() = amountMinor != null && amountMinor > 0 && direction != null

    companion object {
        const val GENERIC = "generic"
    }
}
