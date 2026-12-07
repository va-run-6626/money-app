package com.moneytracker.domain.text

import com.moneytracker.domain.model.Direction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class CaptureTest {

    private val t0 = 1_765_000_000_000L

    private fun candidate(
        accountId: Long = 1,
        amount: Long = 25_000,
        direction: Direction = Direction.DEBIT,
        at: Long = t0,
        ref: String? = null,
    ) = CaptureCandidate(accountId, amount, direction, at, ref)

    private fun existing(
        id: Long = 1,
        accountId: Long = 1,
        amount: Long = 25_000,
        inflow: Boolean = false,
        at: Long = t0,
        ref: String? = null,
        group: Long? = null,
    ) = ExistingTx(id, accountId, amount, inflow, at, ref, group)

    @Test
    fun `same UPI reference is the same payment however late the copy arrives`() {
        val rows = listOf(existing(ref = "412345678901", at = t0 - 86_400_000))
        val found = Capture.duplicateOf(candidate(ref = "412345678901"), rows)
        assertNotNull(found)
    }

    @Test
    fun `different UPI references are different payments even back to back`() {
        val rows = listOf(existing(ref = "111111111111"))
        assertNull(Capture.duplicateOf(candidate(ref = "222222222222", at = t0 + 1_000), rows))
    }

    @Test
    fun `without a reference, the five minute window decides`() {
        val rows = listOf(existing(at = t0))
        assertNotNull(Capture.duplicateOf(candidate(at = t0 + Capture.DEDUPE_WINDOW_MS), rows))
        assertNull(Capture.duplicateOf(candidate(at = t0 + Capture.DEDUPE_WINDOW_MS + 1), rows))
    }

    @Test
    fun `the window does not merge payments across accounts or directions`() {
        val rows = listOf(existing(accountId = 2))
        assertNull(Capture.duplicateOf(candidate(accountId = 1), rows))

        val credits = listOf(existing(inflow = true))
        assertNull(Capture.duplicateOf(candidate(direction = Direction.DEBIT), credits))
    }

    @Test
    fun `two identical teas five minutes apart are two payments, six minutes apart`() {
        val rows = listOf(existing(at = t0))
        val second = candidate(at = t0 + 6 * 60_000)
        assertNull(Capture.duplicateOf(second, rows))
    }

    @Test
    fun `a debit here and a credit there within thirty minutes is one transfer`() {
        val rows = listOf(existing(id = 5, accountId = 2, inflow = true, at = t0 + 10 * 60_000))
        val match = Capture.transferMatch(candidate(accountId = 1), rows)
        assertEquals(5L, match?.id)
    }

    @Test
    fun `pairing stops at the thirty minute edge`() {
        val inside = listOf(existing(accountId = 2, inflow = true, at = t0 + Capture.PAIR_WINDOW_MS))
        assertNotNull(Capture.transferMatch(candidate(), inside))

        val outside = listOf(existing(accountId = 2, inflow = true, at = t0 + Capture.PAIR_WINDOW_MS + 1))
        assertNull(Capture.transferMatch(candidate(), outside))
    }

    @Test
    fun `pairing ignores the same account and already paired legs`() {
        val sameAccount = listOf(existing(accountId = 1, inflow = true))
        assertNull(Capture.transferMatch(candidate(accountId = 1), sameAccount))

        val alreadyPaired = listOf(existing(accountId = 2, inflow = true, group = 99))
        assertNull(Capture.transferMatch(candidate(accountId = 1), alreadyPaired))
    }

    @Test
    fun `the closest candidate in time wins`() {
        val rows = listOf(
            existing(id = 1, accountId = 2, inflow = true, at = t0 + 20 * 60_000),
            existing(id = 2, accountId = 3, inflow = true, at = t0 + 2 * 60_000),
        )
        assertEquals(2L, Capture.transferMatch(candidate(), rows)?.id)
    }

    @Test
    fun `a late bank sms merges into the entry the user typed at the till`() {
        val typed = existing(id = 42, at = t0, ref = null).copy(manual = true)
        val smsTenMinutesLater = candidate(at = t0 + 10 * 60_000, ref = "412345678901")
        assertEquals(42L, Capture.manualMatch(smsTenMinutesLater, listOf(typed))?.id)
    }

    @Test
    fun `the merge window is generous but not unlimited`() {
        val typed = existing(id = 42, at = t0).copy(manual = true)
        assertNotNull(
            Capture.manualMatch(candidate(at = t0 + Capture.MANUAL_MERGE_WINDOW_MS), listOf(typed)),
        )
        assertNull(
            Capture.manualMatch(
                candidate(at = t0 + Capture.MANUAL_MERGE_WINDOW_MS + 1),
                listOf(typed),
            ),
        )
    }

    @Test
    fun `only hand-typed rows are merged into`() {
        val captured = existing(id = 43, at = t0) // came from an SMS, manual = false
        assertNull(Capture.manualMatch(candidate(at = t0 + 60_000), listOf(captured)))
    }

    @Test
    fun `a manual row that already has a reference is left alone`() {
        val typed = existing(id = 44, at = t0, ref = "111111111111").copy(manual = true)
        assertNull(Capture.manualMatch(candidate(at = t0 + 60_000, ref = "222222222222"), listOf(typed)))
    }

    @Test
    fun `a different amount or account is a different payment, not a merge`() {
        val typed = existing(id = 45, at = t0).copy(manual = true)
        assertNull(Capture.manualMatch(candidate(amount = 25_001, at = t0), listOf(typed)))
        assertNull(Capture.manualMatch(candidate(accountId = 9, at = t0), listOf(typed)))
    }

    @Test
    fun `the closest hand-typed row wins when two could match`() {
        val rows = listOf(
            existing(id = 1, at = t0 - 40 * 60_000).copy(manual = true),
            existing(id = 2, at = t0 - 3 * 60_000).copy(manual = true),
        )
        assertEquals(2L, Capture.manualMatch(candidate(at = t0), rows)?.id)
    }

    @Test
    fun `amounts must match exactly, to the paisa`() {
        val rows = listOf(existing(accountId = 2, amount = 25_001, inflow = true))
        assertNull(Capture.transferMatch(candidate(amount = 25_000), rows))
    }
}
