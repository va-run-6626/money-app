package com.moneytracker.capture

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.moneytracker.MoneyApp
import com.moneytracker.domain.MoneyClock
import com.moneytracker.domain.text.AppSource
import com.moneytracker.domain.text.PaymentTextParser
import com.moneytracker.domain.text.ScreenGate
import com.moneytracker.domain.text.ScreenText
import kotlinx.coroutines.launch

/**
 * Reads the payment confirmation screen of the apps the user has linked, which is the only way to
 * see a payment that produces neither a bank SMS nor a notification.
 *
 * Three rules keep this honest:
 *  - the service is told, in its own configuration, to receive events from the watched payment
 *    apps only — nothing else on the phone is ever delivered to it;
 *  - [ScreenGate] requires wording that says the payment *happened*, so the amount sitting on
 *    screen while it is typed, confirmed, pending or failed is never recorded;
 *  - the same screen text from the same app is acted on once, not on every content change.
 */
class PaymentScreenReader : AccessibilityService() {

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val packageName = event?.packageName?.toString() ?: return
        if (packageName !in AppSource.WATCHED_PACKAGES) return

        val root = rootInActiveWindow ?: return
        val text = ScreenText.flatten(collectText(root, mutableListOf(), 0))
        if (text.isBlank()) return
        if (!ScreenGate.isCompletedPayment(text)) return
        if (!PaymentTextParser.looksFinancial(text)) return
        if (!firstSightOf(packageName, text)) return

        Log.i(TAG, "completed payment screen in $packageName")
        val app = applicationContext as? MoneyApp ?: return
        app.container.scope.launch {
            try {
                when (val result = app.container.paymentIngest.fromApp(packageName, text, MoneyClock.now())) {
                    is IngestResult.Captured -> {
                        Log.i(TAG, "captured ${result.amountMinor} paise from $packageName")
                        if (!result.autoClassified) {
                            Notifier.askWhatThisWas(this@PaymentScreenReader, app.container, result)
                        }
                    }
                    is IngestResult.MergedIntoManual ->
                        Log.i(TAG, "filled in the entry you had already typed")
                    is IngestResult.Duplicate -> Log.i(TAG, "already recorded")
                    is IngestResult.Unreadable -> Log.i(TAG, "unreadable payment screen kept for review")
                    IngestResult.Ignored -> Log.i(TAG, "ignored: $packageName is not linked to an account")
                }
            } catch (t: Throwable) {
                Log.e(TAG, "screen capture failed", t)
            }
        }
    }

    override fun onInterrupt() = Unit

    private fun collectText(
        node: AccessibilityNodeInfo?,
        into: MutableList<String>,
        depth: Int,
    ): List<String> {
        if (node == null || depth > MAX_DEPTH) return into
        node.text?.toString()?.takeIf { it.isNotBlank() }?.let(into::add)
        node.contentDescription?.toString()?.takeIf { it.isNotBlank() }?.let(into::add)
        for (i in 0 until node.childCount) {
            collectText(node.getChild(i), into, depth + 1)
        }
        return into
    }

    /** Content-changed events repeat constantly; act on a given screen once. */
    private fun firstSightOf(packageName: String, text: String): Boolean {
        val key = packageName + '|' + text
        val now = MoneyClock.now()
        synchronized(recentlySeen) {
            recentlySeen.entries.removeAll { now - it.value > REPEAT_WINDOW_MS }
            if (recentlySeen.containsKey(key)) return false
            recentlySeen[key] = now
            return true
        }
    }

    companion object {
        private const val TAG = "MoneyScreen"
        private const val MAX_DEPTH = 24
        private const val REPEAT_WINDOW_MS = 3 * 60 * 1000L
        private val recentlySeen = LinkedHashMap<String, Long>()

        /** Whether the user has switched this service on in Android's accessibility settings. */
        fun isEnabled(context: Context): Boolean {
            val enabled = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            ).orEmpty()
            val mine = ComponentName(context, PaymentScreenReader::class.java)
            return enabled.split(':').any {
                ComponentName.unflattenFromString(it)?.let { parsed ->
                    parsed.packageName == context.packageName && parsed.className == mine.className
                } == true
            }
        }
    }
}
