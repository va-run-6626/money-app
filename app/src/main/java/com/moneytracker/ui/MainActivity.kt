package com.moneytracker.ui

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.moneytracker.BuildConfig
import com.moneytracker.capture.Notifier
import com.moneytracker.MoneyApp
import com.moneytracker.ui.theme.MoneyTheme
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val openTxId = intent?.getLongExtra(Notifier.EXTRA_TX_ID, -1L)?.takeIf { it > 0 }
        // Setup only shows on a phone that has never been set up, which makes it the one flow
        // that cannot be looked at again without wiping a real ledger. On debug builds it can
        // be opened on demand, and it still writes nothing until its last button:
        //   adb shell am start -n com.moneytracker/.ui.MainActivity --ez preview_setup true
        // Debug only: load a whole ledger from a file without driving the storage picker.
        //   adb shell am start -n com.moneytracker/.ui.MainActivity --es restore_from /sdcard/Download/x.json
        if (BuildConfig.DEBUG) {
            intent?.getStringExtra(EXTRA_RESTORE_FROM)?.let(::restoreFrom)
        }

        val previewSetup = BuildConfig.DEBUG &&
            intent?.getBooleanExtra(EXTRA_PREVIEW_SETUP, false) == true
        setContent {
            MoneyTheme {
                MoneyRoot(openTxId = openTxId, forceSetup = previewSetup)
            }
        }
    }

    /** Debug only. Replaces everything, exactly as the Restore button in Settings would. */
    private fun restoreFrom(path: String) {
        val file = File(path)
        val app = application as? MoneyApp ?: return
        app.container.scope.launch {
            val result = app.container.backup.restore(Uri.fromFile(file))
            Log.i("MoneyRestore", "restore of " + file.name + ": " + result)
            withContext(Dispatchers.Main) {
                Toast.makeText(this@MainActivity, result.toString(), Toast.LENGTH_LONG).show()
            }
        }
    }

    companion object {
        const val EXTRA_PREVIEW_SETUP = "preview_setup"
        const val EXTRA_RESTORE_FROM = "restore_from"
    }

    /** Tapping a second capture notification while the app is open must still open that payment. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        recreate()
    }
}
