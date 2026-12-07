package com.moneytracker.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.moneytracker.capture.Notifier
import com.moneytracker.ui.theme.MoneyTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val openTxId = intent?.getLongExtra(Notifier.EXTRA_TX_ID, -1L)?.takeIf { it > 0 }
        setContent {
            MoneyTheme {
                MoneyRoot(openTxId = openTxId)
            }
        }
    }

    /** Tapping a second capture notification while the app is open must still open that payment. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        recreate()
    }
}
