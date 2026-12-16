package com.moneytracker.nudge

import android.content.Context
import com.moneytracker.MoneyApp
import com.moneytracker.capture.Notifier
import com.moneytracker.data.repo.StateKeys
import com.moneytracker.di.AppContainer
import com.moneytracker.domain.MoneyClock
import com.moneytracker.domain.model.TxKind
import com.moneytracker.domain.nudge.NudgeAmounts
import com.moneytracker.domain.nudge.NudgeRules
import com.moneytracker.domain.text.AppSource
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * The nudge itself: was a payment app open, has it had time to settle, and is there nothing in
 * the ledger around then? Ask once if so.
 *
 * Two things call this — a four-minute alarm, and a fifteen-minute worker as a net for when the
 * phone was asleep and the alarm was deferred. Both end up here so there is one set of rules.
 */
object NudgeCheck {

    const val KEY_LAST_CHECK = "usage_last_checked"

    /** Thirty seconds while the watcher is running, four minutes when it is not. */
    suspend fun settleFor(container: AppContainer): Long =
        if (container.state.get(StateKeys.FAST_NUDGES) == "0") NudgeRules.SETTLE_MS
        else NudgeRules.FAST_SETTLE_MS
    const val KEY_LAST_NUDGE = "usage_last_nudge"

    /**
     * When "Not yet" wants the question back. The alarm has one slot, and any later booking
     * replaces it, so the retry time is kept here too and every booking aims at whichever of the
     * two comes first.
     */
    const val KEY_RETRY_AT = "usage_retry_at"

    /**
     * The watcher and the alarm can both arrive here at once. Each reads and then writes the
     * watermark and the last-nudge time, so without this one run can undo the other's write,
     * a "Not yet" rewind included.
     */
    private val running = Mutex()

    private const val DEFAULT_LOOKBACK_MS = 60 * 60 * 1000L
    private const val RECORDED_LOOKBACK_MS = 3 * 60 * 60 * 1000L

    /** @return false only when something went wrong and the caller should try again. */
    suspend fun runOnce(context: Context): Boolean = running.withLock { checkNow(context) }

    /**
     * "Not yet" on a nudge: wind back the quiet period and the watermark so the same visit is
     * offered again in [retryMs]. Done under the same lock as a check, so a check already under
     * way cannot write over the rewind.
     */
    suspend fun askAgainLater(app: MoneyApp, visitStart: Long, visitEnd: Long, retryMs: Long) =
        running.withLock {
            val now = MoneyClock.now()
            app.container.state.put(KEY_LAST_NUDGE, (now - NudgeRules.QUIET_PERIOD_MS + retryMs).toString())
            val rewindTo = when {
                visitStart > 0 -> visitStart - 1_000
                visitEnd > 0 -> visitEnd - 60_000
                else -> 0L
            }
            if (rewindTo > 0) app.container.state.put(KEY_LAST_CHECK, rewindTo.toString())
            app.container.state.put(KEY_RETRY_AT, (now + retryMs).toString())
            NudgeAlarm.scheduleAt(app, now + retryMs)
        }

