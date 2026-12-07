package com.moneytracker.domain.sms

/**
 * Text recognition hands back a receipt as a pile of separate lines — the amount on one, "Paid to"
 * on another, the payee on a third. The parser reads one string, so the lines are joined with a
 * visible separator that the parser also treats as a boundary, which stops a payee from swallowing
 * the words that follow it.
 */
object ReceiptText {

    const val SEPARATOR: String = " · "

    /** Lines a payment receipt always has but that say nothing about the payment. */
    private val NOISE = listOf(
        "share", "shareable", "download", "help", "contact support", "rate this",
        "view details", "done", "back", "close", "split expense", "repeat payment",
    )

    fun flatten(lines: List<String>): String = lines
        .map { it.replace('\n', ' ').replace(Regex("\\s+"), " ").trim() }
        .filter { it.isNotEmpty() }
        .filterNot { line -> NOISE.any { line.equals(it, ignoreCase = true) } }
        .distinctBy { it.lowercase() }
        .joinToString(SEPARATOR)
}
