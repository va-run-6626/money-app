package com.moneytracker.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.moneytracker.BuildConfig
import com.moneytracker.capture.Notifier
import com.moneytracker.ui.theme.MoneyTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val openTxId = intent?.getLongExtra(Notifier.EXTRA_TX_ID, -1L)?.takeIf { it > 0 }
        // Setup only shows on a phone that has never been set up, which makes it the one flow
        // that cannot be looked at again without wiping a real ledger. On debug builds it can
        // be opened on demand, and it still writes nothing until its last button:
        //   adb shell am start -n com.moneytracker/.ui.MainActivity --ez preview_setup true
        val previewSetup = BuildConfig.DEBUG &&
            intent?.getBooleanExtra(EXTRA_PREVIEW_SETUP, false) == true
        setContent {
            MoneyTheme {
                MoneyRoot(openTxId = openTxId, forceSetup = previewSetup)
            }
        }
    }

    companion object {
        const val EXTRA_PREVIEW_SETUP = "preview_setup"
    }

    /** Tapping a second capture notification while the app is open must still open that payment. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        recreate()
    }
}
