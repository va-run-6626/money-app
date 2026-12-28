package com.moneytracker.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import com.moneytracker.domain.model.CategoryGroup
import com.moneytracker.domain.model.TxKind
import kotlinx.coroutines.flow.Flow

@Dao
interface AccountDao {
    @Query("SELECT * FROM accounts WHERE archived = 0 ORDER BY sortOrder, name")
    fun observeActive(): Flow<List<AccountEntity>>

    @Query("SELECT * FROM accounts ORDER BY archived, sortOrder, name")
    fun observeAll(): Flow<List<AccountEntity>>

    @Query("SELECT * FROM accounts WHERE id = :id")
    suspend fun byId(id: Long): AccountEntity?

    @Query("SELECT * FROM accounts WHERE archived = 0 ORDER BY sortOrder, name")
    suspend fun activeNow(): List<AccountEntity>

    @Query("SELECT * FROM accounts ORDER BY archived, sortOrder, name")
    suspend fun allAccounts(): List<AccountEntity>

    @Query("SELECT COUNT(*) FROM accounts")
    suspend fun count(): Int

    @Query("SELECT MIN(openingAt) FROM accounts")
    fun observeFirstOpening(): Flow<Long?>

    @Upsert
    suspend fun upsert(account: AccountEntity): Long

    @Delete
    suspend fun delete(account: AccountEntity)

    @Query("SELECT * FROM sms_senders ORDER BY senderId")
    fun observeSenders(): Flow<List<SmsSenderEntity>>

    @Query("SELECT * FROM sms_senders WHERE accountId = :accountId")
    suspend fun sendersOf(accountId: Long): List<SmsSenderEntity>

    @Query("SELECT * FROM sms_senders")
    suspend fun allSenders(): List<SmsSenderEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addSender(sender: SmsSenderEntity): Long

    @Query("DELETE FROM sms_senders WHERE id = :id")
    suspend fun removeSender(id: Long)
}

@Dao
interface CategoryDao {
    @Query("SELECT * FROM categories WHERE archived = 0 ORDER BY grp, name")
    fun observeActive(): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories WHERE archived = 0 AND grp = :group ORDER BY name")
    fun observeGroup(group: CategoryGroup): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories WHERE archived = 0 ORDER BY useCount DESC, name LIMIT :limit")
    suspend fun mostUsed(limit: Int): List<CategoryEntity>

    @Query("SELECT * FROM categories ORDER BY archived, grp, name")
    suspend fun allCategories(): List<CategoryEntity>

    @Query("SELECT COUNT(*) FROM categories")
    suspend fun count(): Int

    @Query("UPDATE categories SET useCount = useCount + 1 WHERE id = :id")
    suspend fun bumpUse(id: Long)

    @Upsert
    suspend fun upsert(category: CategoryEntity): Long

    @Delete
    suspend fun delete(category: CategoryEntity)
}

@Dao
interface TransactionDao {
    @Query("SELECT * FROM transactions WHERE occurredAt >= :from AND occurredAt < :to ORDER BY occurredAt DESC, id DESC")
    fun observeBetween(from: Long, to: Long): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM transactions WHERE occurredAt >= :from AND occurredAt < :to ORDER BY occurredAt DESC, id DESC")
    suspend fun between(from: Long, to: Long): List<TransactionEntity>

    @Query("SELECT * FROM transactions ORDER BY occurredAt DESC, id DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM transactions ORDER BY occurredAt, id")
    fun observeAll(): Flow<List<TransactionEntity>>

    @Query("SELECT MIN(occurredAt) FROM transactions WHERE kind = :kind")
    fun observeFirst(kind: TxKind): Flow<Long?>

    @Query("SELECT * FROM transactions ORDER BY occurredAt, id")
    suspend fun all(): List<TransactionEntity>

    @Query("SELECT * FROM transactions WHERE needsCategory = 1 ORDER BY occurredAt DESC")
    fun observeNeedsCategory(): Flow<List<TransactionEntity>>

    @Query("SELECT COUNT(*) FROM transactions WHERE needsCategory = 1")
    fun observeNeedsCategoryCount(): Flow<Int>

    @Query("SELECT * FROM transactions WHERE id = :id")
    suspend fun byId(id: Long): TransactionEntity?

