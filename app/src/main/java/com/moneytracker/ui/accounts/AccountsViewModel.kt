package com.moneytracker.ui.accounts

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.moneytracker.data.local.AccountEntity
import com.moneytracker.data.local.ReconcileEntity
import com.moneytracker.data.local.SmsSenderEntity
import com.moneytracker.data.local.TransactionEntity
import com.moneytracker.di.AppContainer
import com.moneytracker.domain.AccountSnapshot
import com.moneytracker.domain.BalanceCalculator
import com.moneytracker.domain.Money
import com.moneytracker.domain.MoneyClock
import com.moneytracker.domain.TxLine
import com.moneytracker.domain.model.TxKind
import com.moneytracker.domain.model.TxSource
import com.moneytracker.ui.common.formatDate
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class AccountsViewModel(private val container: AppContainer) : ViewModel() {

    val accounts: StateFlow<List<AccountEntity>> = container.accounts.all
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /**
     * Saves the account and its capture sources together, in the ViewModel's own scope.
     *
     * This used to run in the dialog's composition scope, which Android cancels the instant the
     * dialog closes — so the sources were written sometimes, never, or half way, and an account
     * could sit there linked to nothing while looking fine.
     */
    fun saveWithSources(
        id: Long,
        name: String,
        type: com.moneytracker.domain.model.AccountType,
        identifierHint: String?,
        openingMinor: Long,
        openingAt: Long,
        creditLimitMinor: Long?,
        alertAtMinor: Long? = null,
        alertWhenAbove: Boolean = true,
        sources: String,
    ) = viewModelScope.launch {
        val savedId = saveAndGetId(
            id, name, type, identifierHint, openingMinor, openingAt, creditLimitMinor,
            alertAtMinor, alertWhenAbove,
        )
        val accountId = if (savedId > 0) savedId else id
        setSendersNow(accountId, sources.split(',', ';', ' ').filter { it.isNotBlank() })
    }

    private suspend fun setSendersNow(accountId: Long, ids: List<String>) {
        val wanted = ids
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .map { if (it.startsWith("app:", ignoreCase = true)) it.lowercase() else it.uppercase() }
            .distinct()
        val current = container.accounts.sendersOf(accountId)
        current.filter { it.senderId !in wanted }.forEach { container.accounts.unlinkSender(it.id) }
        wanted.filter { want -> current.none { it.senderId == want } }
            .forEach { container.accounts.linkSender(accountId, it) }
    }

    /** Returns the saved account's id so senders can be attached to a brand new account. */
    suspend fun saveAndGetId(
        id: Long,
        name: String,
        type: com.moneytracker.domain.model.AccountType,
        identifierHint: String?,
        openingMinor: Long,
        openingAt: Long,
        creditLimitMinor: Long? = null,
        alertAtMinor: Long? = null,
        alertWhenAbove: Boolean = true,
    ): Long = container.accounts.save(
        AccountEntity(
            id = id,
            name = name.trim(),
            type = type,
            identifierHint = identifierHint?.trim()?.ifEmpty { null },
            openingMinor = openingMinor,
            openingAt = openingAt,
            creditLimitMinor = if (type == com.moneytracker.domain.model.AccountType.CARD) creditLimitMinor else null,
            alertAtMinor = alertAtMinor,
            alertWhenAbove = alertWhenAbove,
            sortOrder = 0,
        ),
    )

    /** Expected balance per account id, recomputed whenever accounts or transactions change. */
    val balances: StateFlow<Map<Long, Long>> =
        combine(container.accounts.all, container.transactions.all) { accounts, transactions ->
            BalanceCalculator.balances(
                accounts.map {
                    AccountSnapshot(it.id, it.type, it.openingMinor, it.openingAt)
                },
                transactions.map {
                    TxLine(
                        kind = it.kind,
                        amountMinor = it.amountMinor,
                        accountId = it.accountId,
                        counterAccountId = it.counterAccountId,
                        inflow = it.inflow,
                        occurredAt = it.occurredAt,
                    )
                },
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    val reconcileNotes: StateFlow<List<String>> = container.state.recentReconciles()
        .map { entries ->
            entries.map { entry ->
                val sign = if (entry.diffMinor == 0L) "matched" else Money.formatSigned(entry.diffMinor)
                "${formatDate(entry.checkedAt)} · expected ${Money.format(entry.expectedMinor)} · " +
                    "actual ${Money.format(entry.actualMinor)} · $sign"
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /**
     * Writes the difference between what the app expects and what the bank says as a signed
     * adjustment, and logs the check either way.
     */
    fun reconcile(accountId: Long, expectedMinor: Long, actualMinor: Long?) = viewModelScope.launch {
        if (actualMinor == null) return@launch
        val now = MoneyClock.now()
        val diff = actualMinor - expectedMinor
        val adjustmentId = if (diff == 0L) {
            null
        } else {
            container.transactions.save(
                TransactionEntity(
                    kind = TxKind.ADJUSTMENT,
                    amountMinor = diff,
                    accountId = accountId,
                    inflow = diff > 0,
                    occurredAt = now,
                    note = "Reconcile adjustment",
                    source = TxSource.ADJUSTMENT,
                    createdAt = now,
                ),
            )
        }
        container.state.logReconcile(
            ReconcileEntity(
                accountId = accountId,
                expectedMinor = expectedMinor,
                actualMinor = actualMinor,
                diffMinor = diff,
                checkedAt = now,
                adjustmentTxId = adjustmentId,
            ),
        )
    }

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
