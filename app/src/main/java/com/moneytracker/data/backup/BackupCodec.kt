package com.moneytracker.data.backup

import com.moneytracker.data.local.AccountEntity
import com.moneytracker.data.local.TransactionEntity
import com.moneytracker.domain.Money
import com.moneytracker.domain.MoneyClock
import kotlinx.serialization.json.Json
import java.time.format.DateTimeFormatter

/** Turning the database into text and back. Pure: no Android, no file system. */
object BackupCodec {

    /**
     * 2 added the trackers: loans, standing investments, holdings and goals.
     * 3 added lending, the lending id on each entry, and net worth's month-end figures in kv.
     * A file from 2 or earlier reads as having no lending, which is what it had.
     */
    const val SCHEMA_VERSION: Int = 3

    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val stamp = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")

    fun encode(backup: BackupFile): String = json.encodeToString(BackupFile.serializer(), backup)

    /**
     * Reads a snapshot back. A file from a newer schema is refused, because silently ignoring
     * fields it does not understand would quietly lose data.
     */
    fun decode(text: String): Result<BackupFile> = runCatching {
        val parsed = json.decodeFromString(BackupFile.serializer(), text)
        require(parsed.schemaVersion <= SCHEMA_VERSION) {
            "This backup was written by a newer version of the app " +
                "(schema ${parsed.schemaVersion}, this app understands $SCHEMA_VERSION)."
        }
        parsed
    }

    /** A spreadsheet-friendly view of the transactions, for reading outside the app. */
    fun transactionsCsv(
        transactions: List<TransactionEntity>,
        accounts: List<AccountEntity>,
        categoryNames: Map<Long, String> = emptyMap(),
    ): String {
        val names = accounts.associate { it.id to it.name }
        val header = listOf(
            "id", "when", "kind", "amount", "direction", "account", "to account",
            "group", "category", "move kind", "income kind", "counterparty", "note",
            "source", "upi ref", "transfer group", "needs category",
        )
        val rows = transactions.sortedBy { it.occurredAt }.map { tx ->
            listOf(
                tx.id.toString(),
                MoneyClock.zoned(tx.occurredAt).format(stamp),
                tx.kind.name,
                Money.format(tx.amountMinor, withSymbol = false, forcePaise = true).replace(",", ""),
                if (tx.inflow) "in" else "out",
                names[tx.accountId] ?: tx.accountId.toString(),
                tx.counterAccountId?.let { names[it] ?: it.toString() } ?: "",
                tx.categoryGroup?.name ?: "",
                tx.categoryId?.let { categoryNames[it] ?: it.toString() } ?: "",
                tx.moveKind?.name ?: "",
                tx.incomeKind?.name ?: "",
                tx.counterparty ?: "",
                tx.note ?: "",
                tx.source.name,
                tx.upiRef ?: "",
                tx.transferGroupId?.toString() ?: "",
                if (tx.needsCategory) "yes" else "no",
            )
        }
        return (listOf(header) + rows).joinToString("\n") { line ->
            line.joinToString(",") { escape(it) }
        }
    }

    /** Anything with a comma, quote or newline is quoted, and inner quotes are doubled. */
    private fun escape(value: String): String =
        if (value.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) {
            "\"" + value.replace("\"", "\"\"") + "\""
        } else {
            value
        }

    fun fileStamp(millis: Long): String =
        MoneyClock.zoned(millis).format(DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmm"))
}
