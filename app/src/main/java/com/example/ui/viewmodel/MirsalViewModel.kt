package com.example.ui.viewmodel

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.MirsalApp
import com.example.apk.ApkInfo
import com.example.cloud.CloudListenerService
import com.example.cloud.CloudNotificationHelper
import com.example.data.backup.BackupImportPromptState
import com.example.data.backup.BackupManager
import com.example.data.cloud.CloudSyncRepository
import com.example.data.db.AppDatabase
import com.example.data.db.ChatMessageEntity
import com.example.data.db.ChatSessionEntity
import com.example.data.db.MessageSender
import com.example.data.db.TransportMode
import com.example.data.prefs.DevicePreferences
import com.example.data.prefs.OptionalNavTab
import com.example.data.repo.ChatRepository
import com.example.network.DiscoveredPeer
import com.example.network.LocalServerService
import com.example.network.LocalServerState
import com.example.network.NetworkSnapshot
import com.example.network.SyncChangeItem
import com.example.network.SyncFolderMapping
import com.example.ui.components.ChatVisuals
import com.example.ui.theme.AppAccentPalette
import com.example.ui.theme.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

class MirsalViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as MirsalApp
    private val repository = app.repository
    private val preferences = app.preferences
    private val networkMonitor = app.networkMonitor
    private val nsdManager = app.nsdManager
    private val httpServer = app.httpServer
    private val folderSyncManager = app.folderSyncManager
    private val backupManager = BackupManager(app, repository, preferences)
    val apkExporter = app.apkExporter

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    val sessions: StateFlow<List<ChatSessionEntity>> = combine(
        repository.sessions,
        _searchQuery
    ) { list, query ->
        val q = query.trim()
        if (q.isEmpty()) list
        else list.filter {
            it.title.contains(q, ignoreCase = true) ||
                it.lastMessagePreview.contains(q, ignoreCase = true) ||
                it.subtitle.contains(q, ignoreCase = true)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val networkSnapshot: StateFlow<NetworkSnapshot> = networkMonitor.snapshot
    val serverState: StateFlow<LocalServerState> = httpServer.state
    val discoveredPeers: StateFlow<List<DiscoveredPeer>> = nsdManager.peers
    val isScanningPeers: StateFlow<Boolean> = nsdManager.isScanning
    val allMediaAndFiles: StateFlow<List<ChatMessageEntity>> = repository.allMediaAndFiles
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val totalTransferredBytes: StateFlow<Long> = repository.totalTransferredBytes
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0L)
    val totalMessageCount: StateFlow<Int> = repository.totalMessageCount
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val deviceName: StateFlow<String> = preferences.deviceName
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), DevicePreferences.defaultDeviceName())
    val serverPort: StateFlow<Int> = preferences.serverPort
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 8080)
    val autoStartServer: StateFlow<Boolean> = preferences.autoStartServer
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)
    val themeMode: StateFlow<ThemeMode> = preferences.themeMode
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ThemeMode.DARK)
    val accentPalette: StateFlow<AppAccentPalette> = preferences.accentPalette
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppAccentPalette.OBSIDIAN_VIOLET)
    val autoSplitLongMessages: StateFlow<Boolean> = preferences.autoSplitLongMessages
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)
    val markdownEnabled: StateFlow<Boolean> = preferences.markdownEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)
    val chatVisualsMap: StateFlow<Map<String, ChatVisuals>> = preferences.chatVisualsMap
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    val syncFolders: StateFlow<List<SyncFolderMapping>> = folderSyncManager.foldersFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val syncChanges: StateFlow<List<SyncChangeItem>> = folderSyncManager.changes

    private val _backupImportPrompt = MutableStateFlow<BackupImportPromptState?>(null)
    val backupImportPrompt: StateFlow<BackupImportPromptState?> = _backupImportPrompt.asStateFlow()

    private val _isBackupBusy = MutableStateFlow(false)
    val isBackupBusy: StateFlow<Boolean> = _isBackupBusy.asStateFlow()

    val notificationsEnabled: StateFlow<Boolean> = preferences.notificationsEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)
    val backgroundListenerEnabled: StateFlow<Boolean> = preferences.backgroundListenerEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)
    val vibrationEnabled: StateFlow<Boolean> = preferences.vibrationEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)
    val headsUpEnabled: StateFlow<Boolean> = preferences.headsUpEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)
    val messageSoundUri: StateFlow<String?> = preferences.messageSoundUri
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    val callRingtoneUri: StateFlow<String?> = preferences.callRingtoneUri
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    val visibleOptionalTabs: StateFlow<Set<OptionalNavTab>> = preferences.visibleOptionalTabs
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000),
            setOf(OptionalNavTab.CALLS, OptionalNavTab.DEVICES)
        )

    private val _deviceId = MutableStateFlow("dev_android")
    val deviceId: StateFlow<String> = _deviceId.asStateFlow()

    val apkInfo: ApkInfo = apkExporter.getApkInfo()

    private val _uiMessages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val uiMessages: SharedFlow<String> = _uiMessages.asSharedFlow()

    init {
        viewModelScope.launch {
            _deviceId.value = preferences.getOrCreateDeviceId()
            // Local servers stay OFF by default unless user explicitly enabled autoStartServer
            val auto = preferences.autoStartServer.first()
            val port = preferences.serverPort.first()
            val name = preferences.deviceName.first()
            if (auto && !httpServer.state.value.isRunning) {
                startServerInternal(port, name)
                nsdManager.startDiscovery()
            }
        }
    }

    fun onSearchQueryChanged(query: String) {
        _searchQuery.value = query
    }

    fun observeSession(sessionId: String): Flow<ChatSessionEntity?> =
        repository.observeSession(sessionId)

    fun observeMessages(sessionId: String): Flow<List<ChatMessageEntity>> =
        repository.observeMessages(sessionId)

    fun markSessionRead(sessionId: String) {
        viewModelScope.launch { repository.clearUnread(sessionId) }
    }

    fun toggleServer() {
        if (httpServer.state.value.isRunning) {
            stopServer()
        } else {
            startServer()
        }
    }

    fun startServer() {
        viewModelScope.launch {
            startServerInternal(serverPort.value, deviceName.value)
            nsdManager.startDiscovery()
            _uiMessages.tryEmit("Local transfer server started on port ${serverPort.value}")
        }
    }

    private fun startServerInternal(port: Int, name: String) {
        networkMonitor.refresh()
        runCatching {
            LocalServerService.start(app, port, name)
        }.onFailure {
            httpServer.start(port, name)
            nsdManager.registerService(name, port)
        }
    }

    fun stopServer() {
        runCatching { LocalServerService.stop(app) }
        httpServer.stop()
        nsdManager.unregisterService()
        nsdManager.stopDiscovery()
        _uiMessages.tryEmit("Local transfer server stopped")
    }

    fun refreshNetworkAndScan() {
        networkMonitor.refresh()
        nsdManager.startDiscovery()
        _uiMessages.tryEmit("Network interfaces refreshed and scanning nearby devices")
    }

    fun sendText(sessionId: String, text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            val myName = deviceName.value
            repository.sendTextMessage(
                sessionId = sessionId,
                text = clean,
                sender = MessageSender.ME,
                senderName = myName
            )
            val session = repository.getSessionById(sessionId)
            val host = session?.peerHost
            val port = session?.peerPort
            if (session?.transportMode == TransportMode.PEER && !host.isNullOrBlank() && port != null) {
                val replySessionId = "peer_remote_${myName.hashCode()}"
                val res = nsdManager.sendTextToPeer(host, port, myName, clean, replySessionId)
                if (res.isFailure) {
                    _uiMessages.tryEmit("Saved locally, unable to reach peer device")
                }
            }
        }
    }

    fun sendUri(sessionId: String, uri: Uri, caption: String = "") {
        viewModelScope.launch {
            val myName = deviceName.value
            val result = repository.saveIncomingOrOutgoingUri(
                sessionId = sessionId,
                uri = uri,
                sender = MessageSender.ME,
                senderName = myName,
                caption = caption
            )
            result.onSuccess { msg ->
                val session = repository.getSessionById(sessionId)
                val host = session?.peerHost
                val port = session?.peerPort
                val file = msg.localFilePath?.let { File(it) }
                if (session?.transportMode == TransportMode.PEER &&
                    !host.isNullOrBlank() && port != null && file != null && file.exists()
                ) {
                    val replySessionId = "peer_remote_${myName.hashCode()}"
                    val sendRes = nsdManager.sendFileToPeer(
                        host = host,
                        port = port,
                        senderName = myName,
                        file = file,
                        fileName = msg.fileName ?: file.name,
                        mimeType = msg.mimeType ?: "application/octet-stream",
                        targetSessionId = replySessionId
                    )
                    if (sendRes.isFailure) {
                        _uiMessages.tryEmit("Saved locally, failed to send file to peer")
                    }
                }
            }.onFailure { err ->
                _uiMessages.tryEmit(err.message ?: "Unable to attach file")
            }
        }
    }

    fun sendTextAsFile(sessionId: String, text: String, fileName: String, mimeType: String = "text/plain") {
        if (text.isBlank()) return
        viewModelScope.launch {
            val myName = deviceName.value
            val result = repository.sendTextAsFile(
                sessionId = sessionId,
                text = text,
                fileName = fileName,
                mimeType = mimeType,
                sender = MessageSender.ME,
                senderName = myName
            )
            result.onSuccess { msg ->
                _uiMessages.tryEmit("Sent as file: ${msg.fileName ?: fileName}")
                val session = repository.getSessionById(sessionId)
                val host = session?.peerHost
                val port = session?.peerPort
                val file = msg.localFilePath?.let { File(it) }
                if (session?.transportMode == TransportMode.PEER &&
                    !host.isNullOrBlank() && port != null && file != null && file.exists()
                ) {
                    nsdManager.sendFileToPeer(
                        host = host,
                        port = port,
                        senderName = myName,
                        file = file,
                        fileName = msg.fileName ?: fileName,
                        mimeType = msg.mimeType ?: mimeType,
                        targetSessionId = "peer_remote_${myName.hashCode()}"
                    )
                }
            }.onFailure { err ->
                _uiMessages.tryEmit(err.message ?: "Unable to send text as file")
            }
        }
    }

    fun sendSelfApkInChat(sessionId: String) {
        viewModelScope.launch {
            val myName = deviceName.value
            val res = repository.recordSelfApkMessage(
                sessionId = sessionId,
                apkSourcePath = apkInfo.sourcePath,
                apkFileName = apkInfo.suggestedFileName,
                senderName = myName
            )
            res.onSuccess { msg ->
                _uiMessages.tryEmit("Fast APK package prepared in chat")
                val session = repository.getSessionById(sessionId)
                val host = session?.peerHost
                val port = session?.peerPort
                val file = msg.localFilePath?.let { File(it) }
                if (session?.transportMode == TransportMode.PEER &&
                    !host.isNullOrBlank() && port != null && file != null
                ) {
                    nsdManager.sendFileToPeer(
                        host = host,
                        port = port,
                        senderName = myName,
                        file = file,
                        fileName = msg.fileName ?: apkInfo.suggestedFileName,
                        mimeType = "application/vnd.android.package-archive",
                        targetSessionId = "peer_remote_${myName.hashCode()}"
                    )
                }
            }.onFailure {
                _uiMessages.tryEmit("Failed to prepare APK package")
            }
        }
    }

    fun openPeerSession(peer: DiscoveredPeer, onReady: (String) -> Unit) {
        viewModelScope.launch {
            repository.upsertPeerSession(
                sessionId = peer.sessionId,
                title = peer.displayName,
                subtitle = "${peer.host}:${peer.port}",
                transportMode = TransportMode.PEER,
                peerHost = peer.host,
                peerPort = peer.port
            )
            onReady(peer.sessionId)
        }
    }

    fun addManualPeer(name: String, host: String, port: Int, onReady: (String) -> Unit) {
        val cleanHost = host.trim()
        if (cleanHost.isEmpty()) return
        val cleanName = name.trim().ifEmpty { cleanHost }
        val sessionId = "peer_${cleanHost.replace('.', '_')}_$port"
        viewModelScope.launch {
            repository.upsertPeerSession(
                sessionId = sessionId,
                title = cleanName,
                subtitle = "$cleanHost:$port",
                transportMode = TransportMode.PEER,
                peerHost = cleanHost,
                peerPort = port
            )
            onReady(sessionId)
        }
    }

    fun editMessage(message: ChatMessageEntity, newText: String) {
        viewModelScope.launch {
            if (repository.editMessageText(message, newText)) {
                _uiMessages.tryEmit("Message updated")
            }
        }
    }

    fun deleteMessage(message: ChatMessageEntity) {
        viewModelScope.launch {
            repository.deleteMessage(message)
        }
    }

    fun clearSessionHistory(sessionId: String) {
        viewModelScope.launch {
            repository.clearSessionHistory(sessionId)
            _uiMessages.tryEmit("Local chat history cleared")
        }
    }

    fun saveToDownloads(message: ChatMessageEntity) {
        viewModelScope.launch {
            repository.saveFileToPublicDownloads(message)
                .onSuccess { path -> _uiMessages.tryEmit("Saved to $path") }
                .onFailure { err -> _uiMessages.tryEmit(err.message ?: "Failed to save file") }
        }
    }

    fun exportApkToUri(uri: Uri) {
        viewModelScope.launch {
            apkExporter.exportApkToUri(uri)
                .onSuccess { bytes ->
                    _uiMessages.tryEmit("APK exported (${ChatRepository.formatFileSize(bytes)})")
                }
                .onFailure { err ->
                    _uiMessages.tryEmit(err.message ?: "Failed to export APK")
                }
        }
    }

    fun shareApk(onIntentReady: (Intent) -> Unit) {
        viewModelScope.launch {
            apkExporter.prepareShareableApkFile()
                .onSuccess { file ->
                    onIntentReady(apkExporter.buildShareApkIntent(file))
                }
                .onFailure { err ->
                    _uiMessages.tryEmit(err.message ?: "Unable to share APK")
                }
        }
    }

    fun updateDeviceName(name: String) {
        viewModelScope.launch {
            preferences.setDeviceName(name)
            httpServer.updateDeviceName(name)
            if (httpServer.state.value.isRunning) {
                nsdManager.registerService(name, httpServer.state.value.port)
            }
            _uiMessages.tryEmit("Device name updated")
        }
    }

    fun updateServerPort(port: Int) {
        viewModelScope.launch {
            preferences.setServerPort(port)
            if (httpServer.state.value.isRunning) {
                startServerInternal(port.coerceIn(1024, 65535), deviceName.value)
            }
            _uiMessages.tryEmit("Local server port updated to $port")
        }
    }

    fun updateThemeMode(mode: ThemeMode) {
        viewModelScope.launch { preferences.setThemeMode(mode) }
    }

    fun updateAccentPalette(palette: AppAccentPalette) {
        viewModelScope.launch { preferences.setAccentPalette(palette) }
    }

    fun updateAutoSplitLongMessages(enabled: Boolean) {
        viewModelScope.launch { preferences.setAutoSplitLongMessages(enabled) }
    }

    fun updateMarkdownEnabled(enabled: Boolean) {
        viewModelScope.launch { preferences.setMarkdownEnabled(enabled) }
    }

    fun updateChatVisual(chatId: String, visuals: ChatVisuals) {
        viewModelScope.launch { preferences.setChatVisual(chatId, visuals) }
    }

    fun addSafSyncFolder(uri: Uri) {
        viewModelScope.launch {
            folderSyncManager.addSafFolder(uri)
                .onSuccess { folder ->
                    _uiMessages.tryEmit("Mapped sync folder: ${folder.friendlyPath}")
                }
                .onFailure { err ->
                    _uiMessages.tryEmit(err.message ?: "Unable to map folder")
                }
        }
    }

    fun toggleSyncSubfolders(folderId: String, include: Boolean) {
        viewModelScope.launch { folderSyncManager.setIncludeSubfolders(folderId, include) }
    }

    fun removeSyncFolder(folderId: String) {
        viewModelScope.launch {
            folderSyncManager.removeFolder(folderId)
            _uiMessages.tryEmit("Removed sync folder mapping")
        }
    }

    fun scanSyncFolder(folderId: String) {
        viewModelScope.launch {
            val found = folderSyncManager.scanFolderChanges(folderId)
            if (found.isEmpty()) {
                _uiMessages.tryEmit("No changes detected against baseline")
            } else {
                _uiMessages.tryEmit("Detected ${found.size} file change(s)")
            }
        }
    }

    fun acceptSyncBaseline(folderId: String) {
        viewModelScope.launch {
            folderSyncManager.acceptBaselineForFolder(folderId)
            _uiMessages.tryEmit("Folder baseline saved")
        }
    }

    fun resolveConflictKeepPhone(item: SyncChangeItem) {
        viewModelScope.launch {
            folderSyncManager.resolveConflictKeepPhoneBackup(item)
                .onSuccess { _uiMessages.tryEmit("Restored phone copy of ${item.relativePath}") }
                .onFailure { _uiMessages.tryEmit(it.message ?: "Failed to restore phone copy") }
        }
    }

    fun resolveConflictKeepPc(item: SyncChangeItem) {
        viewModelScope.launch {
            folderSyncManager.resolveConflictKeepPcVersion(item)
                .onSuccess { _uiMessages.tryEmit("Kept PC copy of ${item.relativePath}") }
                .onFailure { _uiMessages.tryEmit(it.message ?: "Failed to update conflict") }
        }
    }

    fun dismissSyncChange(itemId: String) {
        viewModelScope.launch { folderSyncManager.dismissChangeItem(itemId) }
    }

    fun exportFullBackup(destUri: Uri, userId: String?) {
        if (_isBackupBusy.value) return
        viewModelScope.launch {
            _isBackupBusy.value = true
            try {
                val cloudSnap = if (!userId.isNullOrBlank()) {
                    CloudSyncRepository(app).fetchCloudBackupSnapshot(userId).getOrNull()
                } else null
                backupManager.exportBackupToZip(destUri, cloudSnap)
                    .onSuccess { s ->
                        val msg = "Backup exported (${s.localMessages} local msgs, ${s.cloudMessages} cloud msgs, ${s.localFiles} files)"
                        _uiMessages.tryEmit(msg)
                    }
                    .onFailure { err ->
                        _uiMessages.tryEmit(err.message ?: "Backup export failed")
                    }
            } finally {
                _isBackupBusy.value = false
            }
        }
    }

    fun inspectBackupZip(srcUri: Uri) {
        if (_isBackupBusy.value) return
        viewModelScope.launch {
            _isBackupBusy.value = true
            try {
                val repo = CloudSyncRepository(app)
                backupManager.inspectAndRestoreLocal(srcUri, repo)
                    .onSuccess { prompt ->
                        if (prompt.cloudChats.isEmpty() && prompt.cloudMessages.isEmpty()) {
                            _uiMessages.tryEmit(
                                "Restored settings & ${prompt.localMessagesRestored} local message(s) (${prompt.localFilesRestored} files)"
                            )
                        } else {
                            _backupImportPrompt.value = prompt
                        }
                    }
                    .onFailure { err ->
                        _uiMessages.tryEmit(err.message ?: "Failed to import backup archive")
                    }
            } finally {
                _isBackupBusy.value = false
            }
        }
    }

    fun confirmUploadRestoredCloud(userId: String?) {
        val prompt = _backupImportPrompt.value ?: return
        if (userId.isNullOrBlank()) {
            _uiMessages.tryEmit("Sign in with Google first to upload cloud chats")
            return
        }
        viewModelScope.launch {
            _isBackupBusy.value = true
            _backupImportPrompt.value = null
            try {
                val res = CloudSyncRepository(app).restoreCloudBackup(
                    userId = userId,
                    chats = prompt.cloudChats,
                    messages = prompt.cloudMessages,
                    fallbackDeviceName = deviceName.value
                )
                res.onSuccess { count ->
                    _uiMessages.tryEmit("Restored local backup & synced $count cloud item(s)")
                }.onFailure { err ->
                    _uiMessages.tryEmit("Local restored, cloud upload failed: ${err.message}")
                }
            } finally {
                _isBackupBusy.value = false
            }
        }
    }

    fun dismissBackupPrompt() {
        val prompt = _backupImportPrompt.value
        _backupImportPrompt.value = null
        if (prompt != null) {
            _uiMessages.tryEmit(
                "Local settings & ${prompt.localMessagesRestored} message(s) restored (cloud skipped)"
            )
        }
    }

    fun updateAutoStart(enabled: Boolean) {
        viewModelScope.launch { preferences.setAutoStartServer(enabled) }
    }

    fun updateNotificationsEnabled(enabled: Boolean) {
        viewModelScope.launch { preferences.setNotificationsEnabled(enabled) }
    }

    fun updateBackgroundListenerEnabled(enabled: Boolean, isSignedIn: Boolean) {
        viewModelScope.launch {
            preferences.setBackgroundListenerEnabled(enabled)
            syncBackgroundListenerState(isSignedIn, enabled)
        }
    }

    fun syncBackgroundListenerState(isSignedIn: Boolean, enabled: Boolean = backgroundListenerEnabled.value) {
        if (isSignedIn && enabled && CloudNotificationHelper.hasNotificationPermission(app)) {
            if (!CloudListenerService.isRunning) {
                runCatching { CloudListenerService.start(app) }
            }
        } else {
            if (CloudListenerService.isRunning) {
                runCatching { CloudListenerService.stop(app) }
            }
        }
    }

    fun updateVibrationEnabled(enabled: Boolean) {
        viewModelScope.launch { preferences.setVibrationEnabled(enabled) }
    }

    fun updateHeadsUpEnabled(enabled: Boolean) {
        viewModelScope.launch { preferences.setHeadsUpEnabled(enabled) }
    }

    fun updateMessageSoundUri(uri: String?) {
        viewModelScope.launch {
            preferences.setMessageSoundUri(uri)
            _uiMessages.tryEmit("Message notification sound updated")
        }
    }

    fun updateCallRingtoneUri(uri: String?) {
        viewModelScope.launch {
            preferences.setCallRingtoneUri(uri)
            _uiMessages.tryEmit("Call ringtone updated")
        }
    }

    fun updateOptionalTabVisible(tab: OptionalNavTab, visible: Boolean) {
        viewModelScope.launch {
            preferences.setOptionalTabVisible(tab, visible)
        }
    }

    fun handleIncomingSharedUri(uri: Uri?, sharedText: String?) {
        viewModelScope.launch {
            if (uri != null) {
                repository.saveIncomingOrOutgoingUri(
                    sessionId = AppDatabase.SESSION_LOCAL_VAULT,
                    uri = uri,
                    sender = MessageSender.ME,
                    senderName = deviceName.value,
                    caption = sharedText.orEmpty()
                )
                _uiMessages.tryEmit("File added to Local Quick Vault")
            } else if (!sharedText.isNullOrBlank()) {
                repository.sendTextMessage(
                    sessionId = AppDatabase.SESSION_LOCAL_VAULT,
                    text = sharedText,
                    sender = MessageSender.ME,
                    senderName = deviceName.value
                )
                _uiMessages.tryEmit("Text saved to Local Quick Vault")
            }
        }
    }

    fun openWifiSettings(): Intent = networkMonitor.openWifiSettingsIntent()
    fun openTetheringSettings(): Intent = networkMonitor.openTetheringSettingsIntent()

    override fun onCleared() {
        super.onCleared()
        nsdManager.stopDiscovery()
    }
}
