package com.moneytracker

import android.app.Application
import com.moneytracker.di.AppContainer
import com.moneytracker.data.backup.BackupWorker
import com.moneytracker.nudge.UsageWatchWorker
import com.moneytracker.capture.Notifier

/** Single Application instance; owns the manual-DI container. No Hilt, no codegen. */
class MoneyApp : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        Notifier.ensureChannel(this)
        BackupWorker.schedule(this)
        UsageWatchWorker.schedule(this)
    }
}
