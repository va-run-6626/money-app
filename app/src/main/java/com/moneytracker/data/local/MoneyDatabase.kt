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
    version = 3,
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

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `accounts` ADD COLUMN `creditLimitMinor` INTEGER")
                db.execSQL("ALTER TABLE `plan_settings` ADD COLUMN `salaryMode` TEXT NOT NULL DEFAULT 'FIXED'")
                db.execSQL("ALTER TABLE `plan_settings` ADD COLUMN `salaryWindowStart` INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE `plan_settings` ADD COLUMN `salaryWindowEnd` INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE `plan_moves` ADD COLUMN `anchor` TEXT NOT NULL DEFAULT 'FIXED_DAY'")
                db.execSQL("ALTER TABLE `plan_moves` ADD COLUMN `offsetDays` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `plan_moves` ADD COLUMN `useFullCardOwed` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `plan_moves` ADD COLUMN `shiftSundayToMonday` INTEGER NOT NULL DEFAULT 0")
            }
        }

        fun build(context: Context): MoneyDatabase =
            Room.databaseBuilder(context, MoneyDatabase::class.java, NAME)
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                .build()
    }
}
