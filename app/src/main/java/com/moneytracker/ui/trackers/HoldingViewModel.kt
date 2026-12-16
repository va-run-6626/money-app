package com.moneytracker.ui.trackers

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.moneytracker.data.local.HoldingEntity
import com.moneytracker.di.AppContainer
import com.moneytracker.domain.Money
import com.moneytracker.domain.MoneyClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class HoldingScreenState(val holding: HoldingEntity? = null, val loaded: Boolean = false)

/** One balance copied from a passbook, EPF above all. */
class HoldingViewModel(container: AppContainer, holdingId: Long) : ViewModel() {
    val state: StateFlow<HoldingScreenState> = container.trackers.holdings
        .map { list -> HoldingScreenState(list.firstOrNull { it.id == holdingId }, loaded = true) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HoldingScreenState())
}

/** What the passbook form holds while it is being typed. Amounts are rupees as typed. */
data class HoldingForm(
    val id: Long = 0,
    val name: String = "EPF",
    val balance: String = "",
    val yourShare: String = "",
    val theirShare: String = "",
    val interest: String = "",
)

/**
 * Adding a passbook balance or copying a new one in. Saving always marks it as checked today,
 * because that is what typing it in means.
 */
class HoldingEditorViewModel(private val container: AppContainer, private val holdingId: Long?) : ViewModel() {

    val form = MutableStateFlow(HoldingForm())
    private var existing: HoldingEntity? = null

    /** False until the balance being changed has loaded, so Save can't add a second one. */
    val loaded = MutableStateFlow(holdingId == null)

    init {
        if (holdingId != null) {
            viewModelScope.launch {
                val holding = container.trackers.allHoldings().firstOrNull { it.id == holdingId } ?: return@launch
                existing = holding
                form.value = HoldingForm(
                    id = holding.id,
                    name = holding.name,
                    balance = rupees(holding.balanceMinor),
                    yourShare = rupees(holding.yourShareMinor),
                    theirShare = rupees(holding.employerShareMinor),
                    interest = rupees(holding.interestMinor),
                )
                loaded.value = true
            }
        }
    }

    private fun rupees(minor: Long): String = if (minor > 0) (minor / 100).toString() else ""

    fun update(transform: (HoldingForm) -> HoldingForm) {
        form.value = transform(form.value)
    }

    fun canSave(f: HoldingForm): Boolean = Money.parse(f.balance) != null

    /** Set from the first tap on Save, so a second tap can't add the balance twice. */
    private var saving = false

    fun save(onSaved: (Long) -> Unit) {
        val f = form.value
        val balance = Money.parse(f.balance) ?: return
        if (saving || !loaded.value) return
        saving = true
        viewModelScope.launch {
            val before = existing?.let { e -> container.trackers.allHoldings().firstOrNull { it.id == e.id } }
            if (f.id != 0L && before == null) {
                saving = false
                return@launch
            }
            val holding = (before ?: HoldingEntity(name = "EPF")).copy(
                name = f.name.trim().ifEmpty { "EPF" },
                balanceMinor = balance,
                yourShareMinor = Money.parse(f.yourShare) ?: 0,
                employerShareMinor = Money.parse(f.theirShare) ?: 0,
                interestMinor = Money.parse(f.interest) ?: 0,
                updatedAt = MoneyClock.now(),
            )
            val id = container.trackers.save(holding)
            onSaved(if (f.id != 0L) f.id else id)
        }
    }

    fun delete(onDone: () -> Unit) {
        val id = form.value.id.takeIf { it != 0L } ?: return
        viewModelScope.launch {
            container.trackers.allHoldings().firstOrNull { it.id == id }?.let { container.trackers.delete(it) }
            onDone()
        }
    }
}
