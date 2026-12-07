package com.moneytracker.data.repo

import com.moneytracker.data.local.CategoryDao
import com.moneytracker.data.local.CategoryEntity
import com.moneytracker.domain.model.CategoryGroup
import kotlinx.coroutines.flow.Flow

class CategoryRepository(private val dao: CategoryDao) {

    val active: Flow<List<CategoryEntity>> = dao.observeActive()

    fun inGroup(group: CategoryGroup): Flow<List<CategoryEntity>> = dao.observeGroup(group)

    /** The two one-tap actions on the "what was this?" notification. */
    suspend fun mostUsed(limit: Int = 2): List<CategoryEntity> = dao.mostUsed(limit)

    suspend fun save(category: CategoryEntity): Long = dao.upsert(category)

    suspend fun delete(category: CategoryEntity) = dao.delete(category)

    suspend fun bumpUse(id: Long) = dao.bumpUse(id)
}