    @Query("SELECT * FROM transactions WHERE lendingId = :lendingId ORDER BY occurredAt, id")
    suspend fun byLending(lendingId: Long): List<TransactionEntity>

    @Query("SELECT * FROM transactions WHERE upiRef = :ref LIMIT 1")
    suspend fun byUpiRef(ref: String): TransactionEntity?

    /** Dedupe fallback: same account, amount and direction inside a time window. */
    @Query(
        """
        SELECT * FROM transactions
        WHERE accountId = :accountId AND amountMinor = :amountMinor AND inflow = :inflow
          AND occurredAt >= :from AND occurredAt <= :to
        LIMIT 1
        """,
    )
    suspend fun similar(
        accountId: Long,
        amountMinor: Long,
        inflow: Boolean,
        from: Long,
        to: Long,
    ): TransactionEntity?

    /** Transfer pairing candidates: opposite direction, same amount, not already paired. */
    @Query(
        """
        SELECT * FROM transactions
        WHERE amountMinor = :amountMinor AND inflow = :inflow AND accountId != :excludeAccountId
          AND transferGroupId IS NULL
          AND occurredAt >= :from AND occurredAt <= :to
        ORDER BY ABS(occurredAt - :around)
        """,
    )
    suspend fun pairingCandidates(
        amountMinor: Long,
        inflow: Boolean,
        excludeAccountId: Long,
        from: Long,
        to: Long,
        around: Long,
    ): List<TransactionEntity>

    @Upsert
    suspend fun upsert(tx: TransactionEntity): Long

    @Delete
    suspend fun delete(tx: TransactionEntity)

    @Query("UPDATE transactions SET transferGroupId = :groupId WHERE id IN (:ids)")
    suspend fun setTransferGroup(ids: List<Long>, groupId: Long)

    @Query("SELECT MAX(transferGroupId) FROM transactions")
    suspend fun maxTransferGroup(): Long?

    @Query("DELETE FROM transactions")
    suspend fun deleteAll()
}

@Dao
interface PlanDao {
    @Query("SELECT * FROM plan_settings WHERE id = 1")
    fun observeSettings(): Flow<PlanSettingsEntity?>

    @Query("SELECT * FROM plan_settings WHERE id = 1")
    suspend fun settings(): PlanSettingsEntity?

    @Upsert
    suspend fun upsertSettings(settings: PlanSettingsEntity)

    @Query("SELECT * FROM plan_day_types ORDER BY name")
    fun observeDayTypes(): Flow<List<DayTypeEntity>>

    @Query("SELECT * FROM plan_day_types ORDER BY name")
    suspend fun dayTypes(): List<DayTypeEntity>

    @Upsert
    suspend fun upsertDayType(dayType: DayTypeEntity): Long

    @Delete
    suspend fun deleteDayType(dayType: DayTypeEntity)

    @Query("SELECT * FROM plan_weekdays ORDER BY weekday")
    fun observeWeekdays(): Flow<List<WeekdayMapEntity>>

    @Query("SELECT * FROM plan_weekdays ORDER BY weekday")
    suspend fun weekdays(): List<WeekdayMapEntity>

    @Upsert
    suspend fun upsertWeekday(map: WeekdayMapEntity)

    @Query("SELECT * FROM plan_bills ORDER BY name")
    fun observeBills(): Flow<List<BillEntity>>

    @Query("SELECT * FROM plan_bills WHERE enabled = 1 ORDER BY name")
    suspend fun bills(): List<BillEntity>

    @Query("SELECT * FROM plan_bills ORDER BY name")
    suspend fun allBills(): List<BillEntity>

    @Upsert
    suspend fun upsertBill(bill: BillEntity): Long

    @Delete
    suspend fun deleteBill(bill: BillEntity)

    @Query("SELECT * FROM plan_moves ORDER BY dayOfMonth, label")
    fun observeMoves(): Flow<List<PlannedMoveEntity>>

    @Query("SELECT * FROM plan_moves WHERE enabled = 1 ORDER BY dayOfMonth, label")
    suspend fun moves(): List<PlannedMoveEntity>

    @Query("SELECT * FROM plan_moves ORDER BY dayOfMonth, label")
    suspend fun allMoves(): List<PlannedMoveEntity>

    @Upsert
    suspend fun upsertMove(move: PlannedMoveEntity): Long

