package com.moneytracker.domain.sms

/**
 * Indian bank SMS arrives from ids like `VM-HDFCBK`, `AD-SBIINB`, `JD-ICICIB-S`. The user links
 * the bank part ("HDFCBK"); these helpers make the match survive the operator prefix and suffix.
 */
object SenderMatch {

    fun normalize(raw: String): String = raw.trim().uppercase()

    /** `VM-HDFCBK-S` -> `HDFCBK`. Keeps the whole thing when there is nothing to strip. */
    fun core(raw: String): String {
        val upper = normalize(raw)
        val parts = upper.split('-').filter { it.isNotBlank() }
        if (parts.isEmpty()) return upper
        return parts.maxByOrNull { part -> part.count { it.isLetter() } } ?: upper
    }

    /** True when a linked sender id refers to the same bank as this message's sender. */
    fun matches(linked: String, incoming: String): Boolean {
        // `app:<package>` entries belong to the notification channel, never to SMS.
        if (NotificationSource.isAppSource(linked)) return false
        val a = normalize(linked)
        val b = normalize(incoming)
        if (a == b) return true
        val coreA = core(a)
        val coreB = core(b)
        return coreA == coreB || b.contains(coreA) || a.contains(coreB)
    }
}
