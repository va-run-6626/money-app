package com.moneytracker.v1.domain

import kotlin.math.abs

/** Money is always a whole number of paise. It is typed and shown in rupees, grouped the Indian way. */
object Rupees {
    private const val MAX_RUPEE_DIGITS = 9

    /** `12345` is `₹123.45`, `10000000` is `₹1,00,000`, and less than zero starts with a minus. */
    fun show(paise: Long): String {
        val size = abs(paise)
        val rest = (size % 100).toInt()
        val tail = if (rest == 0) "" else "." + rest.toString().padStart(2, '0')
        return (if (paise < 0) "\u2212" else "") + "\u20B9" + group((size / 100).toString()) + tail
    }

    /** As [show], with a plus in front of a gain. */
    fun signed(paise: Long): String = (if (paise > 0) "+" else "") + show(paise)

    /** Keeps only what can be part of an amount, so the field never holds something unreadable. */
    fun clean(typed: String): String {
        val kept = typed.filter { it in '0'..'9' || it == '.' }
        val whole = kept.substringBefore('.').take(MAX_RUPEE_DIGITS)
        return if ('.' in kept) whole + "." + kept.substringAfter('.').replace(".", "").take(2) else whole
    }

    /** The paise in text that went through [clean]. Empty is zero. */
    fun read(typed: String): Long {
        val text = clean(typed)
        val whole = text.substringBefore('.').toLongOrNull() ?: 0
        val part = text.substringAfter('.', "").padEnd(2, '0').toLong()
        return whole * 100 + part
    }

    /** The text a field starts with, such as `1234.5` for 1,23,450 paise. Zero is an empty field. */
    fun forField(paise: Long): String = when {
        paise == 0L -> ""
        paise % 100 == 0L -> (paise / 100).toString()
        else -> "${paise / 100}." + (paise % 100).toString().padStart(2, '0')
    }

    fun group(digits: String): String {
        if (digits.length <= 3) return digits
        val head = digits.dropLast(3).reversed().chunked(2).joinToString(",").reversed()
        return head + "," + digits.takeLast(3)
    }
}
