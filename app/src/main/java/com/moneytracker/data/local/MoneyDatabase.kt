package com.moneytracker.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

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
        MerchantRuleEntity::class,
        KvEntity::class,
    ],
    version = 2,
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

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `merchant_rules` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `pattern` TEXT NOT NULL,
                        `kind` TEXT NOT NULL,
                        `categoryGrp` TEXT,
                        `categoryId` INTEGER,
                        `incomeKind` TEXT,
                        `enabled` INTEGER NOT NULL,
                        `createdAt` INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_merchant_rules_pattern` ON `merchant_rules` (`pattern`)",
                )
            }
        }

        fun build(context: Context): MoneyDatabase =
            Room.databaseBuilder(context, MoneyDatabase::class.java, NAME)
                .addMigrations(MIGRATION_1_2)
                .build()
    }
}
