package com.example.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.R
import com.example.cloud.RingtonePlayer
import com.example.data.cloud.CloudSyncRepository
import com.example.data.prefs.OptionalNavTab
import com.example.ui.screens.ChatDetailScreen
import com.example.ui.screens.ChatsListScreen
import com.example.ui.screens.CloudAuthScreen
import com.example.ui.screens.CloudCallsTab
import com.example.ui.screens.CloudChatDetailScreen
import com.example.ui.screens.CloudChatsTab
import com.example.ui.screens.CloudDevicesTab
import com.example.ui.screens.CloudRingOverlay
import com.example.ui.screens.ConnectionHubScreen
import com.example.ui.screens.FolderSyncScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.authStateFlow
import com.example.ui.theme.LocalObsidianPalette
import com.example.ui.viewmodel.CloudSyncViewModel
import com.example.ui.viewmodel.MirsalViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch
import java.net.URLDecoder
import java.net.URLEncoder

object MirsalRoutes {
    const val CLOUD_CHATS = "cloud_chats"
    const val CLOUD_CALLS = "cloud_calls"
    const val CLOUD_DEVICES = "cloud_devices"
    const val CLOUD_CHAT_DETAIL = "cloud_chat/{chatId}"
    const val LOCAL_CHATS = "local_chats"
    const val LOCAL_CONNECT = "local_connect"
    const val FOLDER_SYNC = "folder_sync"
    const val LOCAL_CHAT_DETAIL = "local_chat/{sessionId}"
    const val SETTINGS = "settings"

    fun cloudChatDetail(chatId: String): String {
        val encoded = URLEncoder.encode(chatId, "UTF-8")
        return "cloud_chat/$encoded"
    }

    fun localChatDetail(sessionId: String): String {
        val encoded = URLEncoder.encode(sessionId, "UTF-8")
        return "local_chat/$encoded"
    }
}

