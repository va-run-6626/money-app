package com.moneytracker.notify

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import com.moneytracker.MoneyApp
import com.moneytracker.domain.MoneyClock
import com.moneytracker.domain.sms.NotificationSource
import com.moneytracker.domain.sms.SmsParser
import com.moneytracker.sms.IngestResult
import com.moneytracker.sms.Notifier
import kotlinx.coroutines.launch

/**
 * The second capture channel: payments that a payment app confirms with a push instead of the bank
 * sending an SMS. Slice posts these on its own "transactional" channel, and GPay and PhonePe post
 * some too.
 *
 * Only notifications from packages the user has linked to an account (as `app:<package>`) are ever
 * looked at, and the text is handed to exactly the same parser, dedupe and merchant rules as an
 * SMS, so one payment seen on both channels stays one transaction.
 */
class PaymentNotificationListener : NotificationListenerService() {

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val packageName = sbn.packageName ?: return
        if (packageName == applicationContext.packageName) return

        val notification = sbn.notification ?: return
        // Ongoing bars (music, downloads) and group headers carry no payment of their own.
        if (notification.flags and Notification.FLAG_ONGOING_EVENT != 0) return
        if (notification.flags and Notification.FLAG_GROUP_SUMMARY != 0) return

        val extras = notification.extras ?: return
        val body = NotificationSource.bodyFrom(
            extras.getCharSequence(Notification.EXTRA_TITLE)?.toString(),
            extras.getCharSequence(Notification.EXTRA_TEXT)?.toString(),
            extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString(),
            extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString(),
        )
        if (body.isBlank()) return

        // Cheap filter first: most notifications are chats and offers, and should never reach the
        // database. Anything financial-looking from a linked app goes the full distance.
        if (!SmsParser.looksFinancial(body)) return

        // Apps repost and update the same notification; only look at each text once in a while.
        if (!firstSightOf(packageName, body, sbn.postTime)) return

        val app = applicationContext as? MoneyApp ?: return
        app.container.scope.launch {
            try {
                val result = app.container.smsIngest.handleNotification(
                    packageName = packageName,
                    body = body,
                    postedAt = sbn.postTime.takeIf { it > 0 } ?: MoneyClock.now(),
                )
                when (result) {
                    is IngestResult.Captured ->
                        if (!result.autoClassified) {
                            Notifier.askWhatThisWas(this@PaymentNotificationListener, app.container, result)
                        }
                    is IngestResult.Unreadable ->
                        Log.i(TAG, "Kept an unreadable payment notification for review")
                    is IngestResult.Duplicate ->
                        Log.i(TAG, "Payment already captured on the other channel")
                    IngestResult.Ignored -> Unit
                }
            } catch (t: Throwable) {
                Log.e(TAG, "Notification capture failed", t)
            }
        }
    }

    /** No work to do when a notification is swiped away. */
    override fun onNotificationRemoved(sbn: StatusBarNotification) = Unit

    private fun firstSightOf(packageName: String, body: String, postedAt: Long): Boolean {
        val key = packageName + '|' + body
        val now = if (postedAt > 0) postedAt else MoneyClock.now()
        synchronized(recentlySeen) {
            recentlySeen.entries.removeAll { now - it.value > REPEAT_WINDOW_MS }
            if (recentlySeen.containsKey(key)) return false
            recentlySeen[key] = now
            return true
        }
    }

    companion object {
        private const val TAG = "MoneyNotify"

        /** An identical text from the same app inside this window is the same post, updated. */
        private const val REPEAT_WINDOW_MS = 2 * 60 * 1000L

        private val recentlySeen = LinkedHashMap<String, Long>()

        /** Whether the user has granted notification access to this app. */
        fun isEnabled(context: Context): Boolean {
            val flat = Settings.Secure.getString(
                context.contentResolver,
                "enabled_notification_listeners",
            ).orEmpty()
            val component = ComponentName(context, PaymentNotificationListener::class.java)
            return flat.split(':').any {
                val parsed = ComponentName.unflattenFromString(it)
                parsed != null && parsed.packageName == context.packageName &&
                    parsed.className == component.className
            }
        }
    }
}
