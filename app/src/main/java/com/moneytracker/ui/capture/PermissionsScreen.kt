package com.moneytracker.ui.capture

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.moneytracker.MoneyApp
import com.moneytracker.data.repo.StateKeys
import com.moneytracker.domain.text.AppSource
import com.moneytracker.nudge.PaymentWatchService
import kotlinx.coroutines.launch
import com.moneytracker.nudge.UsageWatchWorker
import com.moneytracker.nudge.UsageWatcher
import com.moneytracker.ui.common.LabelValue
import com.moneytracker.ui.common.SectionTitle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PermissionsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val usageAllowed = remember { UsageWatcher(context) }.hasAccess()
    var notifications by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                android.content.pm.PackageManager.PERMISSION_GRANTED,
        )
    }
    val askNotifications = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted -> notifications = granted }

    val app = context.applicationContext as? MoneyApp
    val scope = rememberCoroutineScope()
    var fastNudges by remember { mutableStateOf(true) }
    LaunchedEffect(app) {
        fastNudges = app?.container?.state?.get(StateKeys.FAST_NUDGES) != "0"
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Reminders & permissions") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            SectionTitle("How this works")
            Text(
                "Payments cannot be captured automatically: your bank is not texting, the payment " +
                    "apps post no notification, and reading their screens makes them refuse to pay " +
                    "at all. So Money watches for one thing instead — that you opened a payment " +
                    "app — and offers to record what you spent.",
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                "It never sees the amount or who you paid. Android does not share that, and the " +
                    "app has no internet permission to send anything anywhere.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )

            SectionTitle("Fast nudges")
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "Fast nudges (keeps a notification)",
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.weight(1f),
                )
                Switch(
                    checked = fastNudges,
                    onCheckedChange = { on ->
                        fastNudges = on
                        val application = app ?: return@Switch
                        scope.launch {
                            application.container.state.put(StateKeys.FAST_NUDGES, if (on) "1" else "0")
                            if (on) PaymentWatchService.startIfWanted(application)
                            else PaymentWatchService.stop(application)
                        }
                    },
                )
            }
            Text(
                "On, the nudge arrives about half a minute after you close a payment app, and " +
                    "Money keeps a silent notification to say it is watching. Android gives no " +
                    "other way to notice that quickly, and will not let the notification be " +
                    "hidden. Off, the nudge still comes, but minutes later — and with the screen " +
                    "off it can wait around nine minutes.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            SectionTitle("Status")
            LabelValue("Usage access", if (usageAllowed) "granted" else "not granted")
            LabelValue("Notifications", if (notifications) "granted" else "not granted")

            Button(
                onClick = { context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) },
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
            ) { Text(if (usageAllowed) "Usage access settings" else "Allow usage access") }
            Text(
                "Find Money in the list and switch it on. This is what lets the app notice that a " +
                    "payment app was open. Unlike an accessibility service, payment apps do not " +
                    "block it.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (!notifications) {
                OutlinedButton(
                    onClick = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    },
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                ) { Text("Allow notifications") }
                Text(
                    "Without this there is no reminder at all — you would have to open the app " +
                        "and add payments yourself.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            OutlinedButton(
                onClick = { UsageWatchWorker.runNow(context) },
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
            ) { Text("Check now") }
            Text(
                "Looks at the last hour straight away instead of waiting for the next check.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            SectionTitle("Apps it watches for")
            Text(
                AppSource.PRESETS.joinToString(", ") { it.label },
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                "Link an app to an account on the Accounts screen and the reminder will suggest " +
                    "that account. Reminders come at most once every ten minutes, and never when " +
                    "something is already recorded around that time.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 32.dp),
            )
        }
    }
}
