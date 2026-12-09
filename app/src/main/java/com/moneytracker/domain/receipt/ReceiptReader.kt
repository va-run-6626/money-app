package com.moneytracker.domain.receipt

import com.moneytracker.domain.text.ParseRule
import com.moneytracker.domain.text.PaymentTextParser

/**
 * Turns a recognised receipt into fields.
 *
 * Today this is the generic reader: flatten the layout and run the text rules over it. Templates
 * that use the layout — "the amount is the tallest line in the top third" — plug in here next,
 * and fall back to this when no template recognises the receipt.
 */
object ReceiptReader {

    fun read(snapshot: OcrSnapshot, rules: List<ParseRule>): ReceiptReading {
        val body = snapshot.flatten()
        val parsed = PaymentTextParser.parse(ReceiptReading.GENERIC, body, rules)
        return ReceiptReading(
            templateId = ReceiptReading.GENERIC,
            appLabel = "Receipt",
            amountMinor = parsed?.amountMinor,
            direction = parsed?.direction,
            payee = parsed?.counterparty,
            reference = parsed?.upiRef,
            accountHint = parsed?.accountHint,
        )
    }
}