    @Delete
    suspend fun deleteMove(move: PlannedMoveEntity)
}

@Dao
interface CaptureDao {
    @Query("SELECT * FROM parser_rules WHERE enabled = 1 ORDER BY priority, id")
    suspend fun activeRules(): List<ParserRuleEntity>

    @Query("SELECT * FROM parser_rules ORDER BY priority, id")
    suspend fun allRules(): List<ParserRuleEntity>

    @Query("SELECT * FROM parser_rules ORDER BY priority, id")
    fun observeRules(): Flow<List<ParserRuleEntity>>

    @Query("SELECT COUNT(*) FROM parser_rules")
    suspend fun ruleCount(): Int

    @Upsert
    suspend fun upsertRule(rule: ParserRuleEntity): Long

    @Delete
    suspend fun deleteRule(rule: ParserRuleEntity)

    @Query("SELECT * FROM needs_review WHERE resolvedAt IS NULL ORDER BY receivedAt DESC")
    fun observeOpenReviews(): Flow<List<NeedsReviewEntity>>

    @Query("SELECT COUNT(*) FROM needs_review WHERE resolvedAt IS NULL")
    fun observeOpenReviewCount(): Flow<Int>

    @Query("SELECT * FROM needs_review ORDER BY receivedAt DESC")
    suspend fun allReviews(): List<NeedsReviewEntity>

    @Insert
    suspend fun addReview(review: NeedsReviewEntity): Long

    @Query("UPDATE needs_review SET resolvedAt = :at, createdTxId = :txId WHERE id = :id")
    suspend fun resolveReview(id: Long, at: Long, txId: Long?)

    @Query("SELECT COUNT(*) FROM needs_review WHERE body = :body AND sender = :sender AND resolvedAt IS NULL")
    suspend fun reviewExists(sender: String, body: String): Int

    @Query("SELECT * FROM scan_state WHERE id = 1")
    suspend fun scanState(): ScanStateEntity?

    @Upsert
    suspend fun upsertScanState(state: ScanStateEntity)

    @Query("SELECT * FROM merchant_rules ORDER BY pattern")
    fun observeMerchantRules(): Flow<List<MerchantRuleEntity>>

    @Query("SELECT * FROM merchant_rules WHERE enabled = 1 ORDER BY LENGTH(pattern) DESC, id")
    suspend fun activeMerchantRules(): List<MerchantRuleEntity>

    @Query("SELECT * FROM merchant_rules ORDER BY pattern")
    suspend fun allMerchantRules(): List<MerchantRuleEntity>

    @Query("SELECT * FROM merchant_rules WHERE pattern = :pattern LIMIT 1")
    suspend fun merchantRuleByPattern(pattern: String): MerchantRuleEntity?

    @Upsert
    suspend fun upsertMerchantRule(rule: MerchantRuleEntity): Long

    @Delete
    suspend fun deleteMerchantRule(rule: MerchantRuleEntity)
}

@Dao
interface StateDao {
    @Insert
    suspend fun addReconcile(entry: ReconcileEntity): Long

    @Query("SELECT * FROM reconcile_log ORDER BY checkedAt DESC LIMIT :limit")
    fun observeReconciles(limit: Int): Flow<List<ReconcileEntity>>

    @Query("SELECT * FROM reconcile_log ORDER BY checkedAt")
    suspend fun allReconciles(): List<ReconcileEntity>

    @Query("SELECT value FROM kv WHERE key = :key")
    suspend fun get(key: String): String?

    @Query("SELECT value FROM kv WHERE key = :key")
    fun observe(key: String): Flow<String?>

    @Upsert
    suspend fun put(entry: KvEntity)

    @Query("DELETE FROM kv WHERE key = :key")
    suspend fun remove(key: String)

    /** Every key that starts with [prefix]; compared exactly, since LIKE treats `_` as a wildcard. */
    @Query("SELECT * FROM kv WHERE substr(key, 1, length(:prefix)) = :prefix ORDER BY key")
    suspend fun withPrefix(prefix: String): List<KvEntity>

    @Query("SELECT * FROM kv WHERE substr(key, 1, length(:prefix)) = :prefix ORDER BY key")
    fun observeWithPrefix(prefix: String): Flow<List<KvEntity>>
}
