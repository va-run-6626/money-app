package com.moneytracker.domain.text

import com.moneytracker.domain.Money
import com.moneytracker.domain.model.Direction

/** A parser rule as the DB stores it, reduced to what parsing needs. */
data class ParseRule(
    val id: Long,
    val label: String,
    /** null means "try this for any linked sender". */
    val sender: String?,
    val regex: String,
    val priority: Int = 100,
)

/** Everything a single message yielded. Unknown fields stay null rather than being guessed. */
data class ParsedSms(
    val amountMinor: Long,
    val direction: Direction,
    val accountHint: String? = null,
    val counterparty: String? = null,
    val upiRef: String? = null,
    val availableBalanceMinor: Long? = null,
    val ruleId: Long? = null,
    val ruleLabel: String? = null,
)

/**
 * Rule-based SMS reader. A rule only has to find the **amount** (named group `amount`); it may also
 * supply `dir`, `party`, `hint`, `ref` and `bal`. Anything a rule leaves out is filled in by the
 * generic extractors below, so one weak rule still produces a usable payment.
 *
 * Pure Kotlin on purpose: no Android imports, so every pattern is unit-tested on the JVM.
 */
object PaymentTextParser {

    private const val AMOUNT = "[\\d,]+(?:\\.\\d{1,2})?"

    private val DEBIT_WORDS = listOf(
        "debited", "debit", "spent", "paid", "withdrawn", "sent", "deducted", "purchase",
        "transfer", "transferred",
    )
    private val CREDIT_WORDS = listOf(
        "credited", "credit", "received", "deposited", "refund", "reversed", "added",
    )

    /** Word-bounded so "drive" never reads as DR and "scredit" never reads as credit. */
    private val debitPattern = Regex(
        "\\b(?:${DEBIT_WORDS.joinToString("|")}|dr)\\b",
        RegexOption.IGNORE_CASE,
    )
    private val creditPattern = Regex(
        "\\b(?:${CREDIT_WORDS.joinToString("|")}|cr)\\b",
        RegexOption.IGNORE_CASE,
    )

    /**
     * Payment-app notifications often say only "Payment of Rs.250 was successful". That is money
     * going out, but only when no proper credit word appears anywhere — "payment received" is a
     * credit, so this is consulted last.
     */
    private val weakDebitPattern = Regex("\\b(?:payment|purchase|txn)\\b", RegexOption.IGNORE_CASE)

    /**
     * "Payment of Rs.5,000 is due on the 5th" is a reminder, not a payment. The weak marker is
     * ignored when the text talks about money that has not moved yet; a proper verb such as
     * "debited" still wins, because that is a statement of fact.
     */
    private val futurePattern = Regex(
        "\\b(?:due|reminder|remind|overdue|scheduled|upcoming|pending|will\\s+be|pay\\s+now|autopay)\\b",
        RegexOption.IGNORE_CASE,
    )

    /** Fallbacks used when a rule does not capture the field itself. */
    private val refPattern = Regex(
        "(?:upi|ref|rrn|utr|txn|transaction)[\\s\u00B7]*(?:no\\.?|id|ref(?:erence)?)?[\\s:.#\u00B7-]*(?<ref>[0-9]{6,22})",
        RegexOption.IGNORE_CASE,
    )
    private val hintPattern = Regex(
        "(?:a/c|a/c no|ac|acct|account|card)[\\s.:no]*[xX*]*(?<hint>[0-9]{3,6})\\b",
        RegexOption.IGNORE_CASE,
    )
    /**
     * Receipts often print the account as "SBI XXXX1234" or "**** 5678", with no a/c keyword for
     * [hintPattern] to anchor on. Masking characters followed by digits are enough on their own.
     */
    private val maskedHintPattern = Regex(
        "[xX*\u2022]{2,}\\s*(?<hint>[0-9]{3,6})\\b",
    )

