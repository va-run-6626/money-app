package com.moneytracker.domain.receipt

import com.moneytracker.domain.Money
import com.moneytracker.domain.model.Direction
import com.moneytracker.domain.text.ParseRule
import com.moneytracker.domain.text.PaymentTextParser

/**
 * Reads a receipt by its app's layout, falling back to plain text rules.
 *
 * The order matters. A template knows where to look and so can find an amount with no currency
 * symbol; the text rules know many phrasings but no geometry. Trying the template first and the
 * text second gets both, and failing both is reported honestly rather than guessed at.
 */
object ReceiptReader {

    /**
     * A ceiling of one crore. Nothing anybody pays from a phone exceeds this, and without it a
     * reference number read as digits becomes a preposterous amount.
     */
    private const val MAX_PLAUSIBLE_PAISE = 1_00_00_000_00L

    fun read(snapshot: OcrSnapshot, rules: List<ParseRule>): ReceiptReading {
        if (snapshot.isEmpty) {
            return ReceiptReading(ReceiptReading.GENERIC, "Receipt")
        }

        val flat = snapshot.flatten()
        val template = ReceiptTemplates.ALL.firstOrNull { it.matches(flat) }
            ?: ReceiptTemplates.generic

        val byTemplate = apply(template, snapshot, flat)
        if (byTemplate.usable) return byTemplate

        // The template did not find an amount: fall back to the text rules, which know far more
        // phrasings, and keep whatever the template did manage to pick up.
        val parsed = PaymentTextParser.parse(template.id, flat, rules)
        return byTemplate.copy(
            amountMinor = byTemplate.amountMinor ?: parsed?.amountMinor,
            direction = byTemplate.direction ?: parsed?.direction,
            payee = byTemplate.payee ?: cleanPayee(parsed?.counterparty),
            reference = byTemplate.reference ?: parsed?.upiRef,
            accountHint = byTemplate.accountHint ?: parsed?.accountHint,
        )
    }

    private fun apply(
        template: ReceiptTemplate,
        snapshot: OcrSnapshot,
        flat: String,
    ): ReceiptReading = ReceiptReading(
        templateId = template.id,
        appLabel = template.appLabel,
        amountMinor = amountHit(template, snapshot)?.value
            ?.let(Money::parse)
            ?.takeIf { it > 0 && it <= MAX_PLAUSIBLE_PAISE },
        alternativeAmountMinor = amountHit(template, snapshot)?.let(::mangledSignAlternative),
        direction = PaymentTextParser.directionIn(flat) ?: Direction.DEBIT.takeIf { looksPaid(flat) },
        payee = template.payee?.let { cleanPayee(FieldRules.apply(it, snapshot)) },
        reference = template.reference?.let { FieldRules.apply(it, snapshot) }?.takeIf { it.length >= 6 },
        accountHint = template.accountHint?.let { FieldRules.apply(it, snapshot) },
    )

    private fun amountHit(template: ReceiptTemplate, snapshot: OcrSnapshot): FieldHit? =
        FieldRules.find(template.amount, snapshot)

    private val currencyMark = Regex("[\u20B9\u20A8]|\\brs\\.?|\\binr\\b", RegexOption.IGNORE_CASE)

    /**
     * When the rupee sign is misread as a digit, the amount gains a leading digit that is not
     * really there: a receipt for ₹40 came back as `740`. If the sign is nowhere to be seen and
     * the number starts with a 7 — the digit ₹ is most often mistaken for — the reading without
     * it is offered as an alternative. Only ever offered, never applied: the text cannot say which
     * is right, and the user is looking at the receipt.
     */
    private fun mangledSignAlternative(hit: FieldHit): Long? {
        if (currencyMark.containsMatchIn(hit.sourceText)) return null
        val digits = hit.value.trim()
        if (digits.length < 2 || digits.first() != '7') return null
        return Money.parse(digits.drop(1))?.takeIf { it > 0 }
    }

    /** A receipt that says a payment succeeded, without naming the direction, is money going out. */
    private fun looksPaid(text: String): Boolean =
        Regex("\\b(?:successful|completed|transfer|sent)\\b", RegexOption.IGNORE_CASE)
            .containsMatchIn(text)

    /** Receipt furniture is not a payee. */
    private fun cleanPayee(raw: String?): String? {
        val value = raw?.trim()?.trim('·', ':', '-', ',', '.')?.replace(Regex("\\s+"), " ") ?: return null
        if (value.length < 2 || value.length > 48) return null
        val lower = value.lowercase()
        val furniture = listOf(
            "receipt", "payment", "account", "bank", "card", "details", "transaction",
            "upi", "self", "the ", "share", "completed", "successful", "powered",
        )
        if (furniture.any { lower == it.trim() || lower.startsWith(it) }) return null
        // Must read like a name, not a reference number or a masked account.
        if (value.count { it.isLetter() && !it.equals('x', ignoreCase = true) } < 2) return null
        return value
    }
}
