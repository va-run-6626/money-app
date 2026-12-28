package com.moneytracker.nudge

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.moneytracker.MoneyApp
import com.moneytracker.capture.Notifier
import com.moneytracker.data.local.TransactionEntity
import com.moneytracker.data.repo.StateKeys
import com.moneytracker.di.AppContainer
import com.moneytracker.domain.MoneyClock
import com.moneytracker.domain.model.AccountType
import com.moneytracker.domain.model.TxKind
import com.moneytracker.domain.model.TxSource
import com.moneytracker.domain.model.isSpendable
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * The nudge's buttons: an amount logs that payment, "Not yet" asks again shortly, and a swipe
 * (amount 0) only puts the nudge away.
 */
class NudgeAnswerReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val amount = intent.getLongExtra(Notifier.EXTRA_AMOUNT, 0L)
        val visitEnd = intent.getLongExtra(Notifier.EXTRA_WHEN, 0L)
        val visitStart = intent.getLongExtra(Notifier.EXTRA_VISIT_START, 0L)
        Notifier.cancelNudge(context, visitEnd)
        if (amount == Notifier.AMOUNT_NOT_YET) {
            val notYetApp = context.applicationContext as? MoneyApp ?: return
            val notYetPending = goAsync()
            notYetApp.container.scope.launch {
                try {
                    NudgeCheck.askAgainLater(notYetApp, visitStart, visitEnd)
                } finally {
                    notYetPending.finish()
                }
            }
            return
        }
        if (amount <= 0) return
        val at = visitEnd.takeIf { it > 0 } ?: MoneyClock.now()
        val accountId = intent.getLongExtra(Notifier.EXTRA_ACCOUNT_ID, -1L).takeIf { it > 0 }
        val label = intent.getStringExtra(Notifier.EXTRA_LABEL)
        val app = context.applicationContext as? MoneyApp ?: return
        val pending = goAsync()
        app.container.scope.launch {
            try {
                NudgeLog.log(app.container, amount, at, accountId, label)
            } finally {
                pending.finish()
            }
        }
    }
}

/** Writes a payment answered from the nudge, the same way Quick add writes one. */
object NudgeLog {

    /** The note on a payment logged from the nudge, so the row says where it came from. */
    const val NOTE = "Logged from the nudge"

    private val writes = Mutex()

    /** @return true when a payment was written; false for a repeat tap or no account to use. */
    suspend fun log(container: AppContainer, amount: Long, at: Long, accountId: Long?, label: String?): Boolean =
        writes.withLock {
            val accounts = container.accounts.activeNow().filter { it.type != AccountType.DEPOSIT }
            val preferred = container.state.get(StateKeys.QUICK_ADD_ACCOUNTS)
                ?.split(',')?.mapNotNull { it.trim().toLongOrNull() }.orEmpty()
            val account = accounts.firstOrNull { it.id == accountId }
                ?: preferred.firstNotNullOfOrNull { id -> accounts.firstOrNull { it.id == id } }
                ?: accounts.firstOrNull { it.type.isSpendable }
                ?: return@withLock false
            // The same button pressed twice before the nudge went away logs it once.
            val repeat = container.transactions.monthWindow(at - 60_000, at + 60_000).any {
                it.kind == TxKind.SPENDING && it.amountMinor == amount && it.accountId == account.id && it.note == NOTE
            }
            if (repeat) return@withLock false
            container.transactions.save(
                TransactionEntity(
                    kind = TxKind.SPENDING,
                    amountMinor = amount,
                    accountId = account.id,
                    inflow = false,
                    occurredAt = at,
                    counterparty = label?.takeIf { it.isNotBlank() },
                    note = NOTE,
                    source = TxSource.MANUAL,
                    // A tap says how much, not what for, so it waits in Activity for a category.
                    needsCategory = true,
                    createdAt = MoneyClock.now(),
                ),
            )
            true
        }
}
