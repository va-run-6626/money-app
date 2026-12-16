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
        LoanEntity::class,
        SipEntity::class,
        HoldingEntity::class,
        GoalEntity::class,
        LendingEntity::class,
    ],
    version = 6,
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
    abstract fun trackers(): TrackerDao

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

        /**
         * The trackers arrive: a loan you are repaying, standing investments, holdings only you
         * can read the balance of, and what you are saving towards. Four new tables and not one
         * change to an existing one, so nothing already in the ledger can be disturbed by it.
         */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `loans` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `name` TEXT NOT NULL,
                        `principalMinor` INTEGER NOT NULL,
                        `annualRatePercent` REAL NOT NULL,
                        `months` INTEGER NOT NULL,
                        `emiMinor` INTEGER NOT NULL,
                        `emiDay` INTEGER NOT NULL,
                        `paymentsMade` INTEGER NOT NULL,
                        `fromAccountId` INTEGER,
                        `archived` INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `sips` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `name` TEXT NOT NULL,
                        `monthlyMinor` INTEGER NOT NULL,
                        `onDay` INTEGER NOT NULL,
                        `monthsPlanned` INTEGER NOT NULL,
                        `monthsPaid` INTEGER NOT NULL,
                        `investedMinor` INTEGER NOT NULL,
                        `valueMinor` INTEGER NOT NULL,
                        `valueUpdatedAt` INTEGER NOT NULL,
                        `fromAccountId` INTEGER,
                        `archived` INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `holdings` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `name` TEXT NOT NULL,
                        `balanceMinor` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        `yourShareMinor` INTEGER NOT NULL,
                        `employerShareMinor` INTEGER NOT NULL,
                        `interestMinor` INTEGER NOT NULL,
                        `note` TEXT,
                        `archived` INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `goals` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `name` TEXT NOT NULL,
                        `targetMinor` INTEGER NOT NULL,
                        `currentMinor` INTEGER NOT NULL,
                        `byDate` INTEGER,
                        `note` TEXT,
                        `sortOrder` INTEGER NOT NULL,
                        `archived` INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
            }
        }

        /**
         * An account can now carry a line you drew yourself.
         *
         * The old `creditLimitMinor` was never a credit limit: its own editor labelled it
         * "Alert limit" and suggested ₹3,500, which is a rule somebody set for themselves, not
         * what a bank issued them. So the values move across to `alertAtMinor` and the column is
         * cleared, leaving it free to mean what its name says. Reading it as a credit limit
         * without moving it would turn "warn me past ₹3,500" into "your limit is ₹3,500", and a
         * card owing ₹17,500 would have been reported at 500% of its limit.
         */
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `accounts` ADD COLUMN `alertAtMinor` INTEGER")
                db.execSQL("ALTER TABLE `accounts` ADD COLUMN `alertWhenAbove` INTEGER NOT NULL DEFAULT 1")
                db.execSQL(
                    """
                    UPDATE `accounts`
                       SET `alertAtMinor` = `creditLimitMinor`,
                           `alertWhenAbove` = 1,
                           `creditLimitMinor` = NULL
                     WHERE `creditLimitMinor` IS NOT NULL
                    """.trimIndent(),
                )
            }
        }

        /**
         * Lending arrives: a table for who owes whom, and a column on each ledger entry saying
         * which lending it belongs to. One new table and one new nullable column, so every
         * existing entry reads exactly as it did.
         */
        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `lendings` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `person` TEXT NOT NULL,
                        `what` TEXT,
                        `theyOwe` INTEGER NOT NULL,
                        `amountMinor` INTEGER NOT NULL,
                        `startedAt` INTEGER NOT NULL,
                        `accountId` INTEGER,
                        `settledAt` INTEGER
                    )
                    """.trimIndent(),
                )
                db.execSQL("ALTER TABLE `transactions` ADD COLUMN `lendingId` INTEGER")
            }
        }

        fun build(context: Context): MoneyDatabase =
            Room.databaseBuilder(context, MoneyDatabase::class.java, NAME)
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6)
                .build()
    }
}
