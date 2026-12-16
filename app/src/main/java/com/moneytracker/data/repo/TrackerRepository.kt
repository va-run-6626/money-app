package com.moneytracker.data.repo

import com.moneytracker.data.local.GoalEntity
import com.moneytracker.data.local.HoldingEntity
import com.moneytracker.data.local.LendingEntity
import com.moneytracker.data.local.LoanEntity
import com.moneytracker.data.local.SipEntity
import com.moneytracker.data.local.TrackerDao
import kotlinx.coroutines.flow.Flow

class TrackerRepository(private val dao: TrackerDao) {

    val loans: Flow<List<LoanEntity>> = dao.observeLoans()
    val sips: Flow<List<SipEntity>> = dao.observeSips()
    val holdings: Flow<List<HoldingEntity>> = dao.observeHoldings()
    val goals: Flow<List<GoalEntity>> = dao.observeGoals()
    val openLendings: Flow<List<LendingEntity>> = dao.observeOpenLendings()
    /** Settled ones too, for the end of a day on which one was paid back in full. */
    val lendings: Flow<List<LendingEntity>> = dao.observeLendings()

    suspend fun allLoans(): List<LoanEntity> = dao.allLoans()
    suspend fun allSips(): List<SipEntity> = dao.allSips()
    suspend fun allHoldings(): List<HoldingEntity> = dao.allHoldings()
    suspend fun allGoals(): List<GoalEntity> = dao.allGoals()
    suspend fun allLendings(): List<LendingEntity> = dao.allLendings()
    suspend fun lending(id: Long): LendingEntity? = dao.lending(id)

    suspend fun save(loan: LoanEntity): Long = dao.upsertLoan(loan)
    suspend fun save(sip: SipEntity): Long = dao.upsertSip(sip)
    suspend fun save(holding: HoldingEntity): Long = dao.upsertHolding(holding)
    suspend fun save(goal: GoalEntity): Long = dao.upsertGoal(goal)
    suspend fun save(lending: LendingEntity): Long = dao.upsertLending(lending)

    suspend fun delete(loan: LoanEntity) = dao.deleteLoan(loan)
    suspend fun delete(sip: SipEntity) = dao.deleteSip(sip)
    suspend fun delete(holding: HoldingEntity) = dao.deleteHolding(holding)
    suspend fun delete(goal: GoalEntity) = dao.deleteGoal(goal)
    suspend fun delete(lending: LendingEntity) = dao.deleteLending(lending)
}
