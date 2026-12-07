package com.moneytracker.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters

@Database(
    entities = [
        AccountEntity::class,
        SmsSenderEntity::class,
        CategoryEntity::class,
        TransactionEntity::class,
        PlanSettingsEntity::class,
        DayTypeEntity::class,
        WeekdayMapEntity::class,
        BillEntity::class,
        PlannedMoveEntity::class,
        ParserRuleEntity::class,
        NeedsReviewEntity::class,
        ReconcileEntity::class,
        ScanStateEntity::class,
        KvEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class MoneyDatabase : RoomDatabase() {
    abstract fun accounts(): AccountDao
    abstract fun categories(): CategoryDao
    abstract fun transactions(): TransactionDao
    abstract fun plan(): PlanDao
    abstract fun capture(): CaptureDao
    abstract fun state(): StateDao

    companion object {
        const val NAME = "money.db"

        fun build(context: Context): MoneyDatabase =
            Room.databaseBuilder(context, MoneyDatabase::class.java, NAME)
                .build()
    }
}
