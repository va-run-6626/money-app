package com.moneytracker.sms

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Telephony
import android.util.Log
import androidx.core.content.ContextCompat
import com.moneytracker.data.repo.CaptureRepository
import com.moneytracker.domain.MoneyClock

data class ScanSummary(
    val read: Int = 0,
    val captured: Int = 0,
    val duplicates: Int = 0,
    val forReview: Int = 0,
    val skipped: Boolean = false,
)

/**
 * Reads the SMS inbox forward from the last scan. This is the safety net behind [SmsReceiver]:
 * whatever the broadcast missed, the next app open or the periodic worker picks up.
 */
class SmsScanner(
    private val context: Context,
    private val capture: CaptureRepository,
    private val ingest: SmsIngest,
) {

    fun canRead(): Boolean = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.READ_SMS,
    ) == PackageManager.PERMISSION_GRANTED

    /** Everything since the last scan. Safe to call often. */
    suspend fun catchUp(): ScanSummary = scanSince(capture.lastScannedAt())

    /** Onboarding's one-time look back over the last [days] days. */
    suspend fun backfill(days: Int = 30): ScanSummary {
        val since = MoneyClock.now() - days * 24L * 60 * 60 * 1000
        val summary = scanSince(since)
        if (!summary.skipped) capture.markBackfilled(MoneyClock.now())
        return summary
    }

    private suspend fun scanSince(since: Long): ScanSummary {
        if (!canRead()) return ScanSummary(skipped = true)
        val startedAt = MoneyClock.now()
        var read = 0
        var captured = 0
        var duplicates = 0
        var review = 0

        val projection = arrayOf(
            Telephony.Sms.ADDRESS,
            Telephony.Sms.BODY,
            Telephony.Sms.DATE,
        )
        val cursor = runCatching {
            context.contentResolver.query(
                Telephony.Sms.Inbox.CONTENT_URI,
                projection,
                "${Telephony.Sms.DATE} > ?",
                arrayOf(since.toString()),
                "${Telephony.Sms.DATE} ASC",
            )
        }.getOrNull() ?: return ScanSummary(skipped = true)

        cursor.use {
            val addressIndex = it.getColumnIndexOrThrow(Telephony.Sms.ADDRESS)
            val bodyIndex = it.getColumnIndexOrThrow(Telephony.Sms.BODY)
            val dateIndex = it.getColumnIndexOrThrow(Telephony.Sms.DATE)
            while (it.moveToNext()) {
                val sender = it.getString(addressIndex).orEmpty()
                val body = it.getString(bodyIndex).orEmpty()
                val at = it.getLong(dateIndex)
                if (sender.isBlank() || body.isBlank()) continue
                read++
                when (ingest.handle(sender, body, at)) {
                    is IngestResult.Captured -> captured++
                    is IngestResult.Duplicate -> duplicates++
                    is IngestResult.Unreadable -> review++
                    IngestResult.Ignored -> Unit
                }
            }
        }

        capture.setLastScannedAt(startedAt)
        Log.i(TAG, "scan read=$read captured=$captured dupes=$duplicates review=$review")
        return ScanSummary(read, captured, duplicates, review)
    }

    private companion object {
        const val TAG = "MoneySms"
    }
}
