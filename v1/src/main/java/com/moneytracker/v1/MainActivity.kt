package com.moneytracker.v1

import android.app.Application
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.SystemBarStyle
import androidx.activity.viewModels
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.moneytracker.v1.data.Backup
import com.moneytracker.v1.data.MoneyDb
import com.moneytracker.v1.data.PickedFiles
import com.moneytracker.v1.data.SheetSync
import com.moneytracker.v1.data.Store
import com.moneytracker.v1.nudge.Nudge
import com.moneytracker.v1.ui.MoneyApp
import com.moneytracker.v1.ui.MoneyViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** What outlives a screen. Sending to the sheet and the backup carries on when the app is left. */
private class Parts(app: Application) {
    val store = Store(MoneyDb.open(app))
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val sheet = SheetSync(store, app.getSharedPreferences("sheet", Context.MODE_PRIVATE), scope)
    val backup = Backup(store, app.getSharedPreferences("backup", Context.MODE_PRIVATE), scope, PickedFiles(app.contentResolver))
}

class MainActivity : ComponentActivity() {
    private val model: MoneyViewModel by viewModels {
        viewModelFactory {
            initializer {
                val parts = parts(checkNotNull(this[APPLICATION_KEY]))
                MoneyViewModel(parts.store, createSavedStateHandle(), parts.sheet, parts.backup)
            }
        }
    }

    private val nudge by lazy { Nudge(applicationContext) }

    override fun onCreate(savedInstanceState: Bundle?) {
        val dark = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        enableEdgeToEdge(dark, dark)
        super.onCreate(savedInstanceState)
        setContent { MoneyApp(model, nudge) }
        if (savedInstanceState == null) answer(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        answer(intent)
    }

    /** Opening the app again from the recent apps list repeats its last intent, which is not a tap. */
    private fun answer(intent: Intent) {
        if (intent.action == ADD && intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0) model.addFromNudge()
    }

    override fun onResume() {
        super.onResume()
        nudge.refresh()
        model.opened()
    }

    companion object {
        /** What tapping the nudge asks for. */
        const val ADD = "com.moneytracker.v1.ADD"

        /** One database for the whole process, even if Android rebuilds the activity. */
        private var open: Parts? = null
        private fun parts(app: Application): Parts = open ?: Parts(app).also { open = it }
    }
}
