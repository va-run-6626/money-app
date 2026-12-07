package com.moneytracker.data.local

import androidx.room.TypeConverter
import com.moneytracker.domain.model.AccountType
import com.moneytracker.domain.model.BillSchedule
import com.moneytracker.domain.model.CategoryGroup
import com.moneytracker.domain.model.IncomeKind
import com.moneytracker.domain.model.MoveAnchor
import com.moneytracker.domain.model.MoveKind
import com.moneytracker.domain.model.SalaryMode
import com.moneytracker.domain.model.TxKind
import com.moneytracker.domain.model.TxSource

/** Enums are stored as their names, so a backup JSON stays readable. */
class Converters {
    @TypeConverter fun accountType(v: AccountType?): String? = v?.name
    @TypeConverter fun toAccountType(v: String?): AccountType? = v?.let(AccountType::valueOf)

    @TypeConverter fun txKind(v: TxKind?): String? = v?.name
    @TypeConverter fun toTxKind(v: String?): TxKind? = v?.let(TxKind::valueOf)

    @TypeConverter fun categoryGroup(v: CategoryGroup?): String? = v?.name
    @TypeConverter fun toCategoryGroup(v: String?): CategoryGroup? = v?.let(CategoryGroup::valueOf)

    @TypeConverter fun moveKind(v: MoveKind?): String? = v?.name
    @TypeConverter fun toMoveKind(v: String?): MoveKind? = v?.let(MoveKind::valueOf)

    @TypeConverter fun incomeKind(v: IncomeKind?): String? = v?.name
    @TypeConverter fun toIncomeKind(v: String?): IncomeKind? = v?.let(IncomeKind::valueOf)

    @TypeConverter fun txSource(v: TxSource?): String? = v?.name
    @TypeConverter fun toTxSource(v: String?): TxSource? = v?.let(TxSource::valueOf)

    @TypeConverter fun billSchedule(v: BillSchedule?): String? = v?.name
    @TypeConverter fun toBillSchedule(v: String?): BillSchedule? = v?.let(BillSchedule::valueOf)

    @TypeConverter fun salaryMode(v: SalaryMode?): String? = v?.name
    @TypeConverter fun toSalaryMode(v: String?): SalaryMode? = v?.let(SalaryMode::valueOf)

    @TypeConverter fun moveAnchor(v: MoveAnchor?): String? = v?.name
    @TypeConverter fun toMoveAnchor(v: String?): MoveAnchor? = v?.let(MoveAnchor::valueOf)
}
