package com.moneytracker.v1

import android.app.Application
import android.content.Context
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
import com.moneytracker.v1.data.MoneyDb
import com.moneytracker.v1.data.SheetSync
import com.moneytracker.v1.data.Store
import com.moneytracker.v1.ui.MoneyApp
import com.moneytracker.v1.ui.MoneyViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** What outlives a screen. Sending to the sheet carries on when the app is left. */
private class Parts(app: Application) {
    val store = Store(MoneyDb.open(app))
    val sheet = SheetSync(
        store, app.getSharedPreferences("sheet", Context.MODE_PRIVATE), CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
    )
}

class MainActivity : ComponentActivity() {
    private val model: MoneyViewModel by viewModels {
        viewModelFactory {
            initializer {
                val parts = parts(checkNotNull(this[APPLICATION_KEY]))
                MoneyViewModel(parts.store, createSavedStateHandle(), parts.sheet)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val dark = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        enableEdgeToEdge(dark, dark)
        super.onCreate(savedInstanceState)
        setContent { MoneyApp(model) }
    }

    override fun onResume() {
        super.onResume()
        model.opened()
    }

    private companion object {
        /** One database for the whole process, even if Android rebuilds the activity. */
        private var open: Parts? = null
        fun parts(app: Application): Parts = open ?: Parts(app).also { open = it }
    }
}
