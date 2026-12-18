package com.example.ui.screens

import android.app.Activity
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Tab
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.apk.ApkInfo
import com.example.cloud.RingtonePlayer
import com.example.data.backup.BackupImportPromptState
import com.example.data.prefs.OptionalNavTab
import com.example.data.repo.ChatRepository
import com.example.network.LocalServerState
import com.example.network.NetworkSnapshot
import com.example.ui.components.ServerStatusPill
import com.example.ui.theme.AppAccentPalette
import com.example.ui.theme.LocalObsidianPalette
import com.example.ui.theme.ThemeMode
import com.google.firebase.auth.FirebaseUser
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    currentUser: FirebaseUser?,
    apkInfo: ApkInfo,
    networkSnapshot: NetworkSnapshot,
    serverState: LocalServerState,
    deviceName: String,
    serverPort: Int,
    autoStartServer: Boolean,
    themeMode: ThemeMode,
    accentPalette: AppAccentPalette,
    autoSplitLongMessages: Boolean,
    markdownEnabled: Boolean,
    notificationsEnabled: Boolean,
    backgroundListenerEnabled: Boolean,
    vibrationEnabled: Boolean,
    headsUpEnabled: Boolean,
    messageSoundUri: String?,
    callRingtoneUri: String?,
    visibleOptionalTabs: Set<OptionalNavTab>,
    isBackupBusy: Boolean,
    backupImportPrompt: BackupImportPromptState?,
    onUpdateDeviceName: (String) -> Unit,
    onUpdateServerPort: (Int) -> Unit,
    onUpdateAutoStart: (Boolean) -> Unit,
    onToggleServer: () -> Unit,
    onOpenLocalHub: () -> Unit,
    onOpenFolderSync: () -> Unit,
    onUpdateThemeMode: (ThemeMode) -> Unit,
    onUpdateAccentPalette: (AppAccentPalette) -> Unit,
    onUpdateAutoSplitLongMessages: (Boolean) -> Unit,
    onUpdateMarkdownEnabled: (Boolean) -> Unit,
    onUpdateNotificationsEnabled: (Boolean) -> Unit,
    onUpdateBackgroundListenerEnabled: (Boolean) -> Unit,
    onUpdateVibrationEnabled: (Boolean) -> Unit,
    onUpdateHeadsUpEnabled: (Boolean) -> Unit,
    onUpdateMessageSoundUri: (String?) -> Unit,
    onUpdateCallRingtoneUri: (String?) -> Unit,
    onToggleOptionalTab: (OptionalNavTab, Boolean) -> Unit,
    onExportApkToUri: (Uri) -> Unit,
    onShareApk: ((Intent) -> Unit) -> Unit,
    onExportBackupZip: (Uri) -> Unit,
    onImportBackupZip: (Uri) -> Unit,
    onConfirmUploadRestoredCloud: () -> Unit,
    onDismissBackupPrompt: () -> Unit,
    onGoToCloudAuth: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val palette = LocalObsidianPalette.current

    var nameField by remember(deviceName) { mutableStateOf(deviceName) }
    var portField by remember(serverPort) { mutableStateOf(serverPort.toString()) }

    val msgSoundPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val uri = extractRingtoneUri(result.data)
            onUpdateMessageSoundUri(uri?.toString())
        }
    }

    val callRingtonePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val uri = extractRingtoneUri(result.data)
            onUpdateCallRingtoneUri(uri?.toString())
        }
    }

    val saveApkLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/vnd.android.package-archive")
    ) { uri ->
        uri?.let(onExportApkToUri)
    }

    val exportBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        uri?.let(onExportBackupZip)
    }

    val importBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let(onImportBackupZip)
    }

    val msgSoundTitle = remember(messageSoundUri) {
        RingtonePlayer.resolveSoundTitle(context, messageSoundUri, "Default notification sound")
    }
    val callRingTitle = remember(callRingtoneUri) {
        RingtonePlayer.resolveSoundTitle(context, callRingtoneUri, "Default ringtone")
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = palette.bar,
                    titleContentColor = MaterialTheme.colorScheme.onSurface
                ),
                title = {
                    Text("Settings", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. Account & Device Profile
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = palette.bar),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(46.dp)
                                    .clip(CircleShape)
                                    .background(palette.accentDeep)
                            ) {
                                Icon(Icons.Filled.Person, null, tint = palette.accent)
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = currentUser?.displayName?.ifBlank { "Fast Cloud Account" } ?: "Not signed in",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = currentUser?.email ?: "Sign in with Google to sync chats & rings",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (currentUser != null) {
                                TextButton(onClick = { scope.launch { signOutGoogleAccount(context) } }) {
                                    Icon(Icons.AutoMirrored.Filled.Logout, null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Sign out")
                                }
                            } else {
                                TextButton(onClick = onGoToCloudAuth) {
                                    Text("Sign in")
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = nameField,
                                onValueChange = { nameField = it },
                                label = { Text("This device name") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            Button(
                                onClick = { onUpdateDeviceName(nameField) },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = palette.accent,
                                    contentColor = palette.onAccent
                                )
                            ) {
                                Text("Save")
                            }
                        }
                    }
                }
            }

            // 2. Appearance & Obsidian Palette
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = palette.bar),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        SectionHeader(Icons.Filled.Palette, "Appearance & Obsidian Theme")

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.DarkMode, null, tint = palette.accent, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Theme Mode", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = themeMode == ThemeMode.DARK,
                                onClick = { onUpdateThemeMode(ThemeMode.DARK) },
                                label = { Text("Dark") }
                            )
                            FilterChip(
                                selected = themeMode == ThemeMode.SYSTEM,
                                onClick = { onUpdateThemeMode(ThemeMode.SYSTEM) },
                                label = { Text("System") }
                            )
                            FilterChip(
                                selected = themeMode == ThemeMode.LIGHT,
                                onClick = { onUpdateThemeMode(ThemeMode.LIGHT) },
                                label = { Text("Light") }
                            )
                        }

                        HorizontalDivider(color = palette.divider)

                        Text("Accent Color Palette", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            AppAccentPalette.entries.forEach { option ->
                                val selected = option == accentPalette
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (selected) option.deepColor.copy(alpha = 0.45f) else palette.surfaceVariant,
                                    border = BorderStroke(
                                        width = if (selected) 1.5.dp else 1.dp,
                                        color = if (selected) option.previewColor else palette.divider
                                    ),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable { onUpdateAccentPalette(option) }
                                        .testTag("palette_option_${option.name}")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier
                                                .size(20.dp)
                                                .clip(CircleShape)
                                                .background(option.previewColor)
                                                .border(1.dp, Color.White.copy(alpha = 0.35f), CircleShape)
                                        ) {
                                            if (selected) {
                                                Icon(
                                                    Icons.Filled.Check,
                                                    contentDescription = "Selected palette",
                                                    tint = Color.White,
                                                    modifier = Modifier.size(13.dp)
                                                )
                                            }
                                        }
                                        Text(
                                            text = option.displayName,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 3. Messaging, Formatting & Auto-Split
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
                        SectionHeader(Icons.Filled.Code, "Messaging & Formatting")

                        SettingsSwitchRow(
                            title = "Auto-split ultra-long messages",
                            subtitle = "Messages have no 4,000-char cap; only auto-split above 200,000 chars to fit Firestore's 1 MB limit",
                            checked = autoSplitLongMessages,
                            onCheckedChange = onUpdateAutoSplitLongMessages,
                            testTag = "settings_auto_split_switch"
                        )
                        SettingsSwitchRow(
                            title = "Render Markdown & code blocks",
                            subtitle = "Format headings, bold, lists, inline code, and collapsible LTR code cards",
                            checked = markdownEnabled,
                            onCheckedChange = onUpdateMarkdownEnabled,
                            testTag = "settings_markdown_switch"
                        )
                    }
                }
            }

            // 4. Full Backup & Restore (.zip)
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
                        SectionHeader(Icons.Filled.Archive, "Full Backup & Restore (.zip)")
                        Text(
                            text = "Export or restore chats, messages, local files, chat colors/emojis, sync folders, and settings in one archive.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        if (isBackupBusy) {
                            LinearProgressIndicator(
                                color = palette.accent,
                                trackColor = palette.surfaceVariant,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(
                                onClick = {
                                    val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
                                    exportBackupLauncher.launch("Fast_Backup_$stamp.zip")
                                },
                                enabled = !isBackupBusy,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = palette.accent,
                                    contentColor = palette.onAccent
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("export_backup_zip_button")
                            ) {
                                Icon(Icons.Filled.SaveAlt, null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Export ZIP")
                            }
                            OutlinedButton(
                                onClick = {
                                    importBackupLauncher.launch(
                                        arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream", "*/*")
                                    )
                                },
                                enabled = !isBackupBusy,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("import_backup_zip_button")
                            ) {
                                Icon(Icons.Filled.Restore, null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Import ZIP")
                            }
                        }
                    }
                }
            }

            // 5. Notifications & Sounds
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
                        SectionHeader(Icons.Filled.Notifications, "Notifications & Ring Alerts")

                        SettingsSwitchRow(
                            title = "Message notifications",
                            subtitle = "Show notifications with quick reply for new cloud messages",
                            checked = notificationsEnabled,
                            onCheckedChange = onUpdateNotificationsEnabled,
                            testTag = "settings_notifications_switch"
                        )
                        SettingsSwitchRow(
                            title = "Background cloud listener",
                            subtitle = "Keep listening for instant alerts and incoming rings when the app is closed",
                            checked = backgroundListenerEnabled,
                            onCheckedChange = onUpdateBackgroundListenerEnabled,
                            testTag = "settings_background_listener_switch"
                        )
                        SettingsSwitchRow(
                            title = "Vibration",
                            subtitle = "Vibrate on incoming messages and ring alerts",
                            checked = vibrationEnabled,
                            onCheckedChange = onUpdateVibrationEnabled
                        )
                        SettingsSwitchRow(
                            title = "High-priority popups",
                            subtitle = "Show heads-up banners for incoming cloud messages",
                            checked = headsUpEnabled,
                            onCheckedChange = onUpdateHeadsUpEnabled
                        )

                        HorizontalDivider(color = palette.divider)

                        SoundPickerRow(
                            title = "Message notification sound",
                            currentTitle = msgSoundTitle,
                            onClick = {
                                val intent = Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
                                    putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_NOTIFICATION)
                                    putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "Select Message Sound")
                                    putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                                    putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                                    messageSoundUri?.let {
                                        putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, Uri.parse(it))
                                    }
                                }
                                runCatching { msgSoundPicker.launch(intent) }
                            }
                        )

                        SoundPickerRow(
                            title = "Call ringtone",
                            currentTitle = callRingTitle,
                            onClick = {
                                val intent = Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
                                    putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_RINGTONE)
                                    putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "Select Call Ringtone")
                                    putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                                    putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                                    callRingtoneUri?.let {
                                        putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, Uri.parse(it))
                                    }
                                }
                                runCatching { callRingtonePicker.launch(intent) }
                            }
                        )

                        OutlinedButton(
                            onClick = {
                                RingtonePlayer.playTestAlert(context, callRingtoneUri, vibrationEnabled)
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("test_ringtone_button")
                        ) {
                            Icon(Icons.Filled.NotificationsActive, null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Preview Ringtone & Vibration")
                        }
                    }
                }
            }

            // 6. Customize Bottom Navigation Tabs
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
                        SectionHeader(Icons.Filled.Tab, "Bottom Navigation Tabs")
                        Text(
                            text = "Chats and Settings always stay visible. Choose which extra tabs appear on your bar:",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        SettingsSwitchRow(
                            title = "Calls tab",
                            subtitle = "Ring alert history and quick ring launcher",
                            checked = OptionalNavTab.CALLS in visibleOptionalTabs,
                            onCheckedChange = { onToggleOptionalTab(OptionalNavTab.CALLS, it) },
                            testTag = "toggle_tab_calls"
                        )
                        SettingsSwitchRow(
                            title = "Devices tab",
                            subtitle = "View linked devices signed into your account",
                            checked = OptionalNavTab.DEVICES in visibleOptionalTabs,
                            onCheckedChange = { onToggleOptionalTab(OptionalNavTab.DEVICES, it) },
                            testTag = "toggle_tab_devices"
                        )
                        SettingsSwitchRow(
                            title = "Local tab",
                            subtitle = "Show offline Wi-Fi / Hotspot / USB chats on the bottom bar",
                            checked = OptionalNavTab.LOCAL in visibleOptionalTabs,
                            onCheckedChange = { onToggleOptionalTab(OptionalNavTab.LOCAL, it) },
                            testTag = "toggle_tab_local"
                        )
                    }
                }
            }

            // 7. Local Servers, Folder Sync & Offline Transfer
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = palette.bar),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            SectionHeader(Icons.Filled.Wifi, "Local Server & Folder Sync")
                            ServerStatusPill(isRunning = serverState.isRunning, port = serverState.port)
                        }

                        Text(
                            text = "Local servers are OFF by default so Cloud Sync stays primary. Turn this on anytime for Wi-Fi, Hotspot, USB transfers, or PC Folder Sync.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        SettingsSwitchRow(
                            title = "Run local server now",
                            subtitle = if (serverState.isRunning) {
                                "Listening on ${networkSnapshot.primaryIp ?: "127.0.0.1"}:${serverState.port}"
                            } else {
                                "Stopped"
                            },
                            checked = serverState.isRunning,
                            onCheckedChange = { onToggleServer() },
                            testTag = "settings_local_server_switch"
                        )

                        SettingsSwitchRow(
                            title = "Auto-start local server on launch",
                            subtitle = "Keep off unless you rely on local transfers every time you open Fast",
                            checked = autoStartServer,
                            onCheckedChange = onUpdateAutoStart
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = portField,
                                onValueChange = { portField = it.filter { c -> c.isDigit() } },
                                label = { Text("Server Port") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            Button(
                                onClick = { portField.toIntOrNull()?.let(onUpdateServerPort) },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = palette.accent,
                                    contentColor = palette.onAccent
                                )
                            ) {
                                Text("Apply")
                            }
                        }

                        OutlinedButton(
                            onClick = onOpenFolderSync,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_open_folder_sync_button")
                        ) {
                            Icon(Icons.Filled.Sync, null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Manage Local Sync Folders & Conflicts")
                        }

                        OutlinedButton(
                            onClick = onOpenLocalHub,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("open_local_hub_button")
                        ) {
                            Text("Open Local Wi-Fi / Hotspot / USB Hub")
                        }
                    }
                }
            }

            // 8. Export App APK
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = palette.bar),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        SectionHeader(Icons.Filled.Android, "Share Fast APK")
                        Text(
                            text = "Version ${apkInfo.versionName} • ${ChatRepository.formatFileSize(apkInfo.sizeBytes)} — export or share the installer directly to another Android phone.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(
                                onClick = { saveApkLauncher.launch(apkInfo.suggestedFileName) },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = palette.accent,
                                    contentColor = palette.onAccent
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("export_save_apk_button")
                            ) {
                                Icon(Icons.Filled.SaveAlt, null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Save APK")
                            }
                            OutlinedButton(
                                onClick = {
                                    onShareApk { intent ->
                                        context.startActivity(Intent.createChooser(intent, "Share Fast APK"))
                                    }
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("export_share_apk_button")
                            ) {
                                Icon(Icons.Filled.Share, null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Share")
                            }
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(24.dp)) }
        }
    }

    backupImportPrompt?.let { prompt ->
        AlertDialog(
            onDismissRequest = onDismissBackupPrompt,
            icon = { Icon(Icons.Filled.CloudUpload, null, tint = palette.accent) },
            title = { Text("Sync Restored Cloud Data?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Local settings, chat appearances, ${prompt.localMessagesRestored} local message(s), and ${prompt.localFilesRestored} file(s) have already been restored on this device."
                    )
                    Text(
                        "This backup also contains ${prompt.cloudChats.size} cloud chat(s) and ${prompt.cloudMessages.size} cloud message(s).",
                        fontWeight = FontWeight.SemiBold
                    )
                    val cloudStatusText = if (!prompt.isCloudSignedIn) {
                        "Firebase Cloud is currently signed out. Sign in first if you want to upload these cloud chats later, or keep local data only."
                    } else {
                        "Signed in as ${prompt.cloudEmail ?: "Google user"} (currently ${prompt.existingCloudChatsCount} cloud chat(s) in Firestore). Upload missing backup items to Cloud?"
                    }
                    Text(
                        text = cloudStatusText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                if (prompt.isCloudSignedIn) {
                    Button(
                        onClick = onConfirmUploadRestoredCloud,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.accent,
                            contentColor = palette.onAccent
                        )
                    ) {
                        Text("Upload to Cloud")
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissBackupPrompt) {
                    Text(if (prompt.isCloudSignedIn) "Keep Local Only" else "OK")
                }
            }
        )
    }
}

@Composable
private fun SectionHeader(
    icon: ImageVector,
    title: String
) {
    val palette = LocalObsidianPalette.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = palette.accent, modifier = Modifier.size(22.dp))
        Spacer(modifier = Modifier.width(8.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String? = null
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = if (testTag != null) Modifier.testTag(testTag) else Modifier
        )
    }
}

@Composable
private fun SoundPickerRow(
    title: String,
    currentTitle: String,
    onClick: () -> Unit
) {
    val palette = LocalObsidianPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Filled.MusicNote, null, tint = palette.accent, modifier = Modifier.size(22.dp))
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            Text(currentTitle, style = MaterialTheme.typography.bodySmall, color = palette.accent)
        }
        Text("Change", style = MaterialTheme.typography.labelLarge, color = palette.accent)
    }
}

private fun extractRingtoneUri(data: Intent?): Uri? {
    if (data == null) return null
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        data.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java)
    } else {
        @Suppress("DEPRECATION")
        data.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
    }
}
