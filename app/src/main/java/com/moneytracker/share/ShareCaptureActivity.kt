package com.moneytracker.share

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.content.IntentCompat
import com.moneytracker.ui.theme.MoneyTheme

/**
 * Capture a payment by sharing its receipt — a screenshot, a PDF or plain text — into the app.
 *
 * This is the only capture route left open: the banks have gone quiet, payment apps post no
 * notification, and reading their screens makes them refuse to pay. It is also the only one where
 * nothing is ever recorded without the user looking at it first.
 */
class ShareCaptureActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        setContent {
            MoneyTheme {
                ShareReceiptScreen(
                    sharedText = extractText(intent),
                    sharedImage = extractImage(intent),
                    onClose = { finish() },
                )
            }
        }
    }

    private fun extractText(intent: Intent?): String {
        if (intent == null) return ""
        return listOfNotNull(
            intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString(),
            intent.getStringExtra(Intent.EXTRA_TEXT),
            intent.getStringExtra(Intent.EXTRA_SUBJECT),
        ).distinct().joinToString(" · ").trim()
    }

    /**
     * Apps attach an image in three different ways, and read permission rides on the clip data and
     * the data uri — taking only the stream extra fails for some senders.
     */
    private fun extractImage(intent: Intent?): Uri? {
        if (intent == null) return null
        IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
            ?.let { return it }
        IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
            ?.firstOrNull()
            ?.let { return it }
        intent.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri?.let { return it }
        return intent.data?.takeIf { it.scheme == "content" || it.scheme == "file" }
    }
}
