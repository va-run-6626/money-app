package com.moneytracker

import android.app.Application
import com.moneytracker.di.AppContainer
import com.moneytracker.data.backup.BackupWorker
import com.moneytracker.sms.Notifier
import com.moneytracker.sms.SmsScanWorker
import kotlinx.coroutines.launch

/** Single Application instance; owns the manual-DI container. No Hilt, no codegen. */
class MoneyApp : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        Notifier.ensureChannel(this)
        SmsScanWorker.schedule(this)
        BackupWorker.schedule(this)
        // Catch anything the broadcast receiver missed while the app was not running.
        container.scope.launch { container.smsScanner.catchUp() }
    }
}
