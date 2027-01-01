package com.moneytracker.v1.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.moneytracker.v1.domain.SpendGroup
import java.io.File
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A phone that has version 1's file gets the new app, and nothing it held may change. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class UpdateTest {
    @Test fun `updating keeps every balance, loan and entry`() {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val made = Json.parseToJsonElement(File("schemas/com.moneytracker.v1.data.MoneyDb/1.json").readText())
            .jsonObject.getValue("database").jsonObject
        val file = app.getDatabasePath("money-v1.db").apply { parentFile!!.mkdirs() }
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            for (table in made.getValue("entities").jsonArray.map { it.jsonObject }) {
                val name = table.getValue("tableName").jsonPrimitive.content
                fun run(sql: String) = db.execSQL(sql.replace("\${TABLE_NAME}", name))
                run(table.getValue("createSql").jsonPrimitive.content)
                table["indices"]?.jsonArray?.forEach { run(it.jsonObject.getValue("createSql").jsonPrimitive.content) }
            }
            made.getValue("setupQueries").jsonArray.forEach { db.execSQL(it.jsonPrimitive.content) }
            db.execSQL("INSERT INTO start VALUES (1, '2027-01-02')")
            db.execSQL("INSERT INTO accounts (id, kind, name, open) VALUES (1, 'BANK', 'SBI', 800000)")
            db.execSQL("INSERT INTO loans (id, name, total, paid, `into`, date, addedAt) VALUES (1, 'Lender A', 500000, 100000, NULL, '2027-01-02', 5)")
            db.execSQL("INSERT INTO entries (id, type, amount, `from`, `to`, loan, note, date, addedAt) VALUES (1, 'OUT', 45050, 1, NULL, NULL, 'Dinner', '2027-01-03', 6)")
            db.execSQL("INSERT INTO entries (id, type, amount, `from`, `to`, loan, note, date, addedAt) VALUES (2, 'LOAN', 100000, 1, NULL, 1, '', '2027-01-03', 7)")
            db.version = 1
        }
        val db = MoneyDb.open(app)
        val ledger = runBlocking { Store(db).read()!! }
        db.close()
        assertEquals(654_950L, ledger.balance(1))
        assertEquals(654_950L - 300_000L, ledger.netWorth)
        assertEquals(listOf("Dinner", ""), ledger.entries.sortedBy { it.id }.map { it.note })
        assertEquals(setOf(SpendGroup.DAILY), ledger.entries.map { it.group }.toSet())
    }
}