    private val partyPattern = Regex(
        "(?:\\bto\\b|\\bat\\b|\\bfrom\\b|\\bvpa\\b)[\\s\u00B7:]+" +
            "(?<party>[A-Za-z0-9][A-Za-z0-9 .&_@/-]{1,40}?)" +
            "(?=\\s*\u00B7|\\s+(?:on|ref|upi|avl|avail|bal|a/c|not|if|call|dated|completed|" +
            "successful|success|txn|transaction|paid|debited|credited)\\b|[.,;:\\n]|$)",
        RegexOption.IGNORE_CASE,
    )

    private val balPattern = Regex(
        "(?:avl|avail(?:able)?|clear|a/c)\\s*(?:bal|balance)[^0-9]{0,12}(?:rs\\.?|inr|\u20B9)?\\s*(?<bal>$AMOUNT)",
        RegexOption.IGNORE_CASE,
    )
    private val anyAmountPattern = Regex(
        "(?:rs\\.?|inr|\u20B9)\\s*(?<amount>$AMOUNT)",
        RegexOption.IGNORE_CASE,
    )

    /**
     * Generic Indian bank / UPI patterns, used until the user saves something better from the
     * Test parser screen. Lower priority number wins.
     */
    fun defaultRules(): List<ParseRule> = listOf(
        ParseRule(
            id = 0,
            label = "Amount then action (HDFC/SBI/ICICI style)",
            sender = null,
            priority = 10,
            regex = "(?:rs\\.?|inr|\u20B9)\\s*(?<amount>$AMOUNT)\\b[\\s\\S]{0,60}?" +
                "\\b(?<dir>debited|credited|spent|paid|withdrawn|sent|received|deposited)\\b",
        ),
        ParseRule(
            id = 0,
            label = "Action then amount",
            sender = null,
            priority = 20,
            regex = "\\b(?<dir>debited|credited|spent|paid|withdrawn|sent|received|deposited)\\b" +
                "[\\s\\S]{0,40}?(?:rs\\.?|inr|\u20B9)\\s*(?<amount>$AMOUNT)\\b",
        ),
        ParseRule(
            id = 0,
            label = "Amount after of/for (receipt with no currency symbol)",
            sender = null,
            priority = 95,
            // Receipts often read "Self transfer of 100" with the symbol missing or unrecognised.
            // An anchor word is required so reference numbers and dates are never mistaken for it.
            regex = "\\b(?:of|for|amount)\\b[\\s:\u00B7]*(?:rs\\.?|inr|\u20B9)?\\s*" +
                "(?<amount>[0-9][0-9,]*(?:\\.[0-9]{1,2})?)\\b",
        ),
        ParseRule(
            id = 0,
            label = "Amount only (payment app notification)",
            sender = null,
            priority = 90,
            regex = "(?:rs\\.?|inr|\u20B9)\\s*(?<amount>$AMOUNT)",
        ),
        ParseRule(
            id = 0,
            label = "UPI mandate / collect style",
            sender = null,
            priority = 30,
            regex = "(?<amount>$AMOUNT)\\s*(?:rs\\.?|inr|\u20B9)[\\s\\S]{0,40}?" +
                "\\b(?<dir>debited|credited|paid|received)\\b",
        ),
    )

    /**
     * Does this look like money moving, even if no rule could read it? Used to decide between
     * "ignore" and "put it in Needs review" — a financial-looking message is never dropped.
     */
    fun looksFinancial(body: String): Boolean {
        val hasAmount = anyAmountPattern.containsMatchIn(body) ||
            Regex("\\b$AMOUNT\\b").containsMatchIn(body)
        if (!hasAmount) return false
        val lower = body.lowercase()
        if ((DEBIT_WORDS + CREDIT_WORDS).any { lower.contains(it) }) return true
        return weakDebitPattern.containsMatchIn(body) && !futurePattern.containsMatchIn(body)
    }

    /** Direction of money in a block of text, for callers that found the amount themselves. */
    fun directionIn(body: String): Direction? = directionFrom(body)

