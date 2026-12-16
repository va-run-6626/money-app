package com.moneytracker.ui.activity

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.moneytracker.data.local.AccountEntity
import com.moneytracker.data.local.CategoryEntity
import com.moneytracker.data.local.TransactionEntity
import com.moneytracker.di.AppContainer
import com.moneytracker.domain.Money
import com.moneytracker.domain.MoneyClock
import com.moneytracker.domain.model.AccountType
import com.moneytracker.domain.model.CategoryGroup
import com.moneytracker.domain.model.IncomeKind
import com.moneytracker.domain.model.MoveKind
import com.moneytracker.domain.model.TxKind
import com.moneytracker.domain.model.TxSource
import com.moneytracker.ui.trackers.writeKeepingSipsInStep
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class EntryForm(
    val kind: TxKind = TxKind.SPENDING,
    val amountText: String = "",
    val accountId: Long? = null,
    val counterAccountId: Long? = null,
    val categoryGroup: CategoryGroup = CategoryGroup.DAILY,
    val categoryId: Long? = null,
    val moveKind: MoveKind = MoveKind.HUB_TO_SPEND,
    val incomeKind: IncomeKind = IncomeKind.SALARY,
    /** Pass-through only: true when this row is the money coming back. */
    val repaid: Boolean = false,
    val occurredAt: Long = MoneyClock.now(),
    val counterparty: String = "",
    val note: String = "",
    val rememberMerchant: Boolean = false,
)

class ManualEntryViewModel(
    private val container: AppContainer,
    private val editId: Long?,
) : ViewModel() {

    var form by mutableStateOf(EntryForm())
        private set

    var error by mutableStateOf<String?>(null)
        private set

    var finished by mutableStateOf(false)
        private set

    val editing: Boolean get() = editId != null

    /**
     * The kind of move the row being changed was, when it left to nowhere the app holds (a SIP
     * instalment or a loan EMI). Only such a row may stay without a destination.
     */
    private var openMoveKind: MoveKind? = null

    val accounts: StateFlow<List<AccountEntity>> = container.accounts.active
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val categories: StateFlow<List<CategoryEntity>> = container.categories.active
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        viewModelScope.launch {
            val existing = editId?.let { container.transactions.byId(it) }
            form = if (existing != null) {
                if (existing.kind == TxKind.MOVE && existing.counterAccountId == null &&
                    existing.moveKind in setOf(MoveKind.SAVED, MoveKind.LOAN_PAYMENT)
                ) {
                    openMoveKind = existing.moveKind
                }
                existing.toForm()
            } else {
                val accounts = container.accounts.activeNow()
                val preferred = accounts.firstOrNull { it.type == AccountType.SPEND }
                    ?: accounts.firstOrNull()
                EntryForm(accountId = preferred?.id)
            }
        }
    }

    fun update(block: (EntryForm) -> EntryForm) {
        form = block(form)
        error = null
    }

    fun save() {
        val amount = Money.parse(form.amountText)
        val accountId = form.accountId
        when {
            amount == null || amount <= 0 -> {
                error = "Enter an amount"
                return
            }
            accountId == null -> {
                error = "Pick an account"
                return
            }
            // A SIP instalment or a loan EMI leaves to nowhere the app holds; editing one keeps it so,
            // but no other row can be turned into money leaving to nowhere.
            form.kind == TxKind.MOVE && form.counterAccountId == null &&
                !(openMoveKind != null && form.moveKind == openMoveKind) -> {
                error = "Pick where the money goes"
                return
            }
            form.kind == TxKind.MOVE && form.counterAccountId == accountId -> {
                error = "A move needs two different accounts"
                return
            }
        }
        viewModelScope.launch {
            val now = MoneyClock.now()
            val base = editId?.let { container.transactions.byId(it) }
            val tx = TransactionEntity(
                id = base?.id ?: 0,
                kind = form.kind,
                amountMinor = amount!!,
                accountId = accountId!!,
                inflow = when (form.kind) {
                    TxKind.MONEY_IN -> true
                    TxKind.PASS_THROUGH -> form.repaid
                    else -> false
                },
                counterAccountId = if (form.kind == TxKind.MOVE) form.counterAccountId else null,
                occurredAt = form.occurredAt,
                categoryGroup = if (form.kind == TxKind.SPENDING) form.categoryGroup else null,
                categoryId = if (form.kind == TxKind.SPENDING) form.categoryId else null,
                moveKind = if (form.kind == TxKind.MOVE) form.moveKind else null,
                incomeKind = if (form.kind == TxKind.MONEY_IN) form.incomeKind else null,
                counterparty = form.counterparty.trim().ifEmpty { null },
                note = form.note.trim().ifEmpty { null },
                source = base?.source ?: TxSource.MANUAL,
                upiRef = base?.upiRef,
                transferGroupId = base?.transferGroupId,
                needsCategory = false,
                smsSender = base?.smsSender,
                createdAt = base?.createdAt ?: now,
                // An entry made from a lending stays tied to it while it is still pass-through.
                lendingId = base?.lendingId?.takeIf { form.kind == TxKind.PASS_THROUGH },
            )
            writeKeepingSipsInStep(container, before = base, after = tx)
            if (form.rememberMerchant && tx.counterparty != null &&
                (tx.kind == TxKind.SPENDING || tx.kind == TxKind.MONEY_IN || tx.kind == TxKind.PASS_THROUGH)
            ) {
                container.capture.rememberMerchant(
                    rawPattern = tx.counterparty,
                    kind = tx.kind,
                    categoryGroup = tx.categoryGroup,
                    categoryId = tx.categoryId,
                    incomeKind = tx.incomeKind,
                )
            }
            finished = true
        }
    }

    fun deleteExisting() {
        val id = editId ?: return
        viewModelScope.launch {
            container.transactions.byId(id)?.let { writeKeepingSipsInStep(container, before = it, after = null) }
            finished = true
        }
    }

    private fun TransactionEntity.toForm() = EntryForm(
        kind = kind,
        amountText = Money.format(
            if (amountMinor < 0) -amountMinor else amountMinor,
            withSymbol = false,
            forcePaise = amountMinor % 100 != 0L,
        ).replace(",", ""),
        accountId = accountId,
        counterAccountId = counterAccountId,
        categoryGroup = categoryGroup ?: CategoryGroup.DAILY,
        categoryId = categoryId,
        moveKind = moveKind ?: MoveKind.HUB_TO_SPEND,
        incomeKind = incomeKind ?: IncomeKind.SALARY,
        repaid = inflow,
        occurredAt = occurredAt,
        counterparty = counterparty.orEmpty(),
        note = note.orEmpty(),
    )
}