    private suspend fun checkNow(context: Context): Boolean {
        val app = context.applicationContext as? MoneyApp ?: run {
            NudgeAlarm.schedule(context.applicationContext)
            return true
        }
        val container = app.container

        // The switch on the last setup screen, and in Settings. The alarm chain keeps going
        // either way, so turning it back on, or granting usage access later, needs nothing else.
        if (container.state.get(StateKeys.NUDGE_AFTER_PAYMENT) == "0") {
            NudgeAlarm.schedule(context.applicationContext)
            return true
        }

        val watcher = UsageWatcher(context.applicationContext)
        if (!watcher.hasAccess()) {
            NudgeAlarm.schedule(context.applicationContext)
            return true
        }

        return runCatching {
            val now = MoneyClock.now()
            val since = container.state.get(KEY_LAST_CHECK)?.toLongOrNull()
                ?: (now - DEFAULT_LOOKBACK_MS)

            val settleMs = settleFor(container)
            val visits = watcher.visitsSince(since, now, AppSource.WATCHED_PACKAGES)
            val recorded = container.transactions
                .monthWindow(now - RECORDED_LOOKBACK_MS, now)
                .map { it.occurredAt }
            val lastNudge = container.state.get(KEY_LAST_NUDGE)?.toLongOrNull()

            // Remember when each finished visit ended, so the nudge can offer what you usually
            // pay right after that app.
            visits.filter { now - it.endedAt >= settleMs }
                .groupBy { it.packageName }
                .forEach { (pkg, done) ->
                    val key = visitsKey(pkg)
                    container.state.put(key, NudgeAmounts.remember(container.state.get(key), done.map { it.endedAt }))
                }

            NudgeRules.decide(visits, recorded, lastNudge, now, settleMs)?.let { visit ->
                ask(context.applicationContext, container, visit.packageName, visit.endedAt, visit.startedAt)
                container.state.put(KEY_LAST_NUDGE, now.toString())
                // Asked: any earlier "Not yet" has had its answer.
                container.state.put(KEY_RETRY_AT, "0")
            }

            // A visit still inside its settle window must stay visible to the next check, so
            // the watermark never moves past something we have not decided about yet.
            val undecided = visits.filter { now - it.endedAt < settleMs }
            val retryAt = container.state.get(KEY_RETRY_AT)?.toLongOrNull()?.takeIf { it > now }
            val pendingWatermark = undecided.minOfOrNull { it.startedAt } ?: now
            // While a "Not yet" is waiting, the quiet period it set keeps this check from asking,
            // and moving the watermark past the visit it rewound to would lose that visit before
            // the retry comes. So the watermark stays where the rewind put it until then.
            val watermark = if (retryAt != null) minOf(pendingWatermark, since) else pendingWatermark
            container.state.put(KEY_LAST_CHECK, watermark.toString())

            // Book the next look for the moment the earliest pending visit actually qualifies,
            // rather than a flat interval from now. A visit that ripened just after a check used
            // to wait a whole further cycle, which is where most of the delay came from.
            val ripensAt = undecided.minOfOrNull { it.endedAt + settleMs }
            val next = listOfNotNull(ripensAt, retryAt).minOrNull() ?: (now + NudgeAlarm.INTERVAL_MS)
            NudgeAlarm.scheduleAt(context.applicationContext, next)
            true
        }.getOrElse { false }
    }

    /** Posts the nudge for a visit to [packageName] that ended at [endedAt]. */
    suspend fun ask(
        context: Context,
        container: AppContainer,
        packageName: String,
        endedAt: Long,
        startedAt: Long = 0L,
    ) {
        val known = AppSource.presetFor(packageName)?.label
        val label = known ?: "a payment app"
        val now = MoneyClock.now()
        val spending = container.transactions
            .monthWindow(now - AMOUNTS_LOOKBACK_MS, now)
            .filter { it.kind == TxKind.SPENDING }
            .map { it.occurredAt to it.amountMinor }
        val amounts = NudgeAmounts.usual(NudgeAmounts.parse(container.state.get(visitsKey(packageName))), spending)
        Notifier.askIfYouPaid(
            context,
            label,
            endedAt,
            accountFor(container, packageName),
            amounts,
            payee = known,
            // Only the short settle can ask before the payment has cleared.
            offerNotYet = settleFor(container) < NudgeRules.SETTLE_MS,
            visitStart = startedAt,
        )
    }

    private fun visitsKey(packageName: String) = "usage_visits_$packageName"

    private const val AMOUNTS_LOOKBACK_MS = 60L * 24 * 60 * 60 * 1000

    /** The account that app pays from, when the user has linked it. */
    private suspend fun accountFor(container: AppContainer, packageName: String): Long? =
        container.accounts.allSenders()
            .firstOrNull { AppSource.matches(it.senderId, packageName) }
            ?.accountId
}
