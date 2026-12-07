package com.moneytracker.di

import android.content.Context

/**
 * Manual dependency container. Everything the app needs is built lazily here and handed to
 * ViewModels through [com.moneytracker.ui.viewModelFactory]. Grows with each milestone.
 */
class AppContainer(private val context: Context) {
    val appContext: Context get() = context.applicationContext
}
