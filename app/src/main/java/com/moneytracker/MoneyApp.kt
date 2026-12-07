package com.moneytracker

import android.app.Application
import com.moneytracker.di.AppContainer

/** Single Application instance; owns the manual-DI container. No Hilt, no codegen. */
class MoneyApp : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