private data class TopLevelDestination(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

@Composable
fun MirsalRoot(
    viewModel: MirsalViewModel,
    pendingOpenChatId: String? = null,
    onConsumePendingChatId: () -> Unit = {}
) {
    val context = LocalContext.current
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val palette = LocalObsidianPalette.current

    val auth = remember { Firebase.auth }
    val currentUser by auth.authStateFlow()
        .collectAsStateWithLifecycle(initialValue = auth.currentUser)

    val sessions by viewModel.sessions.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val networkSnapshot by viewModel.networkSnapshot.collectAsStateWithLifecycle()
    val serverState by viewModel.serverState.collectAsStateWithLifecycle()
    val discoveredPeers by viewModel.discoveredPeers.collectAsStateWithLifecycle()
    val isScanningPeers by viewModel.isScanningPeers.collectAsStateWithLifecycle()
    val deviceName by viewModel.deviceName.collectAsStateWithLifecycle()
    val deviceId by viewModel.deviceId.collectAsStateWithLifecycle()
    val serverPort by viewModel.serverPort.collectAsStateWithLifecycle()
    val autoStartServer by viewModel.autoStartServer.collectAsStateWithLifecycle()
    val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
    val accentPalette by viewModel.accentPalette.collectAsStateWithLifecycle()
    val autoSplitLongMessages by viewModel.autoSplitLongMessages.collectAsStateWithLifecycle()
    val markdownEnabled by viewModel.markdownEnabled.collectAsStateWithLifecycle()
    val chatVisualsMap by viewModel.chatVisualsMap.collectAsStateWithLifecycle()
    val syncFolders by viewModel.syncFolders.collectAsStateWithLifecycle()
    val syncChanges by viewModel.syncChanges.collectAsStateWithLifecycle()
    val isBackupBusy by viewModel.isBackupBusy.collectAsStateWithLifecycle()
    val backupImportPrompt by viewModel.backupImportPrompt.collectAsStateWithLifecycle()
    val notificationsEnabled by viewModel.notificationsEnabled.collectAsStateWithLifecycle()
    val backgroundListenerEnabled by viewModel.backgroundListenerEnabled.collectAsStateWithLifecycle()
    val vibrationEnabled by viewModel.vibrationEnabled.collectAsStateWithLifecycle()
    val headsUpEnabled by viewModel.headsUpEnabled.collectAsStateWithLifecycle()
    val messageSoundUri by viewModel.messageSoundUri.collectAsStateWithLifecycle()
    val callRingtoneUri by viewModel.callRingtoneUri.collectAsStateWithLifecycle()
    val visibleOptionalTabs by viewModel.visibleOptionalTabs.collectAsStateWithLifecycle()

    val cloudViewModel: CloudSyncViewModel? = currentUser?.let { user ->
        viewModel(
            key = "${user.uid}:$deviceId",
            factory = viewModelFactory {
                initializer {
                    val app = checkNotNull(this[APPLICATION_KEY]) { "APPLICATION_KEY missing" }
                    val databaseId = app.getString(R.string.firestore_database_id)
                    val db = FirebaseFirestore.getInstance(databaseId)
                    CloudSyncViewModel(
                        repository = CloudSyncRepository(db),
                        currentUserId = user.uid,
                        deviceName = deviceName,
                        deviceId = deviceId
                    )
                }
            }
        )
    }

    val notifPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.syncBackgroundListenerState(currentUser != null, backgroundListenerEnabled)
        }
    }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    LaunchedEffect(currentUser?.uid, backgroundListenerEnabled) {
        viewModel.syncBackgroundListenerState(currentUser != null, backgroundListenerEnabled)
    }

    LaunchedEffect(Unit) {
        viewModel.uiMessages.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    if (cloudViewModel != null) {
        LaunchedEffect(cloudViewModel) {
            cloudViewModel.events.collect { msg ->
                snackbarHostState.showSnackbar(msg)
            }
        }
    }

    LaunchedEffect(pendingOpenChatId, currentUser?.uid) {
        if (!pendingOpenChatId.isNullOrBlank() && currentUser != null) {
            navController.navigate(MirsalRoutes.cloudChatDetail(pendingOpenChatId)) {
                launchSingleTop = true
            }
            onConsumePendingChatId()
        }
    }

    val showToastMessage: (String) -> Unit = { msg ->
        scope.launch { snackbarHostState.showSnackbar(msg) }
    }

    val topLevelDestinations = remember(visibleOptionalTabs) {
        buildList {
            add(
                TopLevelDestination(
                    route = MirsalRoutes.CLOUD_CHATS,
                    label = "Chats",
                    selectedIcon = Icons.Filled.Chat,
                    unselectedIcon = Icons.Outlined.ChatBubbleOutline,
                    testTag = "nav_chats"
                )
            )
            if (OptionalNavTab.CALLS in visibleOptionalTabs) {
                add(
                    TopLevelDestination(
                        route = MirsalRoutes.CLOUD_CALLS,
                        label = "Calls",
                        selectedIcon = Icons.Filled.Call,
                        unselectedIcon = Icons.Outlined.Call,
                        testTag = "nav_calls"
                    )
                )
            }
            if (OptionalNavTab.DEVICES in visibleOptionalTabs) {
                add(
                    TopLevelDestination(
                        route = MirsalRoutes.CLOUD_DEVICES,
                        label = "Devices",
                        selectedIcon = Icons.Filled.Devices,
                        unselectedIcon = Icons.Outlined.Devices,
                        testTag = "nav_devices"
                    )
                )
            }
            if (OptionalNavTab.LOCAL in visibleOptionalTabs) {
                add(
                    TopLevelDestination(
                        route = MirsalRoutes.LOCAL_CHATS,
                        label = "Local",
                        selectedIcon = Icons.Filled.Wifi,
                        unselectedIcon = Icons.Outlined.Wifi,
                        testTag = "nav_local"
                    )
                )
            }
            add(
                TopLevelDestination(
                    route = MirsalRoutes.SETTINGS,
                    label = "Settings",
                    selectedIcon = Icons.Filled.Settings,
                    unselectedIcon = Icons.Outlined.Settings,
                    testTag = "nav_settings"
                )
            )
        }
    }

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route
    val showNavigationChrome = currentRoute in topLevelDestinations.map { it.route }

    val activeIncomingRing = cloudViewModel?.activeIncomingRing?.collectAsStateWithLifecycle()?.value
    val activeOutgoingRing = cloudViewModel?.activeOutgoingRing?.collectAsStateWithLifecycle()?.value

    LaunchedEffect(activeIncomingRing?.id, callRingtoneUri, vibrationEnabled) {
        if (activeIncomingRing != null) {
            RingtonePlayer.startRinging(context, callRingtoneUri, vibrationEnabled)
        } else {
            RingtonePlayer.stopRinging()
        }
    }

    DisposableEffect(Unit) {
        onDispose { RingtonePlayer.stopRinging() }
    }

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useNavRail = maxWidth >= 600.dp

            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                bottomBar = {
                    if (showNavigationChrome && !useNavRail) {
                        NavigationBar(
                            containerColor = palette.bar,
                            windowInsets = WindowInsets.navigationBars
                        ) {
                            topLevelDestinations.forEach { dest ->
                                val selected = currentRoute == dest.route
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = {
                                        navController.navigate(dest.route) {
                                            popUpTo(navController.graph.findStartDestination().id) {
                                                saveState = true
                                            }
                                            launchSingleTop = true
                                            restoreState = true
                                        }
                                    },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = palette.accent,
                                        selectedTextColor = MaterialTheme.colorScheme.onSurface,
                                        indicatorColor = palette.accentDeep,
                                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                    ),
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                            contentDescription = dest.label
                                        )
                                    },
                                    label = { Text(dest.label) },
                                    modifier = Modifier.testTag(dest.testTag)
                                )
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    if (showNavigationChrome && useNavRail) {
                        NavigationRail(containerColor = palette.bar) {
                            topLevelDestinations.forEach { dest ->
                                val selected = currentRoute == dest.route
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = {
                                        navController.navigate(dest.route) {
                                            popUpTo(navController.graph.findStartDestination().id) {
                                                saveState = true
                                            }
                                            launchSingleTop = true
                                            restoreState = true
                                        }
                                    },
                                    colors = NavigationRailItemDefaults.colors(
                                        selectedIconColor = palette.accent,
                                        selectedTextColor = MaterialTheme.colorScheme.onSurface,
                                        indicatorColor = palette.accentDeep,
                                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                    ),
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                            contentDescription = dest.label
                                        )
                                    },
                                    label = { Text(dest.label) },
                                    modifier = Modifier.testTag(dest.testTag)
                                )
                            }
                        }
                    }

                    Box(modifier = Modifier.weight(1f)) {
                        NavHost(
                            navController = navController,
                            startDestination = MirsalRoutes.CLOUD_CHATS,
                            modifier = Modifier.fillMaxSize()
                        ) {
                            composable(MirsalRoutes.CLOUD_CHATS) {
                                val user = currentUser
                                val vm = cloudViewModel
                                if (user == null || vm == null) {
                                    CloudAuthScreen(onShowMessage = showToastMessage)
                                } else {
                                    CloudChatsTab(
                                        user = user,
                                        viewModel = vm,
                                        chatVisualsMap = chatVisualsMap,
                                        onUpdateChatVisual = viewModel::updateChatVisual,
                                        onOpenChat = { chatId ->
                                            navController.navigate(MirsalRoutes.cloudChatDetail(chatId))
                                        },
                                        onOpenSettings = {
                                            navController.navigate(MirsalRoutes.SETTINGS) {
                                                popUpTo(navController.graph.findStartDestination().id) {
                                                    saveState = true
                                                }
                                                launchSingleTop = true
                                                restoreState = true
                                            }
                                        },
                                        onShowMessage = showToastMessage
                                    )
                                }
                            }

                            composable(
                                route = MirsalRoutes.CLOUD_CHAT_DETAIL,
                                arguments = listOf(navArgument("chatId") { type = NavType.StringType })
                            ) { backStackEntry ->
                                val rawArg = backStackEntry.arguments?.getString("chatId").orEmpty()
                                val chatId = runCatching { URLDecoder.decode(rawArg, "UTF-8") }.getOrDefault(rawArg)
                                val vm = cloudViewModel
                                if (vm == null) {
                                    CloudAuthScreen(onShowMessage = showToastMessage)
                                } else {
                                    CloudChatDetailScreen(
                                        chatId = chatId,
                                        viewModel = vm,
                                        autoSplitLongMessages = autoSplitLongMessages,
                                        markdownEnabled = markdownEnabled,
                                        chatVisualsMap = chatVisualsMap,
                                        onUpdateChatVisual = { visuals ->
                                            viewModel.updateChatVisual(chatId, visuals)
                                        },
                                        onBack = { navController.popBackStack() },
                                        onShowMessage = showToastMessage
                                    )
                                }
                            }

                            composable(MirsalRoutes.CLOUD_CALLS) {
                                val vm = cloudViewModel
                                if (vm == null) {
                                    CloudAuthScreen(onShowMessage = showToastMessage)
                                } else {
                                    CloudCallsTab(
                                        viewModel = vm,
                                        chatVisualsMap = chatVisualsMap
                                    )
                                }
                            }

                            composable(MirsalRoutes.CLOUD_DEVICES) {
                                val vm = cloudViewModel
                                if (vm == null) {
                                    CloudAuthScreen(onShowMessage = showToastMessage)
                                } else {
                                    CloudDevicesTab(viewModel = vm)
                                }
                            }

                            composable(MirsalRoutes.LOCAL_CHATS) {
                                ChatsListScreen(
                                    sessions = sessions,
                                    searchQuery = searchQuery,
                                    networkSnapshot = networkSnapshot,
                                    serverState = serverState,
                                    discoveredPeers = discoveredPeers,
                                    onSearchQueryChange = viewModel::onSearchQueryChanged,
                                    onOpenSession = { sessionId ->
                                        navController.navigate(MirsalRoutes.localChatDetail(sessionId))
                                    },
                                    onOpenPeer = { peer ->
                                        viewModel.openPeerSession(peer) { sid ->
                                            navController.navigate(MirsalRoutes.localChatDetail(sid))
                                        }
                                    },
                                    onAddManualPeer = { name, host, port ->
                                        viewModel.addManualPeer(name, host, port) { sid ->
                                            navController.navigate(MirsalRoutes.localChatDetail(sid))
                                        }
                                    },
                                    onToggleServer = viewModel::toggleServer,
                                    onGoToConnectHub = {
                                        navController.navigate(MirsalRoutes.LOCAL_CONNECT)
                                    },
                                    onOpenFolderSync = {
                                        navController.navigate(MirsalRoutes.FOLDER_SYNC)
                                    },
                                    onShowMessage = showToastMessage
                                )
                            }

                            composable(MirsalRoutes.LOCAL_CONNECT) {
                                ConnectionHubScreen(
                                    networkSnapshot = networkSnapshot,
                                    serverState = serverState,
                                    discoveredPeers = discoveredPeers,
                                    isScanning = isScanningPeers,
                                    onBack = { navController.popBackStack() },
                                    onToggleServer = viewModel::toggleServer,
                                    onRefreshNetwork = viewModel::refreshNetworkAndScan,
                                    onOpenPeer = { peer ->
                                        viewModel.openPeerSession(peer) { sid ->
                                            navController.navigate(MirsalRoutes.localChatDetail(sid))
                                        }
                                    },
                                    onOpenFolderSync = {
                                        navController.navigate(MirsalRoutes.FOLDER_SYNC)
                                    },
                                    onOpenWifiSettings = viewModel::openWifiSettings,
                                    onOpenTetheringSettings = viewModel::openTetheringSettings,
                                    onShowMessage = showToastMessage
                                )
                            }

                            composable(MirsalRoutes.FOLDER_SYNC) {
                                FolderSyncScreen(
                                    folders = syncFolders,
                                    changes = syncChanges,
                                    serverState = serverState,
                                    networkSnapshot = networkSnapshot,
                                    onBack = { navController.popBackStack() },
                                    onToggleServer = viewModel::toggleServer,
                                    onAddFolderUri = viewModel::addSafSyncFolder,
                                    onToggleSubfolders = viewModel::toggleSyncSubfolders,
                                    onRemoveFolder = viewModel::removeSyncFolder,
                                    onScanFolder = viewModel::scanSyncFolder,
                                    onAcceptBaseline = viewModel::acceptSyncBaseline,
                                    onKeepPhoneConflict = viewModel::resolveConflictKeepPhone,
                                    onKeepPcConflict = viewModel::resolveConflictKeepPc,
                                    onDismissChange = viewModel::dismissSyncChange,
                                    onShowMessage = showToastMessage
                                )
                            }

                            composable(
                                route = MirsalRoutes.LOCAL_CHAT_DETAIL,
                                arguments = listOf(navArgument("sessionId") { type = NavType.StringType })
                            ) { backStackEntry ->
                                val rawArg = backStackEntry.arguments?.getString("sessionId").orEmpty()
                                val sessionId = runCatching { URLDecoder.decode(rawArg, "UTF-8") }.getOrDefault(rawArg)

                                val session by viewModel.observeSession(sessionId)
                                    .collectAsStateWithLifecycle(initialValue = null)
                                val messages by viewModel.observeMessages(sessionId)
                                    .collectAsStateWithLifecycle(initialValue = emptyList())

                                LaunchedEffect(sessionId) {
                                    viewModel.markSessionRead(sessionId)
                                }

                                ChatDetailScreen(
                                    session = session,
                                    messages = messages,
                                    markdownEnabled = markdownEnabled,
                                    apkExporter = viewModel.apkExporter,
                                    onBack = { navController.popBackStack() },
                                    onSendText = { text -> viewModel.sendText(sessionId, text) },
                                    onSendTextAsFile = { text, fileName, mimeType ->
                                        viewModel.sendTextAsFile(sessionId, text, fileName, mimeType)
                                    },
                                    onSendUri = { uri -> viewModel.sendUri(sessionId, uri) },
                                    onSendSelfApk = { viewModel.sendSelfApkInChat(sessionId) },
                                    onEditMessage = viewModel::editMessage,
                                    onSaveToDownloads = viewModel::saveToDownloads,
                                    onDeleteMessage = viewModel::deleteMessage,
                                    onClearHistory = { viewModel.clearSessionHistory(sessionId) },
                                    onShowToast = showToastMessage
                                )
                            }

                            composable(MirsalRoutes.SETTINGS) {
                                SettingsScreen(
                                    currentUser = currentUser,
                                    apkInfo = viewModel.apkInfo,
                                    networkSnapshot = networkSnapshot,
                                    serverState = serverState,
                                    deviceName = deviceName,
                                    serverPort = serverPort,
                                    autoStartServer = autoStartServer,
                                    themeMode = themeMode,
                                    accentPalette = accentPalette,
                                    autoSplitLongMessages = autoSplitLongMessages,
                                    markdownEnabled = markdownEnabled,
                                    notificationsEnabled = notificationsEnabled,
                                    backgroundListenerEnabled = backgroundListenerEnabled,
                                    vibrationEnabled = vibrationEnabled,
                                    headsUpEnabled = headsUpEnabled,
                                    messageSoundUri = messageSoundUri,
                                    callRingtoneUri = callRingtoneUri,
                                    visibleOptionalTabs = visibleOptionalTabs,
                                    isBackupBusy = isBackupBusy,
                                    backupImportPrompt = backupImportPrompt,
                                    onUpdateDeviceName = viewModel::updateDeviceName,
                                    onUpdateServerPort = viewModel::updateServerPort,
                                    onUpdateAutoStart = viewModel::updateAutoStart,
                                    onToggleServer = viewModel::toggleServer,
                                    onOpenLocalHub = {
                                        navController.navigate(MirsalRoutes.LOCAL_CONNECT)
                                    },
                                    onOpenFolderSync = {
                                        navController.navigate(MirsalRoutes.FOLDER_SYNC)
                                    },
                                    onUpdateThemeMode = viewModel::updateThemeMode,
                                    onUpdateAccentPalette = viewModel::updateAccentPalette,
                                    onUpdateAutoSplitLongMessages = viewModel::updateAutoSplitLongMessages,
                                    onUpdateMarkdownEnabled = viewModel::updateMarkdownEnabled,
                                    onUpdateNotificationsEnabled = viewModel::updateNotificationsEnabled,
                                    onUpdateBackgroundListenerEnabled = { enabled ->
                                        viewModel.updateBackgroundListenerEnabled(enabled, currentUser != null)
                                    },
                                    onUpdateVibrationEnabled = viewModel::updateVibrationEnabled,
                                    onUpdateHeadsUpEnabled = viewModel::updateHeadsUpEnabled,
                                    onUpdateMessageSoundUri = viewModel::updateMessageSoundUri,
                                    onUpdateCallRingtoneUri = viewModel::updateCallRingtoneUri,
                                    onToggleOptionalTab = viewModel::updateOptionalTabVisible,
                                    onExportApkToUri = viewModel::exportApkToUri,
                                    onShareApk = viewModel::shareApk,
                                    onExportBackupZip = { uri ->
                                        viewModel.exportFullBackup(uri, currentUser?.uid)
                                    },
                                    onImportBackupZip = viewModel::inspectBackupZip,
                                    onConfirmUploadRestoredCloud = {
                                        viewModel.confirmUploadRestoredCloud(currentUser?.uid)
                                    },
                                    onDismissBackupPrompt = viewModel::dismissBackupPrompt,
                                    onGoToCloudAuth = {
                                        navController.navigate(MirsalRoutes.CLOUD_CHATS) {
                                            popUpTo(navController.graph.findStartDestination().id) {
                                                saveState = true
                                            }
                                            launchSingleTop = true
                                            restoreState = true
                                        }
                                    }
                                )
                            }
                        }

                        if (cloudViewModel != null && (activeIncomingRing != null || activeOutgoingRing != null)) {
                            CloudRingOverlay(
                                incomingRing = activeIncomingRing,
                                outgoingRing = activeOutgoingRing,
                                viewModel = cloudViewModel
                            )
                        }
                    }
                }
            }
        }
    }
}
