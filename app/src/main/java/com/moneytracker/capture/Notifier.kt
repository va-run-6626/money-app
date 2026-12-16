package com.moneytracker.capture

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.moneytracker.R
import com.moneytracker.di.AppContainer
import com.moneytracker.domain.Money
import com.moneytracker.ui.MainActivity
import com.moneytracker.nudge.NudgeAnswerReceiver
import com.moneytracker.nudge.PaymentWatchService
import com.moneytracker.ui.quickadd.QuickAddActivity

/** The "₹250 to RAJU TEA STALL — what was this?" prompt and its one-tap answers. */
object Notifier {

    const val CHANNEL_ID = "capture"
    const val EXTRA_TX_ID = "tx_id"
    const val EXTRA_CATEGORY_ID = "category_id"
    const val EXTRA_GROUP = "category_group"
    const val EXTRA_ACCOUNT_ID = "account_id"
    const val EXTRA_WHEN = "when_millis"
    const val EXTRA_INFLOW = "inflow"
    const val EXTRA_AMOUNT = "amount_minor"
    const val EXTRA_LABEL = "app_label"
    /** Which screen MainActivity opens on: [OPEN_END_OF_DAY]. */
    const val EXTRA_OPEN = "open"
    const val OPEN_END_OF_DAY = "end_of_day"
    /** When the notification was posted, so the screen it opens is opened once per tap. */
    const val EXTRA_OPEN_AT = "open_at"
    /** The nudge's "Not yet" answer: the payment had not finished when we asked. */
    const val AMOUNT_NOT_YET = -1L

    /** The watcher's ongoing notification, which Android requires a foreground service to show. */
    const val WATCH_CHANNEL_ID = "watching"
    const val WATCH_ID = 424_247
    private const val WATCH_REQUEST = 424_248
    private const val NUDGE_ID = 424_242
    private const val NUDGE_REQUEST = 424_243
    private const val END_OF_DAY_ID = 424_245
    private const val END_OF_DAY_REQUEST = 424_246

