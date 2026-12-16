package com.moneytracker.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/** The trackers: loans, standing investments, hand-read holdings, goals and lending. */
@Dao
interface TrackerDao {

    @Query("SELECT * FROM loans WHERE archived = 0 ORDER BY id")
    fun observeLoans(): Flow<List<LoanEntity>>

    @Query("SELECT * FROM loans")
    suspend fun allLoans(): List<LoanEntity>

    @Upsert
    suspend fun upsertLoan(loan: LoanEntity): Long

    @Delete
    suspend fun deleteLoan(loan: LoanEntity)

    @Query("SELECT * FROM sips WHERE archived = 0 ORDER BY id")
    fun observeSips(): Flow<List<SipEntity>>

    @Query("SELECT * FROM sips")
    suspend fun allSips(): List<SipEntity>

    @Upsert
    suspend fun upsertSip(sip: SipEntity): Long

    @Delete
    suspend fun deleteSip(sip: SipEntity)

    @Query("SELECT * FROM holdings WHERE archived = 0 ORDER BY id")
    fun observeHoldings(): Flow<List<HoldingEntity>>

    @Query("SELECT * FROM holdings")
    suspend fun allHoldings(): List<HoldingEntity>

    @Upsert
    suspend fun upsertHolding(holding: HoldingEntity): Long

    @Delete
    suspend fun deleteHolding(holding: HoldingEntity)

    @Query("SELECT * FROM goals WHERE archived = 0 ORDER BY sortOrder, id")
    fun observeGoals(): Flow<List<GoalEntity>>

    @Query("SELECT * FROM goals")
    suspend fun allGoals(): List<GoalEntity>

    @Upsert
    suspend fun upsertGoal(goal: GoalEntity): Long

    @Delete
    suspend fun deleteGoal(goal: GoalEntity)

    @Query("SELECT * FROM lendings WHERE settledAt IS NULL ORDER BY startedAt, id")
    fun observeOpenLendings(): Flow<List<LendingEntity>>

    @Query("SELECT * FROM lendings ORDER BY startedAt, id")
    fun observeLendings(): Flow<List<LendingEntity>>

    @Query("SELECT * FROM lendings")
    suspend fun allLendings(): List<LendingEntity>

    @Query("SELECT * FROM lendings WHERE id = :id")
    suspend fun lending(id: Long): LendingEntity?

    @Upsert
    suspend fun upsertLending(lending: LendingEntity): Long

    @Delete
    suspend fun deleteLending(lending: LendingEntity)
}
