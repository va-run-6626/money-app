package com.moneytracker.v1.ui

import com.moneytracker.v1.domain.AccountKind
import com.moneytracker.v1.domain.EntryType
import com.moneytracker.v1.domain.SpendGroup
import kotlinx.serialization.Serializable

enum class Screen { SETUP_HAVE, SETUP_OWE, HOME, BALANCES, LOANS, ENTRIES, ENTRY, LOAN, FIX, VALUE, SHEET, NUDGE }

@Serializable
data class SetupAccount(val kind: AccountKind, val name: String = "", val amount: String = "")

@Serializable
data class SetupLoan(val name: String = "", val total: String = "", val paid: String = "")

@Serializable
data class SetupForm(
    val accounts: List<SetupAccount> = listOf(
        SetupAccount(AccountKind.BANK, "SBI"),
        SetupAccount(AccountKind.BANK, "Slice"),
        SetupAccount(AccountKind.INVESTMENT, "Groww"),
        SetupAccount(AccountKind.INVESTMENT, "EPF"),
        SetupAccount(AccountKind.CARD, "Slice card"),
    ),
    val loans: List<SetupLoan> = listOf(SetupLoan()),
)

/** An [id] of zero, here and below, is something not saved yet. [day] is a day count, so it can be kept. */
@Serializable
data class EntryForm(
    val id: Long = 0,
    val type: EntryType = EntryType.OUT,
    val amount: String = "",
    val from: Long? = null,
    val to: Long? = null,
    val loan: Long? = null,
    val note: String = "",
    val day: Long = 0,
    val group: SpendGroup = SpendGroup.DAILY,
)

@Serializable
data class LoanForm(
    val id: Long = 0,
    val name: String = "",
    val total: String = "",
    val paid: String = "",
    val into: Long? = null,
)

@Serializable
data class FixForm(
    val id: Long = 0,
    val kind: AccountKind = AccountKind.BANK,
    val name: String = "",
    val amount: String = "",
    /** Only an amount the person typed can change a balance; renaming must not. */
    val amountTyped: Boolean = false,
)

/**
 * Where the person is and what they have half typed. It is kept when Android closes the app in the
 * background, which happens while balances are being copied from the bank's own app.
 */
@Serializable
data class UiState(
    val screen: Screen = Screen.HOME,
    val from: Screen = Screen.HOME,
    val error: String? = null,
    val toast: String? = null,
    /** Delete was tapped once. The second tap deletes. */
    val sure: Boolean = false,
    val setup: SetupForm = SetupForm(),
    val entry: EntryForm = EntryForm(),
    val loan: LoanForm = LoanForm(),
    val fix: FixForm = FixForm(),
    val viewing: Long = 0,
    val link: String = "",
)
