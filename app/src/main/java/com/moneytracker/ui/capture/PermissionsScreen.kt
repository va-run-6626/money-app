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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.moneytracker.capture.PaymentScreenReader
import com.moneytracker.domain.text.AppSource
import com.moneytracker.ui.common.LabelValue
import com.moneytracker.ui.common.SectionTitle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PermissionsScreen(onBack: () -> Unit) {
    val context = LocalContext.current

    // Both are read on every composition: the user grants them in Settings and comes back here.
    val readerEnabled = PaymentScreenReader.isEnabled(context)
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
            SectionTitle("How payments are captured")
            Text(
                "When a payment app shows that a payment succeeded, Money reads that screen and " +
                    "records it. It is the only way to catch a payment your bank never texts you " +
                    "about. Nothing leaves the phone — the app has no internet permission at all.",
                style = MaterialTheme.typography.bodyMedium,
            )

            SectionTitle("Status")
            LabelValue("Screen capture", if (readerEnabled) "on" else "off")
            LabelValue("Notifications", if (notifications) "granted" else "not granted")

            Button(
                onClick = { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
            ) {
                Text(if (readerEnabled) "Accessibility settings" else "Turn on screen capture")
            }
            Text(
                "Find \"Money payment capture\" under Installed apps or Downloaded apps and switch " +
                    "it on. Android calls this an accessibility service and warns that it can read " +
                    "the screen; this one is restricted to the payment apps listed below and acts " +
                    "only when a screen says a payment succeeded.",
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
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                ) { Text("Allow notifications") }
                Text(
                    "Without this, captured payments are still recorded, but nothing asks you what " +
                        "they were for.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Card(
                modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                ),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("If the switch is greyed out", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "This app was installed from a file rather than the Play Store, so Android " +
                            "13+ blocks it until you allow it once:\n\n" +
                            "1. Open App info (button below)\n" +
                            "2. Tap ⋮ in the top right\n" +
                            "3. Tap \"Allow restricted settings\"\n" +
                            "4. Come back and switch screen capture on",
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

            SectionTitle("Apps it can watch")
            Text(
                AppSource.PRESETS.joinToString(", ") { it.label },
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                "Only these, and only the ones you link to an account on the Accounts screen. " +
                    "Link an app there by adding its source to the account, for example " +
                    "app:indwin.c3.shareapp for Slice.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 32.dp),
            )
        }
    }
}
