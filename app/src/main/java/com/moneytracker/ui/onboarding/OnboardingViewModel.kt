package com.moneytracker.ui.onboarding

import android.app.Activity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.moneytracker.auth.SignIn
import com.moneytracker.auth.SignInOutcome
import com.moneytracker.data.local.AccountEntity
import com.moneytracker.data.repo.StateKeys
import com.moneytracker.di.AppContainer
import com.moneytracker.domain.Money
import com.moneytracker.domain.MoneyClock
import com.moneytracker.domain.model.AccountType
import com.moneytracker.domain.model.isSpendable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What the user calls an account, before it is turned into a [AccountType] and a role. */
enum class AccountKind { BANK, WALLET, CASH, DEPOSIT }

val AccountKind.label: String
    get() = when (this) {
        AccountKind.BANK -> "Bank"
        AccountKind.WALLET -> "Wallet"
        AccountKind.CASH -> "Cash"
        AccountKind.DEPOSIT -> "Deposit"
    }

/** A deposit cannot be the hub and cannot be a spend account: the money is not reachable. */
val AccountKind.canHoldRole: Boolean
    get() = this == AccountKind.BANK || this == AccountKind.WALLET

data class DraftAccount(
    /** Stable identity while the list is only in memory; Room assigns the real id at the end. */
    val key: Long,
    val name: String,
    val kind: AccountKind,
    /** What the user typed on the balances step, in rupees. */
    val opening: String = "",
)

data class DraftCard(
    val name: String = "",
    val limit: String = "",
    val owed: String = "",
    val statementDay: Int = 25,
    val dueDay: Int = 5,
)

data class SetupState(
    val step: Int = 1,
    val name: String = "",
    val pictureUri: String? = null,
    /** Why Google sign-in did not happen, when it did not. Shown plainly, never as an error. */
    val signInNote: String? = null,
    val signingIn: Boolean = false,
    val googleConfigured: Boolean = false,
    val accounts: List<DraftAccount> = emptyList(),
    val draftName: String = "",
    val draftKind: AccountKind = AccountKind.BANK,
    val hubKey: Long? = null,
    val spendKeys: Set<Long> = emptySet(),
    val hasCard: Boolean? = null,
    val card: DraftCard = DraftCard(),
    val nudgeAfterPayment: Boolean = true,
    val nudgeEndOfDay: Boolean = true,
    /** The last screen's choice: set the plan up straight away, or start logging without one. */
    val planNow: Boolean = true,
    val saving: Boolean = false,
    val finished: Boolean = false,
) {
    val roleCandidates: List<DraftAccount> get() = accounts.filter { it.kind.canHoldRole }

    /** What the ledger will start from, once the opening figures are in. */
    val spendableMinor: Long
        get() = accounts
            .filter { typeFor(it).isSpendable }
            .sumOf { Money.parse(it.opening) ?: 0L }

    val owedMinor: Long get() = if (hasCard == true) Money.parse(card.owed) ?: 0L else 0L

    /** Bank and wallet accounts become HUB or SPEND depending on the role step. */
    fun typeFor(account: DraftAccount): AccountType = when (account.kind) {
        AccountKind.CASH -> AccountType.CASH
        AccountKind.DEPOSIT -> AccountType.DEPOSIT
        AccountKind.BANK, AccountKind.WALLET ->
            if (account.key == hubKey) AccountType.HUB else AccountType.SPEND
    }

    /**
     * Whether this step is answered. Nothing is ever skipped silently: the button is simply
     * not pressable until the question has an answer.
     */
    val canContinue: Boolean
        get() = when (step) {
            STEP_SIGN_IN -> name.isNotBlank()
            STEP_ACCOUNTS -> accounts.any { typeFor(it).isSpendable }
            STEP_ROLES -> (roleCandidates.isEmpty() || hubKey != null) && spendKeys.isNotEmpty()
            STEP_CARD -> hasCard == false ||
                (hasCard == true && card.name.isNotBlank() && Money.parse(card.limit) != null)
            STEP_BALANCES -> accounts.all { it.opening.isBlank() || Money.parse(it.opening) != null } &&
                (hasCard != true || card.owed.isBlank() || Money.parse(card.owed) != null)
            else -> true
        }
}

const val STEP_SIGN_IN = 1
const val STEP_ACCOUNTS = 2
const val STEP_ROLES = 3
const val STEP_CARD = 4
const val STEP_BALANCES = 5
const val STEP_READY = 6
const val STEP_COUNT = 6

/**
 * Six questions, one to a screen, and the answers are not written to the database until the
 * last one — so backing out of setup half way leaves nothing behind.
 */
