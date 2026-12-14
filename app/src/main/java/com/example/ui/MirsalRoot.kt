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
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.outlined.Android
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.CloudQueue
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.ui.screens.ChatDetailScreen
import com.example.ui.screens.ChatsListScreen
import com.example.ui.screens.CloudSyncGate
import com.example.ui.screens.ConnectionHubScreen
import com.example.ui.screens.ExportAndFilesScreen
import com.example.ui.viewmodel.MirsalViewModel
import kotlinx.coroutines.launch
import java.net.URLDecoder
import java.net.URLEncoder

object MirsalRoutes {
    const val CHATS = "chats"
    const val CLOUD = "cloud"
    const val CONNECT = "connect"
    const val EXPORT = "export"
    const val CHAT_DETAIL = "chat/{sessionId}"

    fun chatDetail(sessionId: String): String {
        val encoded = URLEncoder.encode(sessionId, "UTF-8")
        return "chat/$encoded"
    }
}

private data class TopLevelDestination(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

private val topLevelDestinations = listOf(
    TopLevelDestination(
        route = MirsalRoutes.CHATS,
        label = "محلي",
        selectedIcon = Icons.Filled.ChatBubble,
        unselectedIcon = Icons.Outlined.ChatBubbleOutline,
        testTag = "nav_chats"
    ),
    TopLevelDestination(
        route = MirsalRoutes.CLOUD,
        label = "السحابة",
        selectedIcon = Icons.Filled.CloudDone,
        unselectedIcon = Icons.Outlined.CloudQueue,
        testTag = "nav_cloud"
    ),
    TopLevelDestination(
        route = MirsalRoutes.CONNECT,
        label = "الاتصال",
        selectedIcon = Icons.Filled.Wifi,
        unselectedIcon = Icons.Outlined.Wifi,
        testTag = "nav_connect"
    ),
    TopLevelDestination(
        route = MirsalRoutes.EXPORT,
        label = "التطبيق",
        selectedIcon = Icons.Filled.Android,
        unselectedIcon = Icons.Outlined.Android,
        testTag = "nav_export"
    )
)

@Composable
fun MirsalRoot(viewModel: MirsalViewModel) {
    val context = LocalContext.current
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    val sessions by viewModel.sessions.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val networkSnapshot by viewModel.networkSnapshot.collectAsStateWithLifecycle()
    val serverState by viewModel.serverState.collectAsStateWithLifecycle()
    val discoveredPeers by viewModel.discoveredPeers.collectAsStateWithLifecycle()
    val isScanningPeers by viewModel.isScanningPeers.collectAsStateWithLifecycle()
    val mediaAndFiles by viewModel.allMediaAndFiles.collectAsStateWithLifecycle()
    val totalBytes by viewModel.totalTransferredBytes.collectAsStateWithLifecycle()
    val totalMsgCount by viewModel.totalMessageCount.collectAsStateWithLifecycle()
    val deviceName by viewModel.deviceName.collectAsStateWithLifecycle()
    val serverPort by viewModel.serverPort.collectAsStateWithLifecycle()
    val autoStartServer by viewModel.autoStartServer.collectAsStateWithLifecycle()
    val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()

    // Request POST_NOTIFICATIONS on Android 13+ so foreground server indicator can appear cleanly
    val notifPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { }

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

    LaunchedEffect(Unit) {
        viewModel.uiMessages.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    val showToastMessage: (String) -> Unit = { msg ->
        scope.launch { snackbarHostState.showSnackbar(msg) }
    }

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route
    val showNavigationChrome = currentRoute in topLevelDestinations.map { it.route }

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useNavRail = maxWidth >= 600.dp

            Scaffold(
                snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                bottomBar = {
                    if (showNavigationChrome && !useNavRail) {
                        NavigationBar(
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
                        NavigationRail {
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
                            startDestination = MirsalRoutes.CHATS,
                            modifier = Modifier.fillMaxSize()
                        ) {
                            composable(MirsalRoutes.CHATS) {
                                ChatsListScreen(
                                    sessions = sessions,
                                    searchQuery = searchQuery,
                                    networkSnapshot = networkSnapshot,
                                    serverState = serverState,
                                    discoveredPeers = discoveredPeers,
                                    onSearchQueryChange = viewModel::onSearchQueryChanged,
                                    onOpenSession = { sessionId ->
                                        navController.navigate(MirsalRoutes.chatDetail(sessionId))
                                    },
                                    onOpenPeer = { peer ->
                                        viewModel.openPeerSession(peer) { sid ->
                                            navController.navigate(MirsalRoutes.chatDetail(sid))
                                        }
                                    },
                                    onAddManualPeer = { name, host, port ->
                                        viewModel.addManualPeer(name, host, port) { sid ->
                                            navController.navigate(MirsalRoutes.chatDetail(sid))
                                        }
                                    },
                                    onToggleServer = viewModel::toggleServer,
                                    onGoToConnectHub = {
                                        navController.navigate(MirsalRoutes.CONNECT) {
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

                            composable(MirsalRoutes.CLOUD) {
                                CloudSyncGate(
                                    deviceName = deviceName,
                                    onShowMessage = showToastMessage
                                )
                            }

                            composable(MirsalRoutes.CONNECT) {
                                ConnectionHubScreen(
                                    networkSnapshot = networkSnapshot,
                                    serverState = serverState,
                                    discoveredPeers = discoveredPeers,
                                    isScanning = isScanningPeers,
                                    onToggleServer = viewModel::toggleServer,
                                    onRefreshNetwork = viewModel::refreshNetworkAndScan,
                                    onOpenPeer = { peer ->
                                        viewModel.openPeerSession(peer) { sid ->
                                            navController.navigate(MirsalRoutes.chatDetail(sid))
                                        }
                                    },
                                    onOpenWifiSettings = viewModel::openWifiSettings,
                                    onOpenTetheringSettings = viewModel::openTetheringSettings,
                                    onExportVpnScript = viewModel::exportVpnBypassScriptToUri,
                                    onShareVpnScript = viewModel::shareVpnBypassScript,
                                    onShowMessage = showToastMessage
                                )
                            }

                            composable(MirsalRoutes.EXPORT) {
                                ExportAndFilesScreen(
                                    apkInfo = viewModel.apkInfo,
                                    networkSnapshot = networkSnapshot,
                                    serverState = serverState,
                                    mediaAndFiles = mediaAndFiles,
                                    totalTransferredBytes = totalBytes,
                                    totalMessageCount = totalMsgCount,
                                    deviceName = deviceName,
                                    serverPort = serverPort,
                                    autoStartServer = autoStartServer,
                                    themeMode = themeMode,
                                    apkExporter = viewModel.apkExporter,
                                    onExportApkToUri = viewModel::exportApkToUri,
                                    onShareApk = viewModel::shareApk,
                                    onSaveFileToDownloads = viewModel::saveToDownloads,
                                    onUpdateDeviceName = viewModel::updateDeviceName,
                                    onUpdateServerPort = viewModel::updateServerPort,
                                    onUpdateAutoStart = viewModel::updateAutoStart,
                                    onUpdateThemeMode = viewModel::updateThemeMode,
                                    onShowMessage = showToastMessage
                                )
                            }

                            composable(
                                route = MirsalRoutes.CHAT_DETAIL,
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
                                    themeMode = themeMode,
                                    apkExporter = viewModel.apkExporter,
                                    onBack = { navController.popBackStack() },
                                    onSendText = { text -> viewModel.sendText(sessionId, text) },
                                    onSendUri = { uri -> viewModel.sendUri(sessionId, uri) },
                                    onSendSelfApk = { viewModel.sendSelfApkInChat(sessionId) },
                                    onSaveToDownloads = viewModel::saveToDownloads,
                                    onDeleteMessage = viewModel::deleteMessage,
                                    onClearHistory = { viewModel.clearSessionHistory(sessionId) },
                                    onShowToast = showToastMessage
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
