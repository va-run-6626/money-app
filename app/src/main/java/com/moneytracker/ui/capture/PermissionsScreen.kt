package com.moneytracker.ui.capture

import android.Manifest
import android.content.Intent
import android.net.Uri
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
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.moneytracker.notify.PaymentNotificationListener
import com.moneytracker.ui.common.LabelValue
import com.moneytracker.ui.common.SectionTitle
import com.moneytracker.ui.common.container
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PermissionsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val appContainer = container()
    val scope = rememberCoroutineScope()

    fun granted(permission: String) =
        ContextCompat.checkSelfPermission(context, permission) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED

    var receiveSms by remember { mutableStateOf(granted(Manifest.permission.RECEIVE_SMS)) }
    var readSms by remember { mutableStateOf(granted(Manifest.permission.READ_SMS)) }
    var notifications by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                granted(Manifest.permission.POST_NOTIFICATIONS),
        )
    }
    var blocked by remember { mutableStateOf(false) }
    // Re-read on every composition: the user grants this in Settings and comes back.
    val listenerEnabled = PaymentNotificationListener.isEnabled(context)
    var scanNote by remember { mutableStateOf<String?>(null) }

    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { result ->
        receiveSms = result[Manifest.permission.RECEIVE_SMS] ?: receiveSms
        readSms = result[Manifest.permission.READ_SMS] ?: readSms
        notifications = result[Manifest.permission.POST_NOTIFICATIONS] ?: notifications
        // Nothing granted at all usually means Android never showed the dialog: the sideload block.
        blocked = result.values.isNotEmpty() && result.values.none { it }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Capture & permissions") },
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
            SectionTitle("Why these are needed")
            Text(
                "Payments are read from the bank's own SMS and never leave the phone. " +
                    "The app has no internet permission at all.",
                style = MaterialTheme.typography.bodyMedium,
            )

            SectionTitle("Status")
            LabelValue("Receive SMS", if (receiveSms) "granted" else "not granted")
            LabelValue("Read SMS inbox", if (readSms) "granted" else "not granted")
            LabelValue("Notifications", if (notifications) "granted" else "not granted")

            Button(
                onClick = {
                    val wanted = buildList {
                        add(Manifest.permission.RECEIVE_SMS)
                        add(Manifest.permission.READ_SMS)
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            add(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    }
                    launcher.launch(wanted.toTypedArray())
                },
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
            ) { Text("Grant permissions") }

            if (blocked || (!receiveSms && !readSms)) {
                Card(
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                    ),
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text("Android is blocking SMS access", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "This app was installed from a file rather than the Play Store, so " +
                                "Android 13+ hides its SMS permissions until you allow it once:\n\n" +
                                "1. Open App info (button below)\n" +
                                "2. Tap ⋮ in the top right\n" +
                                "3. Tap \"Allow restricted settings\"\n" +
                                "4. Come back and grant the permissions",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        OutlinedButton(
                            onClick = {
                                context.startActivity(
                                    Intent(
                                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                        Uri.fromParts("package", context.packageName, null),
                                    ),
                                )
                            },
                            modifier = Modifier.padding(top = 8.dp),
                        ) { Text("Open App info") }
                    }
                }
            }

            SectionTitle("Payment app notifications")
            Text(
                "Some payments never arrive as an SMS — Slice confirms card spends on its own " +
                    "\"transactional\" notification, and wallet payments have no bank message at all. " +
                    "With notification access the app reads those too, but only from apps you have " +
                    "linked to an account on the Accounts screen.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            LabelValue(
                "Notification access",
                if (listenerEnabled) "granted" else "not granted",
            )
            OutlinedButton(
                onClick = {
                    context.startActivity(
                        Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"),
                    )
                },
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            ) { Text(if (listenerEnabled) "Notification access settings" else "Grant notification access") }
            Text(
                "Android will warn that this app can read all notifications. It only ever reads " +
                    "text from linked payment apps, and with no internet permission nothing can " +
                    "leave this phone.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )

            SectionTitle("Catch-up scan")
            Text(
                "Reads the inbox forward from the last scan, so nothing is missed when the phone " +
                    "was off or the app was not running.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedButton(
                onClick = {
                    scope.launch {
                        val summary = appContainer.smsScanner.catchUp()
                        scanNote = if (summary.skipped) {
                            "Skipped — inbox access not granted"
                        } else {
                            "Read ${summary.read}, captured ${summary.captured}, " +
                                "duplicates ${summary.duplicates}, for review ${summary.forReview}"
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            ) { Text("Scan now") }

            OutlinedButton(
                onClick = {
                    scope.launch {
                        val summary = appContainer.smsScanner.backfill(30)
                        scanNote = if (summary.skipped) {
                            "Skipped — inbox access not granted"
                        } else {
                            "Backfill: read ${summary.read}, captured ${summary.captured}, " +
                                "duplicates ${summary.duplicates}, for review ${summary.forReview}"
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 24.dp),
            ) { Text("Backfill last 30 days (one time)") }

            scanNote?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(bottom = 24.dp))
            }
        }
    }
}
