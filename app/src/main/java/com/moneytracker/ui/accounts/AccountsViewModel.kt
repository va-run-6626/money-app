package com.moneytracker.ui.accounts

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.moneytracker.data.local.AccountEntity
import com.moneytracker.di.AppContainer
import com.moneytracker.domain.MoneyClock
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class AccountsViewModel(private val container: AppContainer) : ViewModel() {

    val accounts: StateFlow<List<AccountEntity>> = container.accounts.all
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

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

    fun delete(account: AccountEntity) = viewModelScope.launch {
        container.accounts.delete(account)
    }

    fun now(): Long = MoneyClock.now()
}
