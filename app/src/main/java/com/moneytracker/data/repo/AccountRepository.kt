package com.moneytracker.data.repo

import com.moneytracker.data.local.AccountDao
import com.moneytracker.data.local.AccountEntity
import com.moneytracker.data.local.SmsSenderEntity
import kotlinx.coroutines.flow.Flow

class AccountRepository(private val dao: AccountDao) {

    val active: Flow<List<AccountEntity>> = dao.observeActive()
    val all: Flow<List<AccountEntity>> = dao.observeAll()
    val senders: Flow<List<SmsSenderEntity>> = dao.observeSenders()

    suspend fun byId(id: Long): AccountEntity? = dao.byId(id)

    suspend fun activeNow(): List<AccountEntity> = dao.activeNow()

    suspend fun count(): Int = dao.count()

    suspend fun save(account: AccountEntity): Long = dao.upsert(account)

    suspend fun delete(account: AccountEntity) = dao.delete(account)

    suspend fun sendersOf(accountId: Long): List<SmsSenderEntity> = dao.sendersOf(accountId)

    suspend fun allSenders(): List<SmsSenderEntity> = dao.allSenders()

    /**
     * SMS sender ids are matched case-insensitively and stored upper-case; an `app:<package>`
     * source must keep its lower case, because a package name is case sensitive.
     */
    suspend fun linkSender(accountId: Long, senderId: String) {
        val trimmed = senderId.trim()
        val clean = if (trimmed.startsWith("app:", ignoreCase = true)) {
            trimmed.lowercase()
        } else {
            trimmed.uppercase()
        }
        if (clean.isNotEmpty()) dao.addSender(SmsSenderEntity(accountId = accountId, senderId = clean))
    }

    suspend fun unlinkSender(id: Long) = dao.removeSender(id)
}
