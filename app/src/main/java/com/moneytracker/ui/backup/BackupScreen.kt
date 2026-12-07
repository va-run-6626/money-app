package com.moneytracker.ui.backup

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.moneytracker.data.backup.BackupResult
import com.moneytracker.domain.MoneyClock
import com.moneytracker.ui.common.container
import kotlinx.coroutines.launch
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackupScreen(onBack: () -> Unit) {
    val appContainer = container()
    val scope = rememberCoroutineScope()

    var folderUri by remember { mutableStateOf<Uri?>(null) }
    var lastBackupAt by remember { mutableStateOf<Long?>(null) }
    var status by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var pendingRestore by remember { mutableStateOf<Uri?>(null) }

    LaunchedEffect(Unit) {
        folderUri = appContainer.backup.savedFolder()
        lastBackupAt = appContainer.backup.lastBackupAt()
    }

    val pickFolder = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                appContainer.backup.rememberFolder(uri)
                folderUri = uri
                status = "Backup folder saved. Daily exports will write here."
            }
        }
    }

    val pickRestoreFile = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) pendingRestore = uri
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Backup & restore") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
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
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                "Everything stays offline. Pick any folder on your phone (or a Google Drive " +
                    "folder through Android's file picker) for daily JSON + CSV exports.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("Backup folder", style = MaterialTheme.typography.titleSmall)
                    Text(
                        folderUri?.lastPathSegment ?: "No folder chosen yet",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    lastBackupAt?.let { at ->
                        val fmt = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm")
                        Text(
                            "Last backup: ${MoneyClock.zoned(at).format(fmt)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { pickFolder.launch(folderUri) },
                            enabled = !busy,
                        ) {
                            Text(if (folderUri == null) "Choose folder" else "Change folder")
                        }
                        Button(
                            onClick = {
                                val target = folderUri ?: return@Button
                                busy = true
                                status = null
                                scope.launch {
                                    when (val res = appContainer.backup.export(target)) {
                                        is BackupResult.Exported -> {
                                            lastBackupAt = appContainer.backup.lastBackupAt()
                                            status = "Exported ${res.transactions} transaction(s) to " +
                                                "${res.jsonName} and ${res.csvName}."
                                        }
                                        is BackupResult.Failed -> status = res.reason
                                        BackupResult.NoFolder -> status = "Choose a folder first."
                                        is BackupResult.Restored -> Unit
                                    }
                                    busy = false
                                }
                            },
                            enabled = folderUri != null && !busy,
                        ) {
                            Text("Export now")
                        }
                    }
                }
            }

            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("Restore from JSON", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "Replaces all accounts, transactions, plan settings, and rules on this " +
                            "phone with the contents of a backup file.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedButton(
                        onClick = { pickRestoreFile.launch(arrayOf("application/json", "*/*")) },
                        enabled = !busy,
                    ) {
                        Text("Choose backup file")
                    }
                }
            }

            status?.let { msg ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        msg,
                        modifier = Modifier.padding(16.dp),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }
    }

    pendingRestore?.let { fileUri ->
        AlertDialog(
            onDismissRequest = { pendingRestore = null },
            title = { Text("Replace all data?") },
            text = {
                Text(
                    "Restoring this backup will erase everything currently in the app and " +
                        "replace it with the backup file. This cannot be undone.",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingRestore = null
                        busy = true
                        status = null
                        scope.launch {
                            status = when (val res = appContainer.backup.restore(fileUri)) {
                                is BackupResult.Restored ->
                                    "Restored ${res.accounts} account(s) and ${res.transactions} transaction(s)."
                                is BackupResult.Failed -> res.reason
                                else -> null
                            }
                            busy = false
                        }
                    },
                ) {
                    Text("Restore")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingRestore = null }) {
                    Text("Cancel")
                }
            },
        )
    }
}