    fun ensureChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                "Captured payments",
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply { description = "Asks what a payment caught from SMS was for" },
        )
    }

    suspend fun askWhatThisWas(
        context: Context,
        container: AppContainer,
        captured: IngestResult.Captured,
    ) {
        val manager = NotificationManagerCompat.from(context)
        if (!manager.areNotificationsEnabled()) return
        ensureChannel(context)

        val amount = Money.format(captured.amountMinor)
        val where = captured.counterparty?.takeIf { it.isNotBlank() }
        val title = when {
            captured.inflow && where != null -> "$amount from $where"
            captured.inflow -> "$amount received"
            where != null -> "$amount to $where"
            else -> "$amount paid"
        }

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(
                if (captured.pairedWith != null) {
                    "Looks like a move between your own accounts — what was this?"
                } else {
                    "What was this?"
                },
            )
            .setAutoCancel(true)
            .setContentIntent(openIntent(context, captured.txId))

        container.categories.mostUsed(2).forEach { category ->
            builder.addAction(
                0,
                category.name,
                categoryIntent(context, captured.txId, category.id, category.group.name),
            )
        }
        builder.addAction(0, "Other…", openIntent(context, captured.txId))

        runCatching { manager.notify(captured.txId.toInt(), builder.build()) }
    }

    /**
     * The nudge: a payment app was open and nothing was recorded around that time. The system
     * can't say how much, so it offers what you usually pay right after that app as one-tap
     * answers, "Other" to type it, and "Nothing" when there's room (Android shows three buttons).
     */
    /**
     * The watcher's own notification. Low importance and silent, but it cannot be hidden: Android
     * requires a foreground service to say it is running. The action turns the watcher off rather
     * than only dismissing the notification, because a notification you cannot remove and a
     * setting you cannot find is how apps earn their reputation.
     */
    fun watching(context: Context): Notification {
        val manager = context.getSystemService(NotificationManager::class.java)
        if (manager != null && manager.getNotificationChannel(WATCH_CHANNEL_ID) == null) {
            manager.createNotificationChannel(
                NotificationChannel(
                    WATCH_CHANNEL_ID,
                    "Watching for payments",
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    description = "Shown while Money watches for a payment app being closed"
                    setShowBadge(false)
                },
            )
        }
        val stop = PendingIntent.getService(
            context,
            WATCH_REQUEST,
            Intent(context, PaymentWatchService::class.java).setAction(PaymentWatchService.ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(context, WATCH_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Watching for payments")
            .setContentText("So the nudge arrives about half a minute after you pay.")
            .setOngoing(true)
            .setSilent(true)
            .setShowWhen(false)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .addAction(0, "Turn off", stop)
            .build()
    }

    fun askIfYouPaid(context: Context, appLabel: String, at: Long, accountId: Long?, amounts: List<Long>) {
        val manager = NotificationManagerCompat.from(context)
        if (!manager.areNotificationsEnabled()) return
        ensureChannel(context)

        val intent = Intent(context, QuickAddActivity::class.java)
            .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(EXTRA_ACCOUNT_ID, accountId ?: -1L)
            .putExtra(EXTRA_WHEN, at)
        val open = PendingIntent.getActivity(
            context,
            NUDGE_REQUEST,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val offered = amounts.take(2)
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setSubText(appLabel)
            .setContentTitle("Spend anything just now?")
            .setContentText(
                if (offered.isEmpty()) {
                    "Nothing was recorded after $appLabel. Tap to add it."
                } else {
                    "Tap an amount to log it, or swipe this away."
                },
            )
            .setAutoCancel(true)
            .setContentIntent(open)

        offered.forEachIndexed { index, amount ->
            builder.addAction(0, Money.format(amount), logIntent(context, index + 1, amount, at, accountId, appLabel))
        }
        // Android shows three actions. With a thirty-second settle the payment may still be going
        // through, so "Not yet" earns its place ahead of "Other" — and tapping the notification
        // itself already opens Quick add, which is what "Other" did.
        builder.addAction(0, "Not yet", logIntent(context, -1, AMOUNT_NOT_YET, at, accountId, appLabel))
        if (offered.isEmpty()) {
            builder.addAction(0, "Nothing", logIntent(context, 0, 0L, at, accountId, appLabel))
        }

        runCatching { manager.notify(NUDGE_ID, builder.build()) }
    }

    /** One of the nudge's buttons: log [amount], or with 0, just put the nudge away. */
    private fun logIntent(context: Context, slot: Int, amount: Long, at: Long, accountId: Long?, label: String): PendingIntent {
        val intent = Intent(context, NudgeAnswerReceiver::class.java)
            .putExtra(EXTRA_AMOUNT, amount)
            .putExtra(EXTRA_WHEN, at)
            .putExtra(EXTRA_ACCOUNT_ID, accountId ?: -1L)
            .putExtra(EXTRA_LABEL, label)
        return PendingIntent.getBroadcast(
            context,
            NUDGE_REQUEST + 10 + slot,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    /**
     * The one ask of the day, for money that came in. Nothing in the phone can tell us whether
     * anything did, so it is a question rather than a claim.
     */
    fun askWhatCameIn(context: Context) {
        val manager = NotificationManagerCompat.from(context)
        if (!manager.areNotificationsEnabled()) return
        ensureChannel(context)

        val intent = Intent(context, MainActivity::class.java)
            .setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(EXTRA_OPEN, OPEN_END_OF_DAY)
            .putExtra(EXTRA_OPEN_AT, System.currentTimeMillis())
        val open = PendingIntent.getActivity(
            context,
            END_OF_DAY_REQUEST,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Anything come in today?")
            .setContentText("Someone paying you back, or cash. Tap to see the day.")
            .setAutoCancel(true)
            .setContentIntent(open)

        runCatching { manager.notify(END_OF_DAY_ID, builder.build()) }
    }

    fun cancelEndOfDay(context: Context) {
        NotificationManagerCompat.from(context).cancel(END_OF_DAY_ID)
    }

    fun cancelNudge(context: Context) {
        NotificationManagerCompat.from(context).cancel(NUDGE_ID)
    }

    fun cancel(context: Context, txId: Long) {
        NotificationManagerCompat.from(context).cancel(txId.toInt())
    }

    private fun openIntent(context: Context, txId: Long): PendingIntent {
        val intent = Intent(context, MainActivity::class.java)
            .setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(EXTRA_TX_ID, txId)
        return PendingIntent.getActivity(
            context,
            txId.toInt(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun categoryIntent(
        context: Context,
        txId: Long,
        categoryId: Long,
        group: String,
    ): PendingIntent {
        val intent = Intent(context, CategorizeReceiver::class.java)
            .putExtra(EXTRA_TX_ID, txId)
            .putExtra(EXTRA_CATEGORY_ID, categoryId)
            .putExtra(EXTRA_GROUP, group)
        return PendingIntent.getBroadcast(
            context,
            (txId * 100 + categoryId).toInt(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
