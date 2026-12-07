package com.moneytracker.capture

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.moneytracker.MoneyApp
import com.moneytracker.domain.model.CategoryGroup
import com.moneytracker.domain.model.TxKind
import kotlinx.coroutines.launch

/** Handles the one-tap category buttons on the capture notification. */
class CategorizeReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val txId = intent.getLongExtra(Notifier.EXTRA_TX_ID, -1L)
        val categoryId = intent.getLongExtra(Notifier.EXTRA_CATEGORY_ID, -1L)
        val group = intent.getStringExtra(Notifier.EXTRA_GROUP)
            ?.let { runCatching { CategoryGroup.valueOf(it) }.getOrNull() }
        if (txId <= 0 || categoryId <= 0 || group == null) return

        val app = context.applicationContext as MoneyApp
        val pending = goAsync()
        app.container.scope.launch {
            try {
                app.container.transactions.classify(
                    id = txId,
                    kind = TxKind.SPENDING,
                    categoryGroup = group,
                    categoryId = categoryId,
                )
                Notifier.cancel(context, txId)
            } finally {
                pending.finish()
            }
        }
    }
}
