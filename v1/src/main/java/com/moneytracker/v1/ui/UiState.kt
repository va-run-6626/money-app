package com.moneytracker.v1.ui

import com.moneytracker.v1.domain.AccountKind
import com.moneytracker.v1.domain.EntryType
import com.moneytracker.v1.domain.SpendGroup
import kotlinx.serialization.Serializable

enum class Screen { SETUP_HAVE, SETUP_OWE, HOME, BALANCES, LOANS, ENTRIES, ENTRY, LOAN, FIX, VALUE, SHEET, NUDGE, DAYS, BUDGET, BACKUP, CLOSE, DONE, RESULT, HIT }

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
    val income: String = "",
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

/** [days] holds the weekdays that differ, Monday as 1, each with what was typed for it. */
@Serializable
data class BudgetForm(val base: String = "", val days: Map<Int, String> = emptyMap(), val forFun: String = "", val income: String = "")

/** What the Days screen shows: a month, as its first day's count, and the picked day. */
@Serializable
data class DaysView(val month: Long = 0, val day: Long = 0, val year: Boolean = false)

/** What closing the day just did: the nights it covered, the level before it, and the months it ended. */
@Serializable
data class DoneView(val fresh: Int = 1, val was: Int = 1, val ends: List<Long> = emptyList())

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
    val budget: BudgetForm = BudgetForm(),
    val days: DaysView = DaysView(),
    val done: DoneView = DoneView(),
    /** The accounts tonight's check began with. An entry added half way must not drop one. */
    val checking: List<Long> = emptyList(),
)
