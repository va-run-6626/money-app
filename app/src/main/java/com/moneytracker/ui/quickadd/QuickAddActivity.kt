package com.moneytracker.ui.quickadd

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.moneytracker.capture.Notifier
import com.moneytracker.ui.theme.MoneyTheme

/**
 * The fastest way to record a payment by hand: open, type the amount, pick a group, done.
 * Reached from the nudge notification, the home screen shortcut and the dashboard's + button.
 */
class QuickAddActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val accountId = intent?.getLongExtra(Notifier.EXTRA_ACCOUNT_ID, -1L)?.takeIf { it > 0 }
        val occurredAt = intent?.getLongExtra(Notifier.EXTRA_WHEN, 0L)?.takeIf { it > 0 }
        // Opened from a nudge, it answers that one; opened any other way, it answers them all.
        Notifier.cancelNudge(this, occurredAt)
        val inflow = intent?.getBooleanExtra(Notifier.EXTRA_INFLOW, false) == true
        // From the nudge's "Other amount": the payment app it asked about is the payee.
        val payee = intent?.getStringExtra(Notifier.EXTRA_LABEL)?.takeIf { it.isNotBlank() }

        setContent {
            MoneyTheme {
                QuickAddScreen(
                    suggestedAccountId = accountId,
                    suggestedTime = occurredAt,
                    onClose = { finish() },
                    inflow = inflow,
                    suggestedPayee = payee,
                )
            }
        }
    }
}
