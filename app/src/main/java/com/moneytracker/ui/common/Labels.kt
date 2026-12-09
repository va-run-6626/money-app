package com.moneytracker.ui.common

import com.moneytracker.domain.model.AccountType
import com.moneytracker.domain.model.CategoryGroup
import com.moneytracker.domain.model.IncomeKind
import com.moneytracker.domain.model.MoveKind
import com.moneytracker.domain.model.TxKind

/** Every user-facing name for a domain enum lives here, so wording stays consistent. */

fun CategoryGroup.label(): String = when (this) {
    CategoryGroup.DAILY -> "Daily"
    CategoryGroup.FUN -> "Fun"
    CategoryGroup.BILLS -> "Bills"
    CategoryGroup.ONE_OFF -> "One-off"
}

fun MoveKind.label(): String = when (this) {
    MoveKind.HUB_TO_SPEND -> "Hub → Spend"
    MoveKind.CARD_PAYMENT -> "Card payment"
    MoveKind.SAVED -> "Saved"
    MoveKind.LOAN_PAYMENT -> "Loan payment"
    MoveKind.OTHER_TRANSFER -> "Transfer"
}

fun IncomeKind.label(): String = when (this) {
    IncomeKind.SALARY -> "Salary"
    IncomeKind.REFUND -> "Refund"
    IncomeKind.OTHER_INCOME -> "Other income"
}

fun AccountType.label(): String = when (this) {
    AccountType.HUB -> "Hub"
    AccountType.SPEND -> "Spend"
    AccountType.CARD -> "Card"
    AccountType.CASH -> "Cash"
    AccountType.DEPOSIT -> "Deposit"
}

fun TxKind.label(): String = when (this) {
    TxKind.SPENDING -> "Spending"
    TxKind.PASS_THROUGH -> "Pass-through"
    TxKind.MOVE -> "Move"
    TxKind.MONEY_IN -> "Money in"
    TxKind.ADJUSTMENT -> "Adjustment"
}

/** Card balances mean "owed", so the Accounts screen says so. */
fun AccountType.balanceCaption(): String = when (this) {
    AccountType.CARD -> "owed"
    else -> "balance"
}
