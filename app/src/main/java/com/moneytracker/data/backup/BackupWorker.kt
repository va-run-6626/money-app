package com.moneytracker.data.backup

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.moneytracker.MoneyApp
import java.util.concurrent.TimeUnit

/** Daily export into the folder the user picked. Does nothing until a folder is chosen. */
class BackupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val container = (applicationContext as MoneyApp).container
        return when (val result = container.backup.exportToSavedFolder()) {
            is BackupResult.Failed -> Result.retry()
            BackupResult.NoFolder -> Result.success()
            else -> Result.success().also { require(result !is BackupResult.Failed) }
        }
    }

    companion object {
        private const val NAME = "daily-backup"

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<BackupWorker>(1, TimeUnit.DAYS).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request,
            )
        }
    }
}
