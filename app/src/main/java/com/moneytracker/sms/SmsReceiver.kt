package com.moneytracker.sms

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import android.util.Log
import com.moneytracker.MoneyApp
import com.moneytracker.domain.MoneyClock
import kotlinx.coroutines.launch

/**
 * Catches payments the moment the bank texts. Anything this misses (phone off, receiver not run)
 * is picked up later by [SmsScanner], so a missed broadcast is never a lost payment.
 */
class SmsReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent) ?: return
        if (messages.isEmpty()) return

        // Long SMS arrives in parts; join them back per sender before parsing.
        val bySender = messages.groupBy { it.originatingAddress.orEmpty() }
        val app = context.applicationContext as MoneyApp
        val pending = goAsync()

        app.container.scope.launch {
            try {
                bySender.forEach { (sender, parts) ->
                    if (sender.isBlank()) return@forEach
                    val body = parts.joinToString("") { it.messageBody.orEmpty() }
                    val at = parts.firstOrNull()?.timestampMillis ?: MoneyClock.now()
                    // Always leave a trace of what arrived: an SMS that is ignored because no
                    // account is linked must not look the same as no SMS arriving at all.
                    Log.i(TAG, "sms from $sender (${body.length} chars)")
                    when (val result = app.container.smsIngest.handle(sender, body, at)) {
                        is IngestResult.Captured -> {
                            Log.i(TAG, "captured ${result.amountMinor} paise from $sender")
                            if (!result.autoClassified) {
                                Notifier.askWhatThisWas(context, app.container, result)
                            }
                        }
                        is IngestResult.Unreadable ->
                            Log.i(TAG, "kept an unreadable financial SMS from $sender for review")
                        is IngestResult.Duplicate ->
                            Log.i(TAG, "already had this payment from $sender")
                        IngestResult.Ignored ->
                            Log.i(TAG, "ignored: $sender is not linked to an account, or not financial")
                    }
                }
                app.container.capture.setLastScannedAt(MoneyClock.now())
            } catch (t: Throwable) {
                Log.e(TAG, "SMS capture failed", t)
            } finally {
                pending.finish()
            }
        }
    }

    private companion object {
        const val TAG = "MoneySms"
    }
}