class OnboardingViewModel(
    private val container: AppContainer,
    private val signIn: SignIn,
) : ViewModel() {

    private val _state = MutableStateFlow(SetupState(googleConfigured = signIn.isConfigured))
    val state: StateFlow<SetupState> = _state.asStateFlow()

    private var nextKey = 1L

    fun setName(value: String) = _state.update { it.copy(name = value) }

    fun signInWithGoogle(activity: Activity) {
        if (_state.value.signingIn) return
        _state.update { it.copy(signingIn = true, signInNote = null) }
        viewModelScope.launch {
            when (val outcome = signIn.signIn(activity)) {
                is SignInOutcome.Success -> _state.update {
                    it.copy(
                        name = outcome.profile.name,
                        pictureUri = outcome.profile.pictureUri,
                        signingIn = false,
                        signInNote = null,
                    )
                }
                SignInOutcome.Cancelled -> _state.update { it.copy(signingIn = false) }
                is SignInOutcome.Unavailable -> _state.update {
                    it.copy(signingIn = false, signInNote = outcome.reason)
                }
                is SignInOutcome.Failed -> _state.update {
                    it.copy(signingIn = false, signInNote = outcome.reason)
                }
            }
        }
    }

    fun setDraftName(value: String) = _state.update { it.copy(draftName = value) }

    fun setDraftKind(kind: AccountKind) = _state.update { it.copy(draftKind = kind) }

    fun addDraftAccount() = _state.update { current ->
        val name = current.draftName.trim()
        if (name.isEmpty()) return@update current
        val account = DraftAccount(key = nextKey++, name = name, kind = current.draftKind)
        current.copy(
            accounts = current.accounts + account,
            draftName = "",
            // The first bank or wallet added is the obvious hub; the user can move it.
            hubKey = current.hubKey ?: account.key.takeIf { account.kind.canHoldRole },
        )
    }

    fun removeAccount(key: Long) = _state.update { current ->
        current.copy(
            accounts = current.accounts.filterNot { it.key == key },
            hubKey = current.hubKey?.takeIf { it != key },
            spendKeys = current.spendKeys - key,
        )
    }

    fun chooseHub(key: Long) = _state.update { it.copy(hubKey = key) }

    fun toggleSpend(key: Long) = _state.update { current ->
        val spend = if (key in current.spendKeys) current.spendKeys - key else current.spendKeys + key
        current.copy(spendKeys = spend)
    }

    fun setHasCard(has: Boolean) = _state.update { it.copy(hasCard = has) }

    fun editCard(transform: (DraftCard) -> DraftCard) =
        _state.update { it.copy(card = transform(it.card)) }

    fun setOpening(key: Long, value: String) = _state.update { current ->
        current.copy(
            accounts = current.accounts.map { if (it.key == key) it.copy(opening = value) else it },
        )
    }

    fun setNudgeAfterPayment(on: Boolean) = _state.update { it.copy(nudgeAfterPayment = on) }

    fun setNudgeEndOfDay(on: Boolean) = _state.update { it.copy(nudgeEndOfDay = on) }

    fun setPlanNow(now: Boolean) = _state.update { it.copy(planNow = now) }

    fun next() = _state.update { current ->
        if (!current.canContinue) return@update current
        // With nothing but cash and deposits there are no roles to assign, so that step is
        // not asked rather than asked and answered for you.
        val step = when {
            current.step == STEP_ACCOUNTS && current.roleCandidates.isEmpty() -> STEP_CARD
            else -> current.step + 1
        }
        current.copy(step = step.coerceAtMost(STEP_READY))
    }

    fun back() = _state.update { current ->
        val step = when {
            current.step == STEP_CARD && current.roleCandidates.isEmpty() -> STEP_ACCOUNTS
            else -> current.step - 1
        }
        current.copy(step = step.coerceAtLeast(STEP_SIGN_IN))
    }

    /** The only write in the whole flow. Runs in the ViewModel's scope, not a screen's. */
    fun finish() {
        val current = _state.value
        if (current.saving) return
        _state.update { it.copy(saving = true) }
        viewModelScope.launch {
            val now = MoneyClock.now()

            val savedIds = mutableMapOf<Long, Long>()
            current.accounts.forEachIndexed { index, draft ->
                savedIds[draft.key] = container.accounts.save(
                    AccountEntity(
                        name = draft.name,
                        type = current.typeFor(draft),
                        openingMinor = Money.parse(draft.opening) ?: 0L,
                        openingAt = now,
                        sortOrder = index,
                    ),
                )
            }

            // Which accounts quick add should offer first. The type already says hub or spend;
            // this is the user's own order on top of it, and cash can be in it too.
            val quickAdd = current.accounts
                .filter { it.key in current.spendKeys }
                .mapNotNull { savedIds[it.key] }
            if (quickAdd.isNotEmpty()) {
                container.state.put(StateKeys.QUICK_ADD_ACCOUNTS, quickAdd.joinToString(","))
            }

            if (current.hasCard == true) {
                val cardId = container.accounts.save(
                    AccountEntity(
                        name = current.card.name.trim(),
                        type = AccountType.CARD,
                        // For a card this is the amount owed, not money held.
                        openingMinor = Money.parse(current.card.owed) ?: 0L,
                        openingAt = now,
                        creditLimitMinor = Money.parse(current.card.limit),
                        sortOrder = current.accounts.size,
                    ),
                )
                container.state.put(StateKeys.cardStatementDay(cardId), current.card.statementDay.toString())
                container.state.put(StateKeys.cardDueDay(cardId), current.card.dueDay.toString())
            }

            container.state.put(StateKeys.PROFILE_NAME, current.name.trim())
            current.pictureUri?.let { container.state.put(StateKeys.PROFILE_PICTURE, it) }
            container.state.put(StateKeys.NUDGE_AFTER_PAYMENT, if (current.nudgeAfterPayment) "1" else "0")
            container.state.put(StateKeys.NUDGE_END_OF_DAY, if (current.nudgeEndOfDay) "1" else "0")
            if (current.planNow) container.state.put(StateKeys.OPEN_PLAN_ONCE, "1")
            container.state.put(StateKeys.SETUP_DONE, "1")

            _state.update { it.copy(saving = false, finished = true) }
        }
    }
}
