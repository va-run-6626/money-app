package com.moneytracker.ui.accounts

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.moneytracker.data.local.AccountEntity
import com.moneytracker.data.local.SmsSenderEntity
import com.moneytracker.di.AppContainer
import com.moneytracker.domain.MoneyClock
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class AccountsViewModel(private val container: AppContainer) : ViewModel() {

    val accounts: StateFlow<List<AccountEntity>> = container.accounts.all
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Returns the saved account's id so senders can be attached to a brand new account. */
    suspend fun saveAndGetId(
        id: Long,
        name: String,
        type: com.moneytracker.domain.model.AccountType,
        identifierHint: String?,
        openingMinor: Long,
        openingAt: Long,
    ): Long = container.accounts.save(
        AccountEntity(
            id = id,
            name = name.trim(),
            type = type,
            identifierHint = identifierHint?.trim()?.ifEmpty { null },
            openingMinor = openingMinor,
            openingAt = openingAt,
            sortOrder = 0,
        ),
    )

    fun save(
        id: Long,
        name: String,
        type: com.moneytracker.domain.model.AccountType,
        identifierHint: String?,
        openingMinor: Long,
        openingAt: Long,
    ) = viewModelScope.launch {
        container.accounts.save(
            AccountEntity(
                id = id,
                name = name.trim(),
                type = type,
                identifierHint = identifierHint?.trim()?.ifEmpty { null },
                openingMinor = openingMinor,
                openingAt = openingAt,
                sortOrder = 0,
            ),
        )
    }

    suspend fun sendersOf(accountId: Long): List<SmsSenderEntity> =
        if (accountId <= 0) emptyList() else container.accounts.sendersOf(accountId)

    /** Replaces the whole sender list for an account; ids are matched case-insensitively. */
    fun setSenders(accountId: Long, ids: List<String>) = viewModelScope.launch {
        val wanted = ids.map { it.trim().uppercase() }.filter { it.isNotEmpty() }.distinct()
        val current = container.accounts.sendersOf(accountId)
        current.filter { it.senderId !in wanted }.forEach { container.accounts.unlinkSender(it.id) }
        wanted.filter { id -> current.none { it.senderId == id } }
            .forEach { container.accounts.linkSender(accountId, it) }
    }

    fun delete(account: AccountEntity) = viewModelScope.launch {
        container.accounts.delete(account)
    }

    fun now(): Long = MoneyClock.now()
}
