package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderSpecial
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.network.LocalServerState
import com.example.network.NetworkSnapshot
import com.example.network.SyncChangeItem
import com.example.network.SyncChangeKind
import com.example.network.SyncFolderMapping
import com.example.ui.components.ServerStatusPill
import com.example.ui.components.copyTextToClipboard
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalObsidianPalette
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusInfo
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusWarning

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FolderSyncScreen(
    folders: List<SyncFolderMapping>,
    changes: List<SyncChangeItem>,
    serverState: LocalServerState,
    networkSnapshot: NetworkSnapshot,
    onBack: () -> Unit,
    onToggleServer: () -> Unit,
    onAddFolderUri: (Uri) -> Unit,
    onToggleSubfolders: (String, Boolean) -> Unit,
    onRemoveFolder: (String) -> Unit,
    onScanFolder: (String) -> Unit,
    onAcceptBaseline: (String) -> Unit,
    onKeepPhoneConflict: (SyncChangeItem) -> Unit,
    onKeepPcConflict: (SyncChangeItem) -> Unit,
    onDismissChange: (String) -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val palette = LocalObsidianPalette.current

    val folderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        uri?.let(onAddFolderUri)
    }

    val activeIp = networkSnapshot.primaryIp ?: "127.0.0.1"

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = palette.bar,
                    titleContentColor = MaterialTheme.colorScheme.onSurface
                ),
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("folder_sync_back")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                title = {
                    Column {
                        Text("Local Folder Sync", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text(
                            text = "PC Sync Bridge • Endpoint $activeIp:${serverState.port}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    ServerStatusPill(
                        isRunning = serverState.isRunning,
                        port = serverState.port,
                        modifier = Modifier.padding(end = 12.dp)
                    )
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { folderPicker.launch(null) },
                containerColor = palette.accent,
                contentColor = palette.onAccent,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.testTag("add_sync_folder_fab")
            ) {
                Icon(Icons.Filled.CreateNewFolder, contentDescription = "Map phone folder")
            }
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = palette.bar),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Desktop Sync Endpoint", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Text(
                                    text = if (serverState.isRunning) {
                                        "Ready for PC sync at http://$activeIp:${serverState.port}"
                                    } else {
                                        "Local server must be ON for Python desktop folder sync"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = serverState.isRunning,
                                onCheckedChange = { onToggleServer() },
                                modifier = Modifier.testTag("folder_sync_server_switch")
                            )
                        }
                        Text(
                            text = "Map a shared folder below (no storage permissions needed), copy its Sync Path into your desktop client, and keep subfolders enabled if needed.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (changes.isNotEmpty()) {
                item {
                    Text(
                        text = "Detected Changes & Conflicts (${changes.size})",
                        style = MaterialTheme.typography.titleMedium,
                        color = StatusWarning,
                        fontWeight = FontWeight.Bold
                    )
                }
                items(changes, key = { it.id }) { item ->
                    SyncChangeCard(
                        item = item,
                        onKeepPhone = { onKeepPhoneConflict(item) },
                        onKeepPc = { onKeepPcConflict(item) },
                        onDismiss = { onDismissChange(item.id) }
                    )
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Mapped Sync Folders (${folders.size})",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    TextButton(onClick = { folderPicker.launch(null) }) {
                        Icon(Icons.Filled.Add, null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Pick Folder")
                    }
                }
            }

            items(folders, key = { it.id }) { folder ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = palette.bar),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (folder.isInternal) Icons.Filled.FolderSpecial else Icons.Filled.Folder,
                                contentDescription = null,
                                tint = palette.accent,
                                modifier = Modifier.size(28.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = folder.alias,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (folder.isInternal) {
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Surface(
                                            color = palette.accentDeep,
                                            shape = RoundedCornerShape(6.dp)
                                        ) {
                                            Text(
                                                text = "Built-in",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = palette.accentSoftText,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }
                                Text(
                                    text = folder.friendlyPath,
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily),
                                    color = palette.accent,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(
                                onClick = {
                                    copyTextToClipboard(context, "Phone Sync Path", folder.friendlyPath)
                                    onShowMessage("Copied path: ${folder.friendlyPath}")
                                }
                            ) {
                                Icon(Icons.Filled.ContentCopy, contentDescription = "Copy sync path", tint = palette.accent)
                            }
                            if (!folder.isInternal) {
                                IconButton(onClick = { onRemoveFolder(folder.id) }) {
                                    Icon(Icons.Filled.DeleteOutline, contentDescription = "Remove folder", tint = MaterialTheme.colorScheme.error)
                                }
                            }
                        }

                        HorizontalDivider(color = palette.divider)

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Include subfolders", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                Text(
                                    text = "Sync nested directories recursively",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = folder.includeSubfolders,
                                onCheckedChange = { onToggleSubfolders(folder.id, it) }
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = { onScanFolder(folder.id) },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Filled.Sync, null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Scan Changes")
                            }
                            OutlinedButton(
                                onClick = { onAcceptBaseline(folder.id) },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Filled.CheckCircle, null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Save Baseline")
                            }
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(72.dp)) }
        }
    }
}

@Composable
private fun SyncChangeCard(
    item: SyncChangeItem,
    onKeepPhone: () -> Unit,
    onKeepPc: () -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalObsidianPalette.current
    val badgeColor = when (item.kind) {
        SyncChangeKind.CONFLICT -> StatusError
        SyncChangeKind.CASE_MISMATCH -> StatusWarning
        SyncChangeKind.MODIFIED -> StatusInfo
        SyncChangeKind.ADDED -> StatusSuccess
        SyncChangeKind.DELETED -> StatusWarning
    }
    val badgeLabel = when (item.kind) {
        SyncChangeKind.CONFLICT -> "CONFLICT"
        SyncChangeKind.CASE_MISMATCH -> "CASE DIFF"
        SyncChangeKind.MODIFIED -> "MODIFIED"
        SyncChangeKind.ADDED -> "ADDED"
        SyncChangeKind.DELETED -> "REMOVED"
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = palette.bar),
        border = BorderStroke(1.dp, badgeColor.copy(alpha = 0.45f)),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Warning, null, tint = badgeColor, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Surface(color = badgeColor.copy(alpha = 0.16f), shape = RoundedCornerShape(6.dp)) {
                    Text(
                        text = badgeLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = badgeColor,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = item.relativePath,
                    style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFamily),
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
            Text(
                text = item.details,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (item.kind == SyncChangeKind.CONFLICT) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onKeepPhone,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.accent,
                            contentColor = palette.onAccent
                        ),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Keep Phone Copy")
                    }
                    OutlinedButton(
                        onClick = onKeepPc,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Keep PC Copy")
                    }
                }
            } else {
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                    TextButton(onClick = onDismiss) {
                        Text("Acknowledge")
                    }
                }
            }
        }
    }
}
