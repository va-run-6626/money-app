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
                    when (val result = app.container.smsIngest.handle(sender, body, at)) {
                        is IngestResult.Captured ->
                            if (!result.autoClassified) {
                                Notifier.askWhatThisWas(context, app.container, result)
                            }
                        is IngestResult.Unreadable ->
                            Log.i(TAG, "Kept an unreadable financial SMS for review")
                        else -> Unit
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