    /** Tries each rule in priority order; the first one that yields an amount wins. */
    fun parse(sender: String, body: String, rules: List<ParseRule>): ParsedSms? {
        val applicable = rules
            .filter { it.sender == null || it.sender.equals(sender, ignoreCase = true) }
            .sortedBy { it.priority }
        for (rule in applicable) {
            val parsed = applyRule(rule, body) ?: continue
            return parsed
        }
        return null
    }

    private fun applyRule(rule: ParseRule, body: String): ParsedSms? {
        val regex = runCatching { Regex(rule.regex, RegexOption.IGNORE_CASE) }.getOrNull() ?: return null
        val match = regex.find(body) ?: return null
        val amount = Money.parse(match.groupOrNull("amount")) ?: return null
        if (amount <= 0) return null

        val direction = match.groupOrNull("dir")?.let(::directionOf)
            ?: directionFrom(body)
            ?: return null

        return ParsedSms(
            amountMinor = amount,
            direction = direction,
            accountHint = match.groupOrNull("hint")
                ?: hintPattern.find(body)?.groupOrNull("hint")
                ?: maskedHintPattern.find(body)?.groupOrNull("hint"),
            counterparty = match.groupOrNull("party")?.trim()?.trimEnd('.', ',', ';')
                ?: findParty(body),
            upiRef = match.groupOrNull("ref") ?: refPattern.find(body)?.groupOrNull("ref"),
            availableBalanceMinor = Money.parse(
                match.groupOrNull("bal") ?: balPattern.find(body)?.groupOrNull("bal"),
            ),
            ruleId = rule.id.takeIf { it != 0L },
            ruleLabel = rule.label,
        )
    }

    private fun directionOf(word: String): Direction? = when {
        debitPattern.matches(word.trim()) -> Direction.DEBIT
        creditPattern.matches(word.trim()) -> Direction.CREDIT
        else -> null
    }

    /**
     * Whole-message fallback, including the bare DR / CR markers some banks print.
     * Whichever marker appears first decides.
     */
    private fun directionFrom(body: String): Direction? {
        val debitAt = debitPattern.find(body)?.range?.first
        val creditAt = creditPattern.find(body)?.range?.first
        return when {
            debitAt == null && creditAt == null ->
                if (weakDebitPattern.containsMatchIn(body) && !futurePattern.containsMatchIn(body)) {
                    Direction.DEBIT
                } else {
                    null
                }
            creditAt == null -> Direction.DEBIT
            debitAt == null -> Direction.CREDIT
            debitAt <= creditAt -> Direction.DEBIT
            else -> Direction.CREDIT
        }
    }

    /**
     * "Rs.250 debited from a/c XX4521 to RAJU TEA STALL" must yield the shop, not the account.
     * Walk every candidate and take the first one that reads like a name rather than an account.
     */
    private fun findParty(body: String): String? = partyPattern.findAll(body)
        .mapNotNull { it.groupOrNull("party")?.trim()?.trimEnd('.', ',', ';', '-') }
        .firstOrNull { plausibleParty(it) }

    /** Words that follow "to"/"from" in receipt furniture rather than naming a payee. */
    private val notAPayee = setOf(
        "receipt", "payment", "payments", "account", "bank", "card", "wallet", "balance",
        "your account", "the app", "money", "upi", "transaction", "date", "time", "share",
    )

    private fun plausibleParty(value: String): Boolean {
        val lower = value.lowercase().trim()
        val accountish = listOf("a/c", "ac ", "acct", "account", "card", "bank ")
        if (accountish.any { lower.startsWith(it) }) return false
        if (lower in notAPayee) return false
        // A payee is a name, not a phrase: "the screenshot", "the app", "the bank".
        if (lower.startsWith("the ")) return false
        // A masked account number such as XX4521 is not a payee.
        return value.count { it.isLetter() && !it.equals('x', ignoreCase = true) } >= 3
    }

    private fun MatchResult.groupOrNull(name: String): String? =
        runCatching { groups[name]?.value }.getOrNull()?.takeIf { it.isNotBlank() }
}
