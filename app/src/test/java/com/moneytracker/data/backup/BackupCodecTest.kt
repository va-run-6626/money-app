package com.moneytracker.data.backup

import com.moneytracker.data.local.AccountEntity
import com.moneytracker.data.local.CategoryEntity
import com.moneytracker.data.local.KvEntity
import com.moneytracker.data.local.LendingEntity
import com.moneytracker.data.local.PlanSettingsEntity
import com.moneytracker.data.local.TransactionEntity
import com.moneytracker.domain.MoneyClock
import com.moneytracker.domain.model.AccountType
import com.moneytracker.domain.model.CategoryGroup
import com.moneytracker.domain.model.TxKind
import com.moneytracker.domain.model.TxSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class BackupCodecTest {

    @Test
    fun roundTripEquality() {
        val t0 = MoneyClock.startOfDay(LocalDate.of(2026, 12, 1))
        val original = BackupFile(
            schemaVersion = BackupCodec.SCHEMA_VERSION,
            exportedAt = t0 + 1000L,
            accounts = listOf(
                AccountEntity(id = 1, name = "SBI", type = AccountType.HUB, openingMinor = 1293100, openingAt = t0),
                AccountEntity(id = 2, name = "Old", type = AccountType.SPEND, openingAt = t0, archived = true),
            ),
            categories = listOf(
                CategoryEntity(id = 10, group = CategoryGroup.DAILY, name = "Lunch", useCount = 4),
            ),
            transactions = listOf(
                TransactionEntity(
                    id = 5,
                    kind = TxKind.SPENDING,
                    amountMinor = 25000,
                    accountId = 1,
                    occurredAt = t0 + 3600_000L,
                    categoryGroup = CategoryGroup.DAILY,
                    categoryId = 10,
                    counterparty = "RAJU TEA",
                    note = "Evening chai",
                    source = TxSource.SMS,
                    upiRef = "412345678901",
                    createdAt = t0 + 3600_000L,
                ),
            ),
            planSettings = PlanSettingsEntity(netSalaryMinor = 5000000, salaryDay = 17, funPerMonthMinor = 200000),
        )

        val encoded = BackupCodec.encode(original)
        val decoded = BackupCodec.decode(encoded).getOrThrow()
        assertEquals(original, decoded)
    }

    @Test
    fun refusesNewerSchemaVersion() {
        val future = BackupFile(
            schemaVersion = 99,
            exportedAt = MoneyClock.startOfDay(LocalDate.of(2026, 12, 1)),
        )
        val encoded = BackupCodec.encode(future)
        val result = BackupCodec.decode(encoded)
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message?.contains("newer version") == true)
    }

    @Test
    fun csvEscapesCommaQuoteAndNewline() {
        val t0 = MoneyClock.startOfDay(LocalDate.of(2026, 12, 7))
        val accounts = listOf(AccountEntity(id = 1, name = "Slice", type = AccountType.SPEND, openingAt = t0))
        val tx = TransactionEntity(
            id = 1,
            kind = TxKind.SPENDING,
            amountMinor = 12350,
            accountId = 1,
            occurredAt = t0,
            categoryGroup = CategoryGroup.FUN,
            counterparty = "Joe's, \"Best\"\nCafe",
            note = "Line 1\nLine 2",
            source = TxSource.MANUAL,
            createdAt = t0,
        )

        val csv = BackupCodec.transactionsCsv(listOf(tx), accounts)
        assertTrue(csv.contains("\"Joe's, \"\"Best\"\"\nCafe\""))
        assertTrue(csv.contains("\"Line 1\nLine 2\""))
        assertTrue(csv.contains("123.50"))
    }

    @Test
    fun emptyDatabaseExport() {
        val empty = BackupFile(schemaVersion = BackupCodec.SCHEMA_VERSION, exportedAt = 0L)
        val decoded = BackupCodec.decode(BackupCodec.encode(empty)).getOrThrow()
        assertEquals(empty, decoded)

        val csv = BackupCodec.transactionsCsv(emptyList(), emptyList())
        assertEquals(1, csv.lines().size)
        assertTrue(csv.startsWith("id,when,kind,amount,"))
    }

    @Test
    fun lendingAndItsEntriesRoundTrip() {
        val t0 = MoneyClock.startOfDay(LocalDate.of(2026, 12, 8))
        val original = BackupFile(
            exportedAt = t0,
            accounts = listOf(AccountEntity(id = 1, name = "Hub", type = AccountType.HUB, openingAt = t0)),
            transactions = listOf(
                TransactionEntity(
                    id = 9,
                    kind = TxKind.PASS_THROUGH,
                    amountMinor = 300000,
                    accountId = 1,
                    occurredAt = t0,
                    counterparty = "Demo friend",
                    source = TxSource.MANUAL,
                    createdAt = t0,
                    lendingId = 4,
                ),
            ),
            lendings = listOf(
                LendingEntity(id = 4, person = "Demo friend", what = "train ticket", amountMinor = 300000, startedAt = t0, accountId = 1),
            ),
            kv = listOf(KvEntity("net_worth_2026-11", "18446000")),
        )
        val decoded = BackupCodec.decode(BackupCodec.encode(original)).getOrThrow()
        assertEquals(original, decoded)
        assertEquals(3, BackupCodec.SCHEMA_VERSION)
    }

    /** A file written before lending existed still opens, and simply has none. */
    @Test
    fun schemaTwoFileReadsWithNoLending() {
        val text = """
            {
              "schemaVersion": 2,
              "exportedAt": 1,
              "transactions": [
                {"id": 1, "kind": "SPENDING", "amountMinor": 100, "accountId": 1,
                 "occurredAt": 1, "source": "MANUAL", "createdAt": 1}
              ],
              "loans": []
            }
        """.trimIndent()
        val decoded = BackupCodec.decode(text).getOrThrow()
        assertEquals(2, decoded.schemaVersion)
        assertTrue(decoded.lendings.isEmpty())
        assertEquals(null, decoded.transactions.single().lendingId)
    }
}
