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
import com.moneytracker.data.repo.StateKeys
import com.moneytracker.nudge.NudgeCheck
import com.moneytracker.nudge.PaymentWatchService
import com.moneytracker.ui.theme.MoneyTheme
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onStart() {
        super.onStart()
        // Started here rather than in Application.onCreate: a process woken by a broadcast is in
        // the background, where starting a foreground service throws.
        val app = applicationContext as? MoneyApp
        app?.container?.scope?.launch {
            if (app.container.state.get(StateKeys.FAST_NUDGES) != "0") {
                PaymentWatchService.start(app)
            }
        }
    }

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

        // Debug only: post the nudge for a Slice visit that just ended, as if the app had seen
        // one, so the notification can be looked at without waiting for a real visit.
        //   adb shell am start -n com.moneytracker/.ui.MainActivity --es preview_nudge true
        // The switch is taken off the intent once used, so a rotation doesn't post it again.
        if (BuildConfig.DEBUG && extraFlag(EXTRA_PREVIEW_NUDGE)) {
            intent?.removeExtra(EXTRA_PREVIEW_NUDGE)
            previewNudge()
        }

        val previewSetup = BuildConfig.DEBUG && extraFlag(EXTRA_PREVIEW_SETUP)
        // Which tap this is, so a rotation or a restore doesn't open the screen a second time.
        val openEndOfDay = if (intent?.getStringExtra(Notifier.EXTRA_OPEN) == Notifier.OPEN_END_OF_DAY) {
            Notifier.OPEN_END_OF_DAY + ":" + intent.getLongExtra(Notifier.EXTRA_OPEN_AT, 0L)
        } else {
            null
        }
        setContent {
            MoneyTheme {
                MoneyRoot(openTxId = openTxId, forceSetup = previewSetup, openEndOfDay = openEndOfDay)
            }
        }
    }

    /** A switch passed on the command line, whether it came as a boolean or as text. */
    private fun extraFlag(key: String): Boolean =
        @Suppress("DEPRECATION")
        intent?.extras?.get(key)?.toString()?.equals("true", ignoreCase = true) == true

    /** Debug only. */
    private fun previewNudge() {
        val app = application as? MoneyApp ?: return
        app.container.scope.launch {
            NudgeCheck.ask(app, app.container, PREVIEW_NUDGE_APP, System.currentTimeMillis())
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
        const val EXTRA_PREVIEW_NUDGE = "preview_nudge"

        /** Slice, which pays by notification rather than SMS: the case the nudge is for. */
        private const val PREVIEW_NUDGE_APP = "indwin.c3.shareapp"
    }

    /** Tapping a second capture notification while the app is open must still open that payment. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        recreate()
    }
}
