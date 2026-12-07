package com.moneytracker.domain.text

/**
 * Decides whether the text on a payment app's screen describes a payment that **has happened**.
 *
 * This is the most dangerous judgement in screen capture: the amount is on screen while the user
 * is still typing it, while they confirm it, and again if the payment fails. Recording any of those
 * would invent money movements that never occurred, so a completion word is required and anything
 * that smells of "not yet" or "went wrong" vetoes it.
 */
object ScreenGate {

    private val completed = Regex(
        "\\b(?:payment successful|transaction successful|transfer successful|successful|succeeded|" +
            "completed|complete|paid to|paid successfully|money sent|sent successfully|" +
            "debited from|credited to|payment of .{0,20} (?:was|is) successful)\\b",
        RegexOption.IGNORE_CASE,
    )

    private val notYetOrFailed = Regex(
        "\\b(?:failed|unsuccessful|declined|rejected|cancelled|canceled|pending|processing|" +
            "in progress|try again|retry|enter amount|enter upi|confirm payment|confirm and pay|" +
            "proceed to pay|pay now|request money|requesting|awaiting|scan any qr|select bank|" +
            "insufficient)\\b",
        RegexOption.IGNORE_CASE,
    )

    fun isCompletedPayment(text: String): Boolean =
        completed.containsMatchIn(text) && !notYetOrFailed.containsMatchIn(text)
}
