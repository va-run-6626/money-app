package com.moneytracker.ui.onboarding

import com.moneytracker.domain.model.AccountType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Setup decides two things everything downstream depends on: which account becomes the hub,
 * and what the ledger starts from. Both are worth pinning down, because getting either wrong
 * is invisible until a month's figures are already wrong.
 */
class SetupStateTest {

    private fun draft(key: Long, name: String, kind: AccountKind, opening: String = "") =
        DraftAccount(key = key, name = name, kind = kind, opening = opening)

    private val sbi = draft(1, "SBI savings", AccountKind.BANK, "18,240")
    private val slice = draft(2, "Slice savings", AccountKind.WALLET, "6,120")
    private val cash = draft(3, "Cash in hand", AccountKind.CASH, "1,200")
    private val fd = draft(4, "FD and sweep", AccountKind.DEPOSIT, "55,000")

    private val filled = SetupState(
        name = "Varun",
        accounts = listOf(sbi, slice, cash, fd),
        hubKey = 1,
        spendKeys = setOf(2, 3),
        hasCard = true,
        card = DraftCard(name = "Slice card", limit = "30,000", owed = "7,480"),
    )

    @Test
    fun `the chosen account becomes the hub and the other bank becomes a spend account`() {
        assertEquals(AccountType.HUB, filled.typeFor(sbi))
        assertEquals(AccountType.SPEND, filled.typeFor(slice))
    }

    @Test
    fun `cash and deposits keep their own type whatever the roles say`() {
        assertEquals(AccountType.CASH, filled.typeFor(cash))
        assertEquals(AccountType.DEPOSIT, filled.typeFor(fd))
        val odd = filled.copy(hubKey = 4)
        assertEquals(AccountType.DEPOSIT, odd.typeFor(fd))
    }

    @Test
    fun `spendable counts the hub, the spend account and cash, and nothing else`() {
        assertEquals(25_560_00, filled.spendableMinor)
        assertEquals(7_480_00, filled.owedMinor)
    }

    @Test
    fun `a blank opening balance counts as zero rather than blocking the step`() {
        val blank = filled.copy(
            step = STEP_BALANCES,
            accounts = listOf(sbi.copy(opening = ""), slice, cash, fd),
        )
        assertEquals(7_320_00, blank.spendableMinor)
        assertTrue(blank.canContinue)
    }

    @Test
    fun `an opening balance that is not a number blocks the step`() {
        val bad = filled.copy(
            step = STEP_BALANCES,
            accounts = listOf(sbi.copy(opening = "about twenty thousand"), slice, cash, fd),
        )
        assertFalse(bad.canContinue)
    }

    @Test
    fun `the name is required before leaving the first screen`() {
        assertFalse(SetupState(step = STEP_SIGN_IN).canContinue)
        assertTrue(SetupState(step = STEP_SIGN_IN, name = "Varun").canContinue)
    }

    @Test
    fun `at least one spendable account is required, a deposit alone is not enough`() {
        val depositOnly = SetupState(step = STEP_ACCOUNTS, accounts = listOf(fd))
        assertFalse(depositOnly.canContinue)
        assertTrue(depositOnly.copy(accounts = listOf(fd, cash)).canContinue)
    }

    @Test
    fun `roles need a hub when there is a bank, and at least one spend account`() {
        assertFalse(filled.copy(step = STEP_ROLES, hubKey = null).canContinue)
        assertFalse(filled.copy(step = STEP_ROLES, spendKeys = emptySet()).canContinue)
        assertTrue(filled.copy(step = STEP_ROLES).canContinue)
    }

    @Test
    fun `with only cash there is no hub to choose, so the roles step does not ask for one`() {
        val cashOnly = SetupState(step = STEP_ROLES, accounts = listOf(cash), spendKeys = setOf(3))
        assertTrue(cashOnly.roleCandidates.isEmpty())
        assertTrue(cashOnly.canContinue)
    }

    @Test
    fun `the card step needs an answer, and a yes needs a name and a limit`() {
        val unanswered = filled.copy(step = STEP_CARD, hasCard = null)
        assertFalse(unanswered.canContinue)
        assertTrue(unanswered.copy(hasCard = false).canContinue)
        val noLimit = filled.copy(step = STEP_CARD, card = DraftCard(name = "Slice card"))
        assertFalse(noLimit.canContinue)
        assertTrue(filled.copy(step = STEP_CARD).canContinue)
    }

    @Test
    fun `without a card nothing is owed`() {
        assertEquals(0L, filled.copy(hasCard = false).owedMinor)
    }
}
