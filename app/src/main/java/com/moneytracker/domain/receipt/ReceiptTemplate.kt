package com.moneytracker.domain.receipt

/**
 * How one app lays out its receipt.
 *
 * A template only applies when one of its [signatures] appears, so a misread receipt falls back to
 * the generic reader rather than being forced through the wrong shape.
 */
data class ReceiptTemplate(
    val id: String,
    val appLabel: String,
    val signatures: List<Regex>,
    val amount: FieldRule,
    val payee: FieldRule? = null,
    val reference: FieldRule? = null,
    val accountHint: FieldRule? = null,
) {
    fun matches(text: String): Boolean = signatures.any { it.containsMatchIn(text) }
}

object ReceiptTemplates {

    private const val NUMBER = "[0-9][0-9,]*(?:\\.[0-9]{1,2})?"
    private val amountAnywhere = Regex("(?:₹|rs\\.?|inr)\\s*($NUMBER)", RegexOption.IGNORE_CASE)
    private val bareNumber = Regex("^\\s*(?:₹|rs\\.?|inr)?\\s*($NUMBER)\\s*$", RegexOption.IGNORE_CASE)
    private val maskedDigits = Regex("[xX*•]{2,}\\s*([0-9]{3,6})")

    /** Google Pay: a big ₹ figure at the top, then a labelled detail list underneath. */
    private val googlePay = ReceiptTemplate(
        id = "gpay",
        appLabel = "Google Pay",
        signatures = listOf(
            Regex("google pay", RegexOption.IGNORE_CASE),
            Regex("google transaction id", RegexOption.IGNORE_CASE),
        ),
        amount = FieldRule.Fallback(
            listOf(
                FieldRule.LargestTextIn(Band.UPPER_HALF, bareNumber),
                FieldRule.LargestTextIn(Band.WHOLE, amountAnywhere),
                FieldRule.FirstMatching(amountAnywhere),
            ),
        ),
        payee = FieldRule.Fallback(
            listOf(
                FieldRule.SameLineAfter(Regex("^\\s*(?:paid to|to)\\s*:\\s*", RegexOption.IGNORE_CASE)),
                FieldRule.LineBelow(Regex("^\\s*(?:paid to|to)\\s*:?\\s*$", RegexOption.IGNORE_CASE)),
                FieldRule.SameLineAfter(Regex("\\bto\\b\\s+", RegexOption.IGNORE_CASE)),
            ),
        ),
        reference = FieldRule.Fallback(
            listOf(
                FieldRule.SameLineAfter(Regex("UPI transaction ID\\s*:?\\s*", RegexOption.IGNORE_CASE)),
                FieldRule.LineBelow(Regex("UPI transaction ID", RegexOption.IGNORE_CASE)),
                FieldRule.FirstMatching(Regex("\\b([0-9]{12})\\b")),
            ),
        ),
        // "State Bank of India 4415" — the bank line carries the last four digits.
        accountHint = FieldRule.Fallback(
            listOf(
                FieldRule.FirstMatching(Regex("bank[^0-9]{0,20}([0-9]{4})\\b", RegexOption.IGNORE_CASE)),
                FieldRule.FirstMatching(maskedDigits),
            ),
        ),
    )

    /** Slice: a sentence headline — "Self transfer of 100" — with no rupee symbol at all. */
    private val slice = ReceiptTemplate(
        id = "slice",
        appLabel = "Slice",
        signatures = listOf(Regex("\\bslice\\b", RegexOption.IGNORE_CASE)),
        amount = FieldRule.Fallback(
            listOf(
                FieldRule.FirstMatching(
                    Regex(
                        "(?:transfer|transferred|paid|spent|payment)\\s+(?:of\\s+)?(?:₹|rs\\.?)?\\s*($NUMBER)",
                        RegexOption.IGNORE_CASE,
                    ),
                ),
                FieldRule.LargestTextIn(Band.UPPER_HALF, bareNumber),
                FieldRule.FirstMatching(amountAnywhere),
            ),
        ),
        payee = FieldRule.Fallback(
            listOf(
                FieldRule.SameLineAfter(Regex("\\bto\\s+", RegexOption.IGNORE_CASE)),
                FieldRule.LineBelow(Regex("^\\s*to\\s*:?\\s*$", RegexOption.IGNORE_CASE)),
            ),
        ),
        reference = FieldRule.Fallback(
            listOf(
                FieldRule.SameLineAfter(Regex("UPI Transaction ID\\s*:?\\s*", RegexOption.IGNORE_CASE)),
                FieldRule.FirstMatching(Regex("\\b([0-9]{10,22})\\b")),
            ),
        ),
        accountHint = FieldRule.FirstMatching(maskedDigits),
    )

    /** PhonePe: "Paid to <name>" with the amount beside or above it. */
    private val phonePe = ReceiptTemplate(
        id = "phonepe",
        appLabel = "PhonePe",
        signatures = listOf(Regex("phonepe", RegexOption.IGNORE_CASE)),
        amount = FieldRule.Fallback(
            listOf(
                FieldRule.LargestTextIn(Band.UPPER_HALF, amountAnywhere),
                FieldRule.LargestTextIn(Band.UPPER_HALF, bareNumber),
                FieldRule.FirstMatching(amountAnywhere),
            ),
        ),
        payee = FieldRule.Fallback(
            listOf(
                FieldRule.SameLineAfter(Regex("paid to\\s+", RegexOption.IGNORE_CASE)),
                FieldRule.LineBelow(Regex("^\\s*paid to\\s*$", RegexOption.IGNORE_CASE)),
            ),
        ),
        reference = FieldRule.Fallback(
            listOf(
                FieldRule.SameLineAfter(Regex("transaction ID\\s*:?\\s*", RegexOption.IGNORE_CASE)),
                FieldRule.FirstMatching(Regex("\\b([A-Z0-9]{12,22})\\b")),
            ),
        ),
        accountHint = FieldRule.FirstMatching(maskedDigits),
    )

    /** No app recognised: look for a currency amount, biggest first. */
    val generic = ReceiptTemplate(
        id = ReceiptReading.GENERIC,
        appLabel = "Receipt",
        signatures = listOf(Regex(".")),
        amount = FieldRule.Fallback(
            listOf(
                FieldRule.LargestTextIn(Band.WHOLE, amountAnywhere),
                FieldRule.FirstMatching(amountAnywhere),
            ),
        ),
        payee = FieldRule.SameLineAfter(Regex("\\b(?:to|at)\\s+", RegexOption.IGNORE_CASE)),
        reference = FieldRule.FirstMatching(
            Regex("(?:ref|rrn|utr|txn|transaction)[^0-9]{0,12}([0-9]{6,22})", RegexOption.IGNORE_CASE),
        ),
        accountHint = FieldRule.FirstMatching(maskedDigits),
    )

    /** Checked in order; the generic one is not in this list, it is the fallback. */
    val ALL: List<ReceiptTemplate> = listOf(googlePay, slice, phonePe)
}
