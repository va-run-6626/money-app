package com.moneytracker.v1.nudge

import android.Manifest
import android.app.AppOpsManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.Process
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import com.moneytracker.v1.MainActivity
import com.moneytracker.v1.R
import com.moneytracker.v1.domain.Openings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** The "made a payment?" notification: whether it is wanted, and whether the phone allows it. */
class Nudge(private val context: Context) {
    private val prefs = context.getSharedPreferences("nudge", Context.MODE_PRIVATE)
    var wanted by mutableStateOf(prefs.getBoolean("on", false)); private set
    var canNotify by mutableStateOf(false); private set
    var canSee by mutableStateOf(false); private set
    val working: Boolean get() = wanted && canNotify && canSee

    init { look() }

    @Suppress("DEPRECATION") // its replacement needs Android 10
    private fun look() {
        canNotify = NotificationManagerCompat.from(context).areNotificationsEnabled()
        canSee = context.getSystemService(AppOpsManager::class.java)
            .checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName) == AppOpsManager.MODE_ALLOWED
    }

    fun want(on: Boolean) {
        prefs.edit { putBoolean("on", on) }
        wanted = on
        refresh()
    }

    /** Checks the permissions again, and starts or stops the watcher to suit. */
    fun refresh() {
        look()
        val watcher = Intent(context, WatchService::class.java)
        if (!working) context.stopService(watcher)
        // Android may refuse this from the background; opening the app then starts it.
        else runCatching { ContextCompat.startForegroundService(context, watcher) }.onFailure { Log.w(TAG, "not started", it) }
    }

    fun ask(app: String) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        channel(ASK, "Made a payment?", NotificationManager.IMPORTANCE_HIGH)
        // It stays until it is tapped or swiped away, because a payment often takes longer than the wait.
        val note = NotificationCompat.Builder(context, ASK)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Made any payment?")
            .setContentText("You opened ${APPS[app]}. Tap to enter it in the app.")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(openApp(MainActivity.ADD))
            .setAutoCancel(true)
            .build()
        // One for each payment app, so a second app doesn't wipe out the first one's reminder.
        NotificationManagerCompat.from(context).notify(app, ASK_ID, note)
    }

    fun watching(): Notification {
        channel(WATCH, "Watching for payment apps", NotificationManager.IMPORTANCE_MIN)
        return NotificationCompat.Builder(context, WATCH)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Payment nudge is on")
            .setContentIntent(openApp(Intent.ACTION_MAIN))
            .setOngoing(true)
            .setSilent(true)
            .build()
    }

    private fun channel(id: String, name: String, importance: Int) =
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel(id, name, importance))

    private fun openApp(action: String): PendingIntent = PendingIntent.getActivity(
        context, 0,
        Intent(context, MainActivity::class.java).setAction(action)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    companion object {
        const val TAG = "Nudge"
        const val ASK = "ask"
        const val WATCH = "watch"
        const val ASK_ID = 2
        const val WATCH_ID = 1
        val APPS = mapOf(
            "com.google.android.apps.nbu.paisa.user" to "Google Pay",
            "com.phonepe.app" to "PhonePe",
            "indwin.c3.shareapp" to "Slice",
        )
    }
}

/**
 * Looks every two seconds at which app came to the front. Android has no callback for that except an
 * accessibility service, which payment apps block, and only a service with a notification of its own
 * may keep looking. It reads which app was open and when, and nothing inside any app.
 */
class WatchService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var started = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val nudge = Nudge(this)
        val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        // Refused when Android restarts this in the background; opening the app starts it again.
        val allowed = runCatching { ServiceCompat.startForeground(this, Nudge.WATCH_ID, nudge.watching(), type) }
            .onFailure { Log.w(Nudge.TAG, "not in the foreground", it) }.isSuccess
        if (!allowed || !nudge.working) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (!started) {
            started = true
            scope.launch { watch(nudge) }
        }
        return START_STICKY
    }

    private suspend fun watch(nudge: Nudge) {
        val usage = getSystemService(UsageStatsManager::class.java)
        val openings = Openings(Nudge.APPS.keys, packageName)
        // A little way back, in case Android stopped and restarted this just after an app was opened.
        var seen = System.currentTimeMillis() - 10_000
        while (scope.isActive) {
            val now = System.currentTimeMillis()
            runCatching {
                // The last second is left for the next look, so nothing recorded late is missed.
                val upTo = now - 1_000
                if (upTo > seen) {
                    val events = usage.queryEvents(seen, upTo)
                    val event = UsageEvents.Event()
                    while (events != null && events.getNextEvent(event)) {
                        if (event.timeStamp < seen || event.timeStamp >= upTo) continue
                        when (event.eventType) {
                            UsageEvents.Event.ACTIVITY_RESUMED -> openings.front(event.packageName, event.timeStamp)
                            UsageEvents.Event.SCREEN_NON_INTERACTIVE -> openings.front(null, event.timeStamp)
                        }
                    }
                    seen = upTo
                } else if (now < seen - 60_000) seen = now // the phone's clock was put back
                openings.due(now).forEach(nudge::ask)
            }.onFailure { Log.w(Nudge.TAG, "look failed", it) }
            delay(2_000)
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}

/** Starts the watcher again after the phone restarts or the app is updated. */
class RestartReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            Nudge(context.applicationContext).refresh()
        }
    }
}
