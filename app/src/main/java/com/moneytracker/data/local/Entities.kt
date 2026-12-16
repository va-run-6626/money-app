package com.moneytracker.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable
import com.moneytracker.domain.model.AccountType
import com.moneytracker.domain.model.BillSchedule
import com.moneytracker.domain.model.CategoryGroup
import com.moneytracker.domain.model.IncomeKind
import com.moneytracker.domain.model.MoveAnchor
import com.moneytracker.domain.model.MoveKind
import com.moneytracker.domain.model.SalaryMode
import com.moneytracker.domain.model.TxKind
import com.moneytracker.domain.model.TxSource

@Entity(tableName = "accounts")
@Serializable
data class AccountEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val type: AccountType,
    /** Last 4 digits or whatever fragment the bank prints in its SMS. */
    val identifierHint: String? = null,
    /** For CARD this is the opening amount owed. */
    val openingMinor: Long = 0,
    val openingAt: Long,
    /** The real credit limit a card was issued with. Nothing alerts on this. */
    val creditLimitMinor: Long? = null,
    /**
     * A line you drew yourself, and the only one the app will nag about. On a card that means
     * "tell me once I owe more than this"; on an account you spend from it means "tell me once
     * it drops below this". Null means you set no rule, and the app stays quiet.
     */
    val alertAtMinor: Long? = null,
    /** True for "above this", false for "below this". */
    val alertWhenAbove: Boolean = true,
    val archived: Boolean = false,
    val sortOrder: Int = 0,
)

@Entity(
    tableName = "sms_senders",
    indices = [Index("accountId"), Index(value = ["senderId", "accountId"], unique = true)],
    foreignKeys = [
        ForeignKey(
            entity = AccountEntity::class,
            parentColumns = ["id"],
            childColumns = ["accountId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
@Serializable
data class SmsSenderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val accountId: Long,
    /** Stored upper-case, e.g. HDFCBK, VM-SBIINB. */
    val senderId: String,
)

@Entity(tableName = "categories", indices = [Index("grp")])
@Serializable
data class CategoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "grp") val group: CategoryGroup,
    val name: String,
    val archived: Boolean = false,
    /** Drives the two one-tap actions on the "what was this?" notification. */
    val useCount: Int = 0,
)

@Entity(
    tableName = "transactions",
    indices = [
        Index("occurredAt"),
        Index("accountId"),
        Index(value = ["upiRef"], unique = true),
        Index("transferGroupId"),
        Index("needsCategory"),
    ],
)
@Serializable
data class TransactionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val kind: TxKind,
    /** Always positive, except ADJUSTMENT which carries its own sign. */
    val amountMinor: Long,
    /** The account this row is attached to. */
    val accountId: Long,
    /** Money comes INTO [accountId] when true (income, a pass-through repayment). */
    val inflow: Boolean = false,
    /** For MOVE: where the money lands. */
    val counterAccountId: Long? = null,
    val occurredAt: Long,
    @ColumnInfo(name = "categoryGrp") val categoryGroup: CategoryGroup? = null,
    val categoryId: Long? = null,
    val moveKind: MoveKind? = null,
    val incomeKind: IncomeKind? = null,
    val counterparty: String? = null,
    val note: String? = null,
    val source: TxSource,
    /** UPI reference number: the dedupe identity when the bank prints one. */
    val upiRef: String? = null,
    /** Both legs of a paired own-account transfer share this. */
    val transferGroupId: Long? = null,
    /** Captured from SMS but not yet told what it was for. */
    val needsCategory: Boolean = false,
    val smsSender: String? = null,
    val createdAt: Long,
    /** The lending this payment belongs to: money lent, money back, money borrowed or repaid. */
    val lendingId: Long? = null,
)

@Entity(tableName = "plan_settings")
@Serializable
data class PlanSettingsEntity(
    @PrimaryKey val id: Int = 1,
    val netSalaryMinor: Long = 0,
    val salaryDay: Int = 1,
    val salaryMode: SalaryMode = SalaryMode.FIXED,
    val salaryWindowStart: Int = 1,
    val salaryWindowEnd: Int = 1,
    val funPerMonthMinor: Long = 0,
)

@Entity(tableName = "plan_day_types")
@Serializable
data class DayTypeEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val amountMinor: Long,
)

/** weekday is [java.time.DayOfWeek.getValue]: 1 = Monday .. 7 = Sunday. */
@Entity(tableName = "plan_weekdays")
@Serializable
data class WeekdayMapEntity(
    @PrimaryKey val weekday: Int,
    val dayTypeId: Long?,
)

@Entity(tableName = "plan_bills", indices = [Index("accountId")])
@Serializable
data class BillEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val amountMinor: Long,
    val accountId: Long? = null,
    val schedule: BillSchedule = BillSchedule.DAY_OF_MONTH,
    val dayOfMonth: Int? = null,
    val everyNDays: Int? = null,
    val anchorAt: Long? = null,
    /** Utilities that cost more in peak months. */
    val peakAmountMinor: Long? = null,
    /** Comma separated month numbers, e.g. "4,5,6" for April..June. */
    val peakMonths: String? = null,
    val enabled: Boolean = true,
)

@Entity(tableName = "plan_moves")
@Serializable
data class PlannedMoveEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val label: String,
    val moveKind: MoveKind,
    val amountMinor: Long,
    val dayOfMonth: Int,
    val anchor: MoveAnchor = MoveAnchor.FIXED_DAY,
    val offsetDays: Int = 0,
    /** For CARD_PAYMENT moves: pay the card's current full owed balance on salary day. */
    val useFullCardOwed: Boolean = false,
    /** For FIXED_DAY moves like SIPs: shift to Monday if the day falls on a Sunday. */
    val shiftSundayToMonday: Boolean = false,
    val fromAccountId: Long? = null,
    val toAccountId: Long? = null,
    val enabled: Boolean = true,
)

