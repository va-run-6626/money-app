package com.moneytracker.v1

import android.app.Application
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
import com.moneytracker.v1.data.Store
import com.moneytracker.v1.ui.MoneyApp
import com.moneytracker.v1.ui.MoneyViewModel

class MainActivity : ComponentActivity() {
    private val model: MoneyViewModel by viewModels {
        viewModelFactory {
            initializer { MoneyViewModel(store(checkNotNull(this[APPLICATION_KEY])), createSavedStateHandle()) }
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
        model.refreshDay()
    }

    private companion object {
        /** One database for the whole process, even if Android rebuilds the activity. */
        private var open: Store? = null
        fun store(app: Application): Store = open ?: Store(MoneyDb.open(app)).also { open = it }
    }
}
