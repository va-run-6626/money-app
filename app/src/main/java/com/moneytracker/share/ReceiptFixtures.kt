package com.moneytracker.share

import android.content.Context
import android.util.Log
import com.moneytracker.domain.receipt.OcrSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Writes a real recognition result to a file so it can become a test fixture.
 *
 * Templates have to be built against what the recogniser actually produces — mangled references,
 * decorative noise and all — not against what a receipt looks like to a human. Unit tests cannot
 * run the recogniser, so the readings come off the phone this way and live in the test resources.
 */
object ReceiptFixtures {

    private const val TAG = "MoneyOcr"
    private val json = Json { prettyPrint = true }

    suspend fun save(context: Context, snapshot: OcrSnapshot): String = withContext(Dispatchers.IO) {
        runCatching {
            val folder = File(context.getExternalFilesDir(null), "receipts").apply { mkdirs() }
            val file = File(folder, "receipt-${System.currentTimeMillis()}.json")
            file.writeText(json.encodeToString(OcrSnapshot.serializer(), snapshot))
            Log.i(TAG, "fixture written to ${file.absolutePath}")
            "Saved ${snapshot.lines.size} lines to ${file.name}"
        }.getOrElse {
            Log.w(TAG, "could not save fixture", it)
            "Could not save: ${it.message}"
        }
    }
}