/**
 * A regex with named groups: amount, dir, hint, party, ref, bal. Missing groups are simply absent.
 * [sender] null means "try for any linked sender".
 */
@Entity(tableName = "parser_rules", indices = [Index("sender")])
@Serializable
data class ParserRuleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val label: String,
    val sender: String? = null,
    val regex: String,
    val priority: Int = 100,
    val enabled: Boolean = true,
    /** Built-in defaults are reset on upgrade; user rules are never touched. */
    val builtIn: Boolean = false,
)

@Entity(tableName = "needs_review", indices = [Index("receivedAt"), Index("resolvedAt")])
@Serializable
data class NeedsReviewEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sender: String,
    val body: String,
    val receivedAt: Long,
    val reason: String,
    val resolvedAt: Long? = null,
    val createdTxId: Long? = null,
)

@Entity(tableName = "reconcile_log", indices = [Index("accountId"), Index("checkedAt")])
@Serializable
data class ReconcileEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val accountId: Long,
    val expectedMinor: Long,
    val actualMinor: Long,
    val diffMinor: Long,
    val checkedAt: Long,
    val adjustmentTxId: Long? = null,
)

@Entity(tableName = "scan_state")
@Serializable
data class ScanStateEntity(
    @PrimaryKey val id: Int = 1,
    val lastScannedAt: Long = 0,
    val backfilledAt: Long? = null,
)

/** Learned counterparty-to-category rules so repeated merchants auto-classify silently. */
@Entity(
    tableName = "merchant_rules",
    indices = [Index(value = ["pattern"], unique = true)],
)
@Serializable
data class MerchantRuleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val pattern: String,
    val kind: TxKind,
    @ColumnInfo(name = "categoryGrp") val categoryGroup: CategoryGroup? = null,
    val categoryId: Long? = null,
    val incomeKind: IncomeKind? = null,
    val enabled: Boolean = true,
    val createdAt: Long = 0,
)

/** Small key/value bag: SAF backup tree uri, onboarding flags, last backup time. */
@Entity(tableName = "kv")
@Serializable
data class KvEntity(
    @PrimaryKey val key: String,
    val value: String,
)

/**
 * A loan you are repaying. The four facts a borrower actually knows — what was borrowed, the
 * rate, the term and the EMI — plus how many payments have gone out. Everything else the loan
 * screen shows is derived by [com.moneytracker.domain.track.LoanCalculator], never stored, so
 * the two can never drift apart.
 */
@Entity(tableName = "loans")
@Serializable
data class LoanEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val principalMinor: Long,
    val annualRatePercent: Double,
    val months: Int,
    val emiMinor: Long,
    /** Day of the month the EMI leaves. */
    val emiDay: Int = 1,
    val paymentsMade: Int = 0,
    /** Which account it leaves from, when the user has said. */
    val fromAccountId: Long? = null,
    val archived: Boolean = false,
)

/**
 * A standing investment: what you said you would put in each month, what actually went in, and
 * what it is worth now. The value is typed by hand — this app holds no market data and never
 * will — so [valueUpdatedAt] matters as much as the figure.
 */
@Entity(tableName = "sips")
@Serializable
data class SipEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val monthlyMinor: Long,
    val onDay: Int = 1,
    val monthsPlanned: Int = 12,
    val monthsPaid: Int = 0,
    val investedMinor: Long = 0,
    val valueMinor: Long = 0,
    val valueUpdatedAt: Long = 0,
    val fromAccountId: Long? = null,
    val archived: Boolean = false,
)

/**
 * Something you own that only you can read the balance of — EPF above all. There is no feed a
 * phone can subscribe to, so this is a number copied from a passbook, and the app's job is to
 * remember when you last copied it.
 */
@Entity(tableName = "holdings")
@Serializable
data class HoldingEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val balanceMinor: Long = 0,
    val updatedAt: Long = 0,
    /** This year, split the way a payslip splits it. */
    val yourShareMinor: Long = 0,
    val employerShareMinor: Long = 0,
    val interestMinor: Long = 0,
    val note: String? = null,
    val archived: Boolean = false,
)

/** Something you are saving towards, and how far along it is. */
@Entity(tableName = "goals")
@Serializable
data class GoalEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val targetMinor: Long,
    val currentMinor: Long = 0,
    /** Optional: the date you want it by. */
    val byDate: Long? = null,
    val note: String? = null,
    val sortOrder: Int = 0,
    val archived: Boolean = false,
)

/**
 * Money lent to someone, or borrowed from them, that has not fully come back yet.
 *
 * The record holds what was agreed; the money itself moves through ordinary pass-through
 * entries in the ledger that carry this record's id, so balances stay right and none of it ever
 * counts as a month's spending. What has come back is the sum of those entries, never stored,
 * so the two cannot drift apart.
 */
@Entity(tableName = "lendings")
@Serializable
data class LendingEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** Who it is with, or what it was for when it is split between several people. */
    val person: String,
    val what: String? = null,
    /** True: they owe you. False: you owe them. */
    val theyOwe: Boolean = true,
    val amountMinor: Long,
    val startedAt: Long,
    /** The account it left from or arrived in, when one was picked. */
    val accountId: Long? = null,
    val settledAt: Long? = null,
)
