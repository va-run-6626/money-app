package com.moneytracker.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.CreationExtras
import com.moneytracker.MoneyApp
import com.moneytracker.di.AppContainer

@Composable
fun container(): AppContainer =
    (LocalContext.current.applicationContext as MoneyApp).container

/** Tiny factory so ViewModels can take constructor arguments without a DI framework. */
inline fun <reified VM : ViewModel> factoryOf(crossinline create: () -> VM): ViewModelProvider.Factory =
    object : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T =
            create() as T
    }
