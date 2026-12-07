package com.moneytracker.di

import android.content.Context
import com.moneytracker.data.local.MoneyDatabase
import com.moneytracker.data.backup.BackupService
import com.moneytracker.data.local.Seeder
import com.moneytracker.data.repo.AccountRepository
import com.moneytracker.data.repo.CaptureRepository
import com.moneytracker.data.repo.CategoryRepository
import com.moneytracker.data.repo.PlanRepository
import com.moneytracker.data.repo.StateRepository
import com.moneytracker.data.repo.TransactionRepository
import com.moneytracker.sms.SmsIngest
import com.moneytracker.sms.SmsScanner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Manual dependency container — everything is built lazily and shared for the process lifetime.
 * No Hilt, no codegen: one object, read from [com.moneytracker.MoneyApp].
 */
class AppContainer(context: Context) {

    val appContext: Context = context.applicationContext

    /** For work that must outlive a screen (seeding, capture, backup). */
    val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val db: MoneyDatabase by lazy { MoneyDatabase.build(appContext) }

    val accounts: AccountRepository by lazy { AccountRepository(db.accounts()) }

    val categories: CategoryRepository by lazy { CategoryRepository(db.categories()) }

    val transactions: TransactionRepository by lazy {
        TransactionRepository(db.transactions(), categories)
    }

    val capture: CaptureRepository by lazy { CaptureRepository(db.capture()) }

    val state: StateRepository by lazy { StateRepository(db.state()) }

    val plan: PlanRepository by lazy { PlanRepository(db.plan()) }

    val backup: BackupService by lazy { BackupService(appContext, db, state) }

    val smsIngest: SmsIngest by lazy { SmsIngest(accounts, transactions, capture) }

    val smsScanner: SmsScanner by lazy { SmsScanner(appContext, capture, smsIngest) }

    init {
        scope.launch {
            Seeder.seedIfEmpty(db)
            capture.seedDefaultRulesIfEmpty()
        }
    }
}
