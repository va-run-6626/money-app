package com.moneytracker.nudge

import android.content.Context
import com.moneytracker.MoneyApp
import com.moneytracker.capture.Notifier
import com.moneytracker.data.repo.StateKeys
import com.moneytracker.di.AppContainer
import com.moneytracker.domain.MoneyClock
import com.moneytracker.domain.nudge.NudgeRules
import com.moneytracker.domain.text.AppSource

/**
 * The nudge itself: was a payment app open, has it had time to settle, and is there nothing in
 * the ledger around then? Ask once if so.
 *
 * Two things call this — a four-minute alarm, and a fifteen-minute worker as a net for when the
 * phone was asleep and the alarm was deferred. Both end up here so there is one set of rules.
 */
object NudgeCheck {

    const val KEY_LAST_CHECK = "usage_last_checked"
    const val KEY_LAST_NUDGE = "usage_last_nudge"

    private const val DEFAULT_LOOKBACK_MS = 60 * 60 * 1000L
    private const val RECORDED_LOOKBACK_MS = 3 * 60 * 60 * 1000L

    /** @return false only when something went wrong and the caller should try again. */
    suspend fun runOnce(context: Context): Boolean {
        val app = context.applicationContext as? MoneyApp ?: return true
        val container = app.container

        // The switch on the last setup screen, and in Settings.
        if (container.state.get(StateKeys.NUDGE_AFTER_PAYMENT) == "0") return true

        val watcher = UsageWatcher(context.applicationContext)
        if (!watcher.hasAccess()) return true

        return runCatching {
            val now = MoneyClock.now()
            val since = container.state.get(KEY_LAST_CHECK)?.toLongOrNull()
                ?: (now - DEFAULT_LOOKBACK_MS)

            val visits = watcher.visitsSince(since, now, AppSource.WATCHED_PACKAGES)
            val recorded = container.transactions
                .monthWindow(now - RECORDED_LOOKBACK_MS, now)
                .map { it.occurredAt }
            val lastNudge = container.state.get(KEY_LAST_NUDGE)?.toLongOrNull()

            NudgeRules.decide(visits, recorded, lastNudge, now)?.let { visit ->
                val label = AppSource.presetFor(visit.packageName)?.label ?: "a payment app"
                Notifier.askIfYouPaid(
                    context.applicationContext,
                    label,
                    visit.endedAt,
                    accountFor(container, visit.packageName),
                )
                container.state.put(KEY_LAST_NUDGE, now.toString())
            }

            // A visit still inside its settle window must stay visible to the next check, so
            // the watermark never moves past something we have not decided about yet.
            val undecided = visits.filter { now - it.endedAt < NudgeRules.SETTLE_MS }
            val watermark = undecided.minOfOrNull { it.startedAt } ?: now
            container.state.put(KEY_LAST_CHECK, watermark.toString())
            true
        }.getOrElse { false }
    }

    /** The account that app pays from, when the user has linked it. */
    private suspend fun accountFor(container: AppContainer, packageName: String): Long? =
        container.accounts.allSenders()
            .firstOrNull { AppSource.matches(it.senderId, packageName) }
            ?.accountId
}
