package com.moneytracker.di

import android.content.Context
import com.moneytracker.data.local.MoneyDatabase
import com.moneytracker.data.backup.BackupService
import com.moneytracker.data.local.Seeder
import com.moneytracker.data.repo.AccountRepository
import com.moneytracker.data.repo.CaptureRepository
import com.moneytracker.data.repo.CategoryRepository
import com.moneytracker.data.repo.PlanRepository
import com.moneytracker.data.repo.StateKeys
import com.moneytracker.data.repo.StateRepository
import com.moneytracker.data.repo.TrackerRepository
import com.moneytracker.data.repo.TransactionRepository
import com.moneytracker.capture.PaymentIngest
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

    val plan: PlanRepository by lazy { PlanRepository(db.plan(), db.accounts(), db.transactions()) }

    val trackers: TrackerRepository by lazy { TrackerRepository(db.trackers()) }

    val backup: BackupService by lazy { BackupService(appContext, db, state) }

    val paymentIngest: PaymentIngest by lazy { PaymentIngest(accounts, transactions, capture) }


    init {
        scope.launch {
            Seeder.seedIfEmpty(db)
            capture.seedDefaultRulesIfEmpty()
            // This phone was set up before the setup flow existed, so it has accounts but no
            // flag. Mark it done rather than walking a working ledger through six questions.
            if (state.get(StateKeys.SETUP_DONE) == null && accounts.count() > 0) {
                state.put(StateKeys.SETUP_DONE, "1")
            }
        }
    }
}
