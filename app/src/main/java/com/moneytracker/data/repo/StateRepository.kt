package com.moneytracker.data.repo

import com.moneytracker.data.local.KvEntity
import com.moneytracker.data.local.ReconcileEntity
import com.moneytracker.data.local.StateDao
import kotlinx.coroutines.flow.Flow

class StateRepository(private val dao: StateDao) {

    fun recentReconciles(limit: Int = 50): Flow<List<ReconcileEntity>> = dao.observeReconciles(limit)

    suspend fun allReconciles(): List<ReconcileEntity> = dao.allReconciles()

    suspend fun logReconcile(entry: ReconcileEntity): Long = dao.addReconcile(entry)

    suspend fun get(key: String): String? = dao.get(key)

    fun observe(key: String): Flow<String?> = dao.observe(key)

    suspend fun put(key: String, value: String) = dao.put(KvEntity(key, value))

    suspend fun remove(key: String) = dao.remove(key)

    suspend fun withPrefix(prefix: String): List<KvEntity> = dao.withPrefix(prefix)

    fun observeWithPrefix(prefix: String): Flow<List<KvEntity>> = dao.observeWithPrefix(prefix)
}
