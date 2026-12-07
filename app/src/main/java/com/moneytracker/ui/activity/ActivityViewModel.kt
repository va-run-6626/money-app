package com.moneytracker.ui.activity

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.moneytracker.data.local.AccountEntity
import com.moneytracker.data.local.TransactionEntity
import com.moneytracker.di.AppContainer
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ActivityState(
    val transactions: List<TransactionEntity> = emptyList(),
    val accounts: Map<Long, AccountEntity> = emptyMap(),
    val needsCategory: Int = 0,
    val loaded: Boolean = false,
)

class ActivityViewModel(private val container: AppContainer) : ViewModel() {

    val state: StateFlow<ActivityState> = combine(
        container.transactions.recent(),
        container.accounts.active,
        container.transactions.needsCategoryCount,
    ) { txs, accounts, needs ->
        ActivityState(
            transactions = txs,
            accounts = accounts.associateBy { it.id },
            needsCategory = needs,
            loaded = true,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ActivityState())

    fun delete(tx: TransactionEntity) = viewModelScope.launch {
        container.transactions.delete(tx)
    }
}
