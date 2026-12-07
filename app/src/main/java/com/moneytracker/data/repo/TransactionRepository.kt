package com.moneytracker.data.repo

import com.moneytracker.data.local.TransactionDao
import com.moneytracker.data.local.TransactionEntity
import com.moneytracker.domain.MoneyClock
import com.moneytracker.domain.model.CategoryGroup
import com.moneytracker.domain.model.IncomeKind
import com.moneytracker.domain.model.MoveKind
import com.moneytracker.domain.model.TxKind
import kotlinx.coroutines.flow.Flow
import java.time.YearMonth

class TransactionRepository(
    private val dao: TransactionDao,
    private val categories: CategoryRepository,
) {

    fun month(month: YearMonth): Flow<List<TransactionEntity>> = dao.observeBetween(
        MoneyClock.startOfMonth(month),
        MoneyClock.endOfMonthExclusive(month),
    )

    fun recent(limit: Int = 300): Flow<List<TransactionEntity>> = dao.observeRecent(limit)

    val all: Flow<List<TransactionEntity>> = dao.observeAll()

    val needsCategory: Flow<List<TransactionEntity>> = dao.observeNeedsCategory()

    val needsCategoryCount: Flow<Int> = dao.observeNeedsCategoryCount()

    suspend fun monthNow(month: YearMonth): List<TransactionEntity> = dao.between(
        MoneyClock.startOfMonth(month),
        MoneyClock.endOfMonthExclusive(month),
    )

    suspend fun allNow(): List<TransactionEntity> = dao.all()

    suspend fun byId(id: Long): TransactionEntity? = dao.byId(id)

    suspend fun save(tx: TransactionEntity): Long {
        val id = dao.upsert(tx)
        tx.categoryId?.let { categories.bumpUse(it) }
        return id
    }

    suspend fun delete(tx: TransactionEntity) = dao.delete(tx)

    /** Answering "what was this?" — turns a captured debit into a classified transaction. */
    suspend fun classify(
        id: Long,
        kind: TxKind,
        categoryGroup: CategoryGroup? = null,
        categoryId: Long? = null,
        moveKind: MoveKind? = null,
        incomeKind: IncomeKind? = null,
        counterAccountId: Long? = null,
        note: String? = null,
    ): Boolean {
        val existing = dao.byId(id) ?: return false
        val updated = existing.copy(
            kind = kind,
            categoryGroup = categoryGroup,
            categoryId = categoryId,
            moveKind = moveKind,
            incomeKind = incomeKind,
            counterAccountId = counterAccountId ?: existing.counterAccountId,
            note = note ?: existing.note,
            needsCategory = false,
        )
        dao.upsert(updated)
        categoryId?.let { categories.bumpUse(it) }
        return true
    }
}
