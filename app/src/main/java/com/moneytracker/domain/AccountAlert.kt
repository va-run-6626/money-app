package com.moneytracker.domain

/** An account whose own rule has been crossed. */
data class TrippedAlert(
    val accountId: Long,
    val accountName: String,
    val balanceMinor: Long,
    val alertAtMinor: Long,
    val whenAbove: Boolean,
)

/**
 * A line you drew yourself.
 *
 * The app has opinions about plans and budgets, but this is not one of them: it is a threshold
 * a person set for their own reasons — "tell me once the card is past ₹3,500", "tell me once
 * Slice drops below ₹500" — and the only thing the app does with it is say so, once, plainly.
 *
 * It is deliberately not a credit limit, not a budget, and not derived from anything. Nothing
 * computes it, so nothing can argue with it.
 */
object AccountAlert {

    /**
     * @param balanceMinor what the account holds; for a card, what is owed on it.
     * @param whenAbove true for "tell me once it goes past", false for "once it drops below".
     */
    fun tripped(balanceMinor: Long, alertAtMinor: Long?, whenAbove: Boolean): Boolean {
        if (alertAtMinor == null) return false
        return if (whenAbove) balanceMinor >= alertAtMinor else balanceMinor <= alertAtMinor
    }

    /** How far past the line you are, or how far below it. Always positive. */
    fun distance(balanceMinor: Long, alertAtMinor: Long, whenAbove: Boolean): Long =
        if (whenAbove) balanceMinor - alertAtMinor else alertAtMinor - balanceMinor
}
