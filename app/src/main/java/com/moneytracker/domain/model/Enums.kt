package com.moneytracker.domain.model

/**
 * Hub holds salary and pays out; spend is daily money; card balance means amount owed;
 * deposit is money you own but cannot spend today — an FD, a sweep, a recurring deposit.
 */
enum class AccountType { HUB, SPEND, CARD, CASH, DEPOSIT }

/** Money you could spend today. A card is a debt, and a deposit is not reachable. */
val AccountType.isSpendable: Boolean
    get() = this == AccountType.HUB || this == AccountType.SPEND || this == AccountType.CASH

/** Money you own that is not spendable today: it counts towards net worth and nothing else. */
val AccountType.isParked: Boolean
    get() = this == AccountType.DEPOSIT

/** The one type whose balance means a debt rather than a holding. */
val AccountType.isOwed: Boolean
    get() = this == AccountType.CARD

/** A transaction is exactly one of these. */
enum class TxKind { SPENDING, PASS_THROUGH, MOVE, MONEY_IN, ADJUSTMENT }

/** Spending groups. One-off is planned at zero by definition. */
enum class CategoryGroup { DAILY, FUN, BILLS, ONE_OFF }

/** Moves are never spending. */
enum class MoveKind { HUB_TO_SPEND, CARD_PAYMENT, SAVED, LOAN_PAYMENT, OTHER_TRANSFER }

enum class IncomeKind { SALARY, REFUND, OTHER_INCOME }

/** Where a transaction came from. NOTIFICATION is a payment app's push, not a bank SMS. */
enum class TxSource { SCREEN, SMS, NOTIFICATION, SHARED, MANUAL, ADJUSTMENT }

/** Direction of money as read from an SMS. */
enum class Direction { DEBIT, CREDIT }

/** How a recurring bill repeats. */
enum class BillSchedule { DAY_OF_MONTH, EVERY_N_DAYS }

/** Whether salary lands on a fixed day or inside a flexible date window (e.g. 13th–20th). */
enum class SalaryMode { FIXED, WINDOW }

/** When a planned move triggers. */
enum class MoveAnchor { FIXED_DAY, ON_SALARY_DAY, SALARY_PLUS_DAYS }
