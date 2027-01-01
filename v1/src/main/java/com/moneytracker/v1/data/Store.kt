package com.moneytracker.v1.data

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Delete
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.Update
import androidx.room.withTransaction
import com.moneytracker.v1.domain.Account
import com.moneytracker.v1.domain.Budget
import com.moneytracker.v1.domain.ClosedNight
import com.moneytracker.v1.domain.Entry
import com.moneytracker.v1.domain.Game
import com.moneytracker.v1.domain.Ledger
import com.moneytracker.v1.domain.Loan
import com.moneytracker.v1.domain.QuietDay
import java.time.DayOfWeek
import java.time.LocalDate

/** A single row, written when setup is finished. Until it exists the app shows setup. */
@Entity(tableName = "start")
data class Start(@PrimaryKey val id: Int = 1, val date: LocalDate)

class Converters {
    @TypeConverter fun toText(day: LocalDate?): String? = day?.toString()
    @TypeConverter fun toText(days: Map<DayOfWeek, Long>): String = days.toSortedMap().entries.joinToString(",") { "${it.key.value}=${it.value}" }
    @TypeConverter fun toDays(text: String): Map<DayOfWeek, Long> = text.split(",").filter { it.isNotEmpty() }
        .associate { DayOfWeek.of(it.substringBefore("=").toInt()) to it.substringAfter("=").toLong() }
    @TypeConverter fun toDay(text: String?): LocalDate? = text?.let(LocalDate::parse)
}

@Dao
interface LedgerDao {
    @Query("SELECT * FROM start") suspend fun start(): Start?
    @Query("SELECT * FROM accounts ORDER BY id") suspend fun accounts(): List<Account>
    @Query("SELECT * FROM loans ORDER BY id") suspend fun loans(): List<Loan>
    @Query("SELECT * FROM entries ORDER BY id") suspend fun entries(): List<Entry>
    @Query("SELECT * FROM budgets") suspend fun budgets(): List<Budget>
    @Query("SELECT date FROM quiet_days") suspend fun quietDays(): List<LocalDate>

    @Query("SELECT * FROM game") suspend fun game(): Game?
    @Query("SELECT date FROM closed_nights") suspend fun nights(): List<LocalDate>

    @Insert suspend fun add(start: Start)
    @Insert suspend fun add(account: Account): Long
    @Insert suspend fun add(loan: Loan): Long
    @Insert suspend fun add(entry: Entry): Long
    @Update suspend fun change(account: Account)
    @Update suspend fun change(loan: Loan)
    @Update suspend fun change(entry: Entry)
    @Delete suspend fun remove(account: Account)
    @Delete suspend fun remove(loan: Loan)
    @Query("DELETE FROM entries WHERE id = :id") suspend fun removeEntry(id: Long)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun put(budget: Budget)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun put(day: QuietDay)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun put(game: Game)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun put(night: ClosedNight)
    @Delete suspend fun remove(day: QuietDay)
}

@Database(
    entities = [Start::class, Account::class, Loan::class, Entry::class, Budget::class, QuietDay::class, Game::class, ClosedNight::class],
    version = 4,
    autoMigrations = [AutoMigration(1, 2), AutoMigration(2, 3), AutoMigration(3, 4)],
)
@TypeConverters(Converters::class)
abstract class MoneyDb : RoomDatabase() {
    abstract fun ledger(): LedgerDao

    companion object {
        fun open(context: Context): MoneyDb =
            Room.databaseBuilder(context, MoneyDb::class.java, "money-v1.db").build()
    }
}

/** Reads and writes the whole ledger. A write is all or nothing, and returns what is stored after it. */
class Store(private val db: MoneyDb) {
    /** Null until setup is finished. */
    suspend fun read(): Ledger? = db.withTransaction { load() }

    suspend fun write(change: suspend LedgerDao.() -> Unit): Ledger? = db.withTransaction {
        db.ledger().change()
        load()
    }

    /** Puts a backup into an app that has nothing yet. It never replaces anything. */
    suspend fun restore(l: Ledger): Ledger? = write {
        check(start() == null)
        add(Start(date = l.since))
        l.accounts.forEach { add(it) }
        l.loans.forEach { add(it) }
        l.entries.forEach { add(it) }
        l.budgets.forEach { put(it) }
        l.quiet.forEach { put(QuietDay(it)) }
        l.game?.let { put(it) }
        l.nights.forEach { put(ClosedNight(it)) }
    }

    private suspend fun load(): Ledger? = with(db.ledger()) {
        start()?.let { Ledger(it.date, accounts(), loans(), entries(), budgets(), quietDays().toSet(), game(), nights().toSet()) }
    }
}
