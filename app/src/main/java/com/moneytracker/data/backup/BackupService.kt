package com.moneytracker.data.backup

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.documentfile.provider.DocumentFile
import androidx.room.withTransaction
import com.moneytracker.data.local.MoneyDatabase
import com.moneytracker.data.repo.StateKeys
import com.moneytracker.data.repo.StateRepository
import com.moneytracker.domain.MoneyClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

sealed interface BackupResult {
    data class Exported(val jsonName: String, val csvName: String, val transactions: Int) : BackupResult
    data class Restored(val transactions: Int, val accounts: Int) : BackupResult
    data class Failed(val reason: String) : BackupResult
    data object NoFolder : BackupResult
}

/**
 * Backup never uses the network — the app has no internet permission. The user picks a folder with
 * the system file picker (local, or a cloud provider's folder such as Drive) and the app writes
 * into it through the Storage Access Framework.
 */
class BackupService(
    private val context: Context,
    private val db: MoneyDatabase,
    private val state: StateRepository,
) {

    suspend fun savedFolder(): Uri? = state.get(KEY_TREE)?.let(Uri::parse)

    suspend fun lastBackupAt(): Long? = state.get(KEY_LAST)?.toLongOrNull()

    /** Keeps access to the chosen folder across reboots. */
    suspend fun rememberFolder(tree: Uri) {
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                tree,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
        }
        state.put(KEY_TREE, tree.toString())
    }

    suspend fun snapshot(): BackupFile = withContext(Dispatchers.IO) {
        BackupFile(
            schemaVersion = BackupCodec.SCHEMA_VERSION,
            exportedAt = MoneyClock.now(),
            accounts = db.accounts().allAccounts(),
            smsSenders = db.accounts().allSenders(),
            categories = db.categories().allCategories(),
            transactions = db.transactions().all(),
            planSettings = db.plan().settings(),
            dayTypes = db.plan().dayTypes(),
            weekdays = db.plan().weekdays(),
            bills = db.plan().allBills(),
            plannedMoves = db.plan().allMoves(),
            parserRules = db.capture().allRules(),
            merchantRules = db.capture().allMerchantRules(),
            needsReview = db.capture().allReviews(),
            reconciles = db.state().allReconciles(),
            loans = db.trackers().allLoans(),
            sips = db.trackers().allSips(),
            holdings = db.trackers().allHoldings(),
            goals = db.trackers().allGoals(),
            lendings = db.trackers().allLendings(),
            // Only net worth's month-end figures: the rest of kv is this phone's own settings,
            // such as the folder backups go to, which mean nothing on another phone.
            kv = db.state().withPrefix(StateKeys.NET_WORTH_PREFIX),
        )
    }

    suspend fun exportToSavedFolder(): BackupResult = withContext(Dispatchers.IO) {
        val tree = savedFolder() ?: return@withContext BackupResult.NoFolder
        export(tree)
    }

    suspend fun export(tree: Uri): BackupResult = withContext(Dispatchers.IO) {
        runCatching {
            val folder = DocumentFile.fromTreeUri(context, tree)
                ?: return@withContext BackupResult.Failed("That folder is not reachable any more.")
            if (!folder.canWrite()) {
                return@withContext BackupResult.Failed("No permission to write to that folder.")
            }

            val now = MoneyClock.now()
            val backup = snapshot()
            val stamp = BackupCodec.fileStamp(now)
            val jsonName = "money-backup-$stamp.json"
            val csvName = "money-transactions-$stamp.csv"

            write(folder, jsonName, "application/json", BackupCodec.encode(backup))
            write(
                folder,
                csvName,
                "text/csv",
                BackupCodec.transactionsCsv(
                    transactions = backup.transactions,
                    accounts = backup.accounts,
                    categoryNames = backup.categories.associate { it.id to it.name },
                ),
            )

            state.put(KEY_LAST, now.toString())
            BackupResult.Exported(jsonName, csvName, backup.transactions.size)
        }.getOrElse {
            Log.e(TAG, "export failed", it)
            BackupResult.Failed(it.message ?: "Export failed")
        }
    }

    /** Replaces everything with the contents of the file. The user confirms before this runs. */
    suspend fun restore(file: Uri): BackupResult = withContext(Dispatchers.IO) {
        runCatching {
            val text = context.contentResolver.openInputStream(file)?.use { stream ->
                stream.readBytes().decodeToString()
            } ?: return@withContext BackupResult.Failed("Could not read that file.")

            val backup = BackupCodec.decode(text).getOrElse { error ->
                return@withContext BackupResult.Failed(error.message ?: "Not a valid backup file.")
            }

            db.withTransaction {
                // This phone's own settings (setup done, the backup folder, the card's days) stay;
                // only the net worth history comes from the file.
                val phoneSettings = db.state().withPrefix("").filterNot { it.key.startsWith(StateKeys.NET_WORTH_PREFIX) }
                db.clearAllTables()
                phoneSettings.forEach { db.state().put(it) }
                backup.accounts.forEach { db.accounts().upsert(it) }
                backup.smsSenders.forEach { db.accounts().addSender(it) }
                backup.categories.forEach { db.categories().upsert(it) }
                backup.transactions.forEach { db.transactions().upsert(it) }
                backup.planSettings?.let { db.plan().upsertSettings(it) }
                backup.dayTypes.forEach { db.plan().upsertDayType(it) }
                backup.weekdays.forEach { db.plan().upsertWeekday(it) }
                backup.bills.forEach { db.plan().upsertBill(it) }
                backup.plannedMoves.forEach { db.plan().upsertMove(it) }
                backup.parserRules.forEach { db.capture().upsertRule(it) }
                backup.merchantRules.forEach { db.capture().upsertMerchantRule(it) }
                backup.needsReview.forEach { db.capture().addReview(it) }
                backup.reconciles.forEach { db.state().addReconcile(it) }
                backup.kv.forEach { db.state().put(it) }
                backup.loans.forEach { db.trackers().upsertLoan(it) }
                backup.sips.forEach { db.trackers().upsertSip(it) }
                backup.holdings.forEach { db.trackers().upsertHolding(it) }
                backup.goals.forEach { db.trackers().upsertGoal(it) }
                backup.lendings.forEach { db.trackers().upsertLending(it) }
            }

            BackupResult.Restored(backup.transactions.size, backup.accounts.size)
        }.getOrElse {
            Log.e(TAG, "restore failed", it)
            BackupResult.Failed(it.message ?: "Restore failed")
        }
    }

    /**
     * Empties the ledger: every account, payment, plan and tracker. The categories come back
     * on the next launch because the seeder puts them there; nothing else does.
     *
     * There is no undo, so the only caller asks twice. Take a backup first — the export button
     * is right above it.
     */
    suspend fun startFresh() = withContext(Dispatchers.IO) {
        db.withTransaction { db.clearAllTables() }
    }

    private fun write(folder: DocumentFile, name: String, mime: String, content: String) {
        folder.findFile(name)?.delete()
        val file = folder.createFile(mime, name)
            ?: error("Could not create $name in the chosen folder")
        context.contentResolver.openOutputStream(file.uri, "w")?.use { out ->
            out.write(content.toByteArray())
        } ?: error("Could not open $name for writing")
    }

    companion object {
        const val KEY_TREE = "backup_tree_uri"
        const val KEY_LAST = "backup_last_at"
        private const val TAG = "MoneyBackup"
    }
}
