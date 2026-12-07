package com.moneytracker.domain

/**
 * Money is always a [Long] count of paise. Never Double, never Float.
 * Rendering uses Indian digit grouping: 1,00,000 — not 100,000.
 */
object Money {

    const val SYMBOL: String = "₹" // ₹

    /** `12345` -> `₹123.45`, `10000000` -> `₹1,00,000`. Paise shown only when non-zero. */
    fun format(minor: Long, withSymbol: Boolean = true, forcePaise: Boolean = false): String {
        val negative = minor < 0
        val abs = if (negative) -minor else minor
        val rupees = abs / 100
        val paise = (abs % 100).toInt()
        val sb = StringBuilder()
        if (negative) sb.append('-')
        if (withSymbol) sb.append(SYMBOL)
        sb.append(groupIndian(rupees))
        if (forcePaise || paise != 0) {
            sb.append('.').append((paise / 10)).append((paise % 10))
        }
        return sb.toString()
    }

    /** Same as [format] but always carries an explicit sign, for drift and differences. */
    fun formatSigned(minor: Long, withSymbol: Boolean = true): String =
        if (minor > 0) "+" + format(minor, withSymbol) else format(minor, withSymbol)

    /**
     * Reads user or SMS text into paise. Accepts `1,234`, `₹1,234.50`, `Rs.1234`, `INR 1234.5`.
     * Returns null when there is no amount to read. More than two decimals round half-up.
     */
    fun parse(input: String?): Long? {
        if (input == null) return null
        var s = input.trim()
        if (s.isEmpty()) return null
        var negative = false
        if (s.startsWith("-")) {
            negative = true
            s = s.substring(1)
        }
        s = s.removePrefix(SYMBOL)
            .replace("INR", "", ignoreCase = true)
            .replace("Rs.", "", ignoreCase = true)
            .replace("Rs", "", ignoreCase = true)
            .replace("₹", "")
            .replace(",", "")
            .replace(" ", "")
            .trim()
        if (s.isEmpty()) return null
        val dot = s.indexOf('.')
        val whole = if (dot < 0) s else s.substring(0, dot)
        val frac = if (dot < 0) "" else s.substring(dot + 1)
        if (whole.isEmpty() && frac.isEmpty()) return null
        if (whole.any { !it.isDigit() } || frac.any { !it.isDigit() }) return null
        val rupees = if (whole.isEmpty()) 0L else whole.toLongOrNull() ?: return null
        val paise = when {
            frac.isEmpty() -> 0L
            frac.length == 1 -> frac.toLong() * 10
            frac.length == 2 -> frac.toLong()
            else -> {
                val twoDigits = frac.substring(0, 2).toLong()
                if (frac[2] >= '5') twoDigits + 1 else twoDigits
            }
        }
        val total = rupees * 100 + paise
        return if (negative) -total else total
    }

    private fun groupIndian(rupees: Long): String {
        val digits = rupees.toString()
        if (digits.length <= 3) return digits
        val head = digits.substring(0, digits.length - 3)
        val tail = digits.substring(digits.length - 3)
        val sb = StringBuilder()
        var count = 0
        for (i in head.length - 1 downTo 0) {
            sb.append(head[i])
            count++
            if (count % 2 == 0 && i != 0) sb.append(',')
        }
        return sb.reverse().toString() + "," + tail
    }
}
