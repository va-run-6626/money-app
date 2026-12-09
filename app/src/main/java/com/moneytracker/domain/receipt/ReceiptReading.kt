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
    /**
     * The other plausible reading of the amount.
     *
     * Recognisers mangle the rupee sign into whatever is nearest: a real receipt for ₹40 came back
     * as `740`, and one for ₹679 as `T679`. When the sign turns into a digit the text alone cannot
     * say which reading is right, so both are offered and the user — who is holding the receipt —
     * decides with one tap.
     */
    val alternativeAmountMinor: Long? = null,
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
