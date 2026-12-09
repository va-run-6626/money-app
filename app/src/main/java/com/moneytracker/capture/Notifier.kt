package com.moneytracker.capture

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
     * The nudge: a payment app was open and nothing was recorded around that time. It cannot say
     * how much — the system does not know — so it offers the fastest possible way to type it.
     */
    fun askIfYouPaid(context: Context, appLabel: String, at: Long, accountId: Long?) {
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

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Did you pay with " + appLabel + "?")
            .setContentText("Nothing was recorded around then — tap to add it")
            .setAutoCancel(true)
            .setContentIntent(open)
            .addAction(0, "Add payment", open)

        runCatching { manager.notify(NUDGE_ID, builder.build()) }
    }

    /**
     * The one ask of the day, for money that came in. Nothing in the phone can tell us whether
     * anything did, so it is a question rather than a claim.
     */
    fun askWhatCameIn(context: Context) {
        val manager = NotificationManagerCompat.from(context)
        if (!manager.areNotificationsEnabled()) return
        ensureChannel(context)

        val intent = Intent(context, QuickAddActivity::class.java)
            .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(EXTRA_INFLOW, true)
        val open = PendingIntent.getActivity(
            context,
            END_OF_DAY_REQUEST,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Anything come in today?")
            .setContentText("Cash, or someone paying you back \u2014 tap to add it")
            .setAutoCancel(true)
            .setContentIntent(open)
            .addAction(0, "Add it", open)

        runCatching { manager.notify(END_OF_DAY_ID, builder.build()) }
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
