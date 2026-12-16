package com.moneytracker.data.backup

import com.moneytracker.data.local.AccountEntity
import com.moneytracker.data.local.BillEntity
import com.moneytracker.data.local.CategoryEntity
import com.moneytracker.data.local.DayTypeEntity
import com.moneytracker.data.local.GoalEntity
import com.moneytracker.data.local.HoldingEntity
import com.moneytracker.data.local.LendingEntity
import com.moneytracker.data.local.LoanEntity
import com.moneytracker.data.local.KvEntity
import com.moneytracker.data.local.MerchantRuleEntity
import com.moneytracker.data.local.NeedsReviewEntity
import com.moneytracker.data.local.ParserRuleEntity
import com.moneytracker.data.local.PlanSettingsEntity
import com.moneytracker.data.local.PlannedMoveEntity
import com.moneytracker.data.local.ReconcileEntity
import com.moneytracker.data.local.SipEntity
import com.moneytracker.data.local.SmsSenderEntity
import com.moneytracker.data.local.TransactionEntity
import com.moneytracker.data.local.WeekdayMapEntity
import kotlinx.serialization.Serializable

/**
 * One self-contained snapshot of the whole database. [schemaVersion] is checked on restore: a file
 * written by a newer version of the app is refused rather than half-read.
 */
@Serializable
data class BackupFile(
    val schemaVersion: Int = BackupCodec.SCHEMA_VERSION,
    val exportedAt: Long = 0,
    val accounts: List<AccountEntity> = emptyList(),
    val smsSenders: List<SmsSenderEntity> = emptyList(),
    val categories: List<CategoryEntity> = emptyList(),
    val transactions: List<TransactionEntity> = emptyList(),
    val planSettings: PlanSettingsEntity? = null,
    val dayTypes: List<DayTypeEntity> = emptyList(),
    val weekdays: List<WeekdayMapEntity> = emptyList(),
    val bills: List<BillEntity> = emptyList(),
    val plannedMoves: List<PlannedMoveEntity> = emptyList(),
    val parserRules: List<ParserRuleEntity> = emptyList(),
    val merchantRules: List<MerchantRuleEntity> = emptyList(),
    val needsReview: List<NeedsReviewEntity> = emptyList(),
    val reconciles: List<ReconcileEntity> = emptyList(),
    val kv: List<KvEntity> = emptyList(),
    val loans: List<LoanEntity> = emptyList(),
    val sips: List<SipEntity> = emptyList(),
    val holdings: List<HoldingEntity> = emptyList(),
    val goals: List<GoalEntity> = emptyList(),
    val lendings: List<LendingEntity> = emptyList(),
)
