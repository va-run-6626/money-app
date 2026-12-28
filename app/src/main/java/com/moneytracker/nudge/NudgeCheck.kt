package com.moneytracker.nudge

import android.content.Context
import com.moneytracker.MoneyApp
import com.moneytracker.capture.Notifier
import com.moneytracker.data.repo.StateKeys
import com.moneytracker.di.AppContainer
import com.moneytracker.domain.MoneyClock
import com.moneytracker.domain.model.TxKind
import com.moneytracker.domain.nudge.AppVisit
import com.moneytracker.domain.nudge.AskedVisits
import com.moneytracker.domain.nudge.NudgeAmounts
import com.moneytracker.domain.nudge.NudgeRules
import com.moneytracker.domain.nudge.NudgeState
import com.moneytracker.domain.nudge.NudgeStep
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

    /** The visits already asked about in the last two hours. */
    const val KEY_ASKED = "usage_asked"

    /**
     * When a visit already seen needs another look, for the watcher: the alarm booked for the same
     * moment is inexact. Null when nothing is waiting.
     */
    @Volatile
    var nextLookAt: Long? = null
        private set

    /** The visits asked about, for the watcher to notice one being gone back to. */
    @Volatile
    var asked: Set<AppVisit> = emptySet()
        private set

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
     * "Not yet" on a nudge: the same visit is offered again shortly. Done under the same lock as a
     * check, so a check already under way cannot write over it.
     */
    suspend fun askAgainLater(app: MoneyApp, visitStart: Long, visitEnd: Long) = running.withLock {
        val now = MoneyClock.now()
        save(app.container, NudgeStep.notYet(load(app.container, now), visitStart, visitEnd, now))
        nextLookAt = now + NudgeStep.RETRY_MS
        NudgeAlarm.scheduleAt(app, now + NudgeStep.RETRY_MS)
    }

    private suspend fun load(container: AppContainer, now: Long) = NudgeState(
        since = container.state.get(KEY_LAST_CHECK)?.toLongOrNull() ?: (now - DEFAULT_LOOKBACK_MS),
        lastNudgeAt = container.state.get(KEY_LAST_NUDGE)?.toLongOrNull(),
        asked = AskedVisits.parse(container.state.get(KEY_ASKED)),
    )

    private suspend fun save(container: AppContainer, state: NudgeState) {
        container.state.put(KEY_LAST_CHECK, state.since.toString())
        // Written even when there is none: a nudge taken back must not leave its quiet period behind.
        container.state.put(KEY_LAST_NUDGE, (state.lastNudgeAt ?: 0L).toString())
        container.state.put(KEY_ASKED, AskedVisits.format(state.asked))
        asked = state.asked
    }

    private suspend fun checkNow(context: Context): Boolean {
        val app = context.applicationContext as? MoneyApp ?: run {
            NudgeAlarm.schedule(context.applicationContext)
            return true
        }
        val container = app.container
        nextLookAt = null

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
            val state = load(container, now)
            val settleMs = settleFor(container)
            val log = watcher.visitsSince(state.since - NudgeStep.CONTEXT_MS, now, AppSource.WATCHED_PACKAGES)
            val recorded = container.transactions
                .monthWindow(now - RECORDED_LOOKBACK_MS, now)
                .map { it.occurredAt }

            // Remember when each finished visit ended, so the nudge can offer what you usually
            // pay right after that app.
            log.finished.filter { now - it.endedAt >= NudgeRules.waitFor(it, settleMs) && it.endedAt >= state.since }
                .groupBy { it.packageName }
                .forEach { (pkg, done) ->
                    val key = visitsKey(pkg)
                    container.state.put(key, NudgeAmounts.remember(container.state.get(key), done.map { it.endedAt }))
                }

            val outcome = NudgeStep.check(state, log, recorded, now, settleMs)
            outcome.withdraw.forEach { Notifier.cancelNudge(context.applicationContext, it.endedAt) }
            outcome.ask?.let { ask(context.applicationContext, container, it.packageName, it.endedAt, it.startedAt) }
            save(container, outcome.state)

            // Book the next look for the moment something actually needs one, rather than a flat
            // interval from now, which is where most of the delay used to come from.
            nextLookAt = outcome.nextLookAt
            NudgeAlarm.scheduleAt(context.applicationContext, outcome.nextLookAt ?: (now + NudgeAlarm.INTERVAL_MS))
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
