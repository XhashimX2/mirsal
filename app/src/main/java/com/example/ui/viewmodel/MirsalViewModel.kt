package com.example.ui.viewmodel

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.MirsalApp
import com.example.apk.ApkInfo
import com.example.data.db.AppDatabase
import com.example.data.db.ChatMessageEntity
import com.example.data.db.ChatSessionEntity
import com.example.data.db.MessageSender
import com.example.data.db.TransportMode
import com.example.data.prefs.DevicePreferences
import com.example.data.repo.ChatRepository
import com.example.network.DiscoveredPeer
import com.example.network.LocalServerService
import com.example.network.LocalServerState
import com.example.network.NetworkSnapshot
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
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)
    val themeMode: StateFlow<ThemeMode> = preferences.themeMode
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ThemeMode.SYSTEM)

    val apkInfo: ApkInfo = apkExporter.getApkInfo()

    private val _uiMessages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val uiMessages: SharedFlow<String> = _uiMessages.asSharedFlow()

    init {
        viewModelScope.launch {
            val auto = preferences.autoStartServer.first()
            val port = preferences.serverPort.first()
            val name = preferences.deviceName.first()
            if (auto && !httpServer.state.value.isRunning) {
                startServerInternal(port, name)
            }
            nsdManager.startDiscovery()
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
        }
    }

    private fun startServerInternal(port: Int, name: String) {
        networkMonitor.refresh()
        runCatching {
            LocalServerService.start(app, port, name)
        }.onFailure {
            // Fallback in-process start if background service start restriction applies
            httpServer.start(port, name)
            nsdManager.registerService(name, port)
        }
    }

    fun stopServer() {
        runCatching { LocalServerService.stop(app) }
        httpServer.stop()
        nsdManager.unregisterService()
    }

    fun refreshNetworkAndScan() {
        networkMonitor.refresh()
        nsdManager.startDiscovery()
        _uiMessages.tryEmit("تم تحديث واجهات الشبكة والبحث عن الأجهزة القريبة")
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
                    _uiMessages.tryEmit("تم الحفظ محلياً، تعذر الوصول إلى الجهاز الآخر")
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
                        _uiMessages.tryEmit("تم حفظ الملف، تعذر إرساله للجهاز الآخر")
                    }
                }
            }.onFailure { err ->
                _uiMessages.tryEmit(err.message ?: "تعذر إرفاق الملف")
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
                _uiMessages.tryEmit("تم تجهيز نسخة التطبيق APK في المحادثة")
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
                _uiMessages.tryEmit("تعذر تجهيز ملف APK")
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

    fun deleteMessage(message: ChatMessageEntity) {
        viewModelScope.launch {
            repository.deleteMessage(message)
        }
    }

    fun clearSessionHistory(sessionId: String) {
        viewModelScope.launch {
            repository.clearSessionHistory(sessionId)
            _uiMessages.tryEmit("تم مسح سجل المحادثة")
        }
    }

    fun saveToDownloads(message: ChatMessageEntity) {
        viewModelScope.launch {
            repository.saveFileToPublicDownloads(message)
                .onSuccess { path -> _uiMessages.tryEmit("تم الحفظ في $path") }
                .onFailure { err -> _uiMessages.tryEmit(err.message ?: "فشل حفظ الملف") }
        }
    }

    fun exportApkToUri(uri: Uri) {
        viewModelScope.launch {
            apkExporter.exportApkToUri(uri)
                .onSuccess { bytes ->
                    _uiMessages.tryEmit("تم تصدير التطبيق بنجاح (${ChatRepository.formatFileSize(bytes)})")
                }
                .onFailure { err ->
                    _uiMessages.tryEmit(err.message ?: "فشل تصدير ملف APK")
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
                    _uiMessages.tryEmit(err.message ?: "تعذر تجهيز ملف APK للمشاركة")
                }
        }
    }

    fun exportVpnBypassScriptToUri(uri: android.net.Uri, isWindows: Boolean) {
        viewModelScope.launch {
            val port = httpServer.state.value.port
            val content = if (isWindows) {
                com.example.network.VpnBypassScriptGenerator.generateWindowsBatch(port)
            } else {
                com.example.network.VpnBypassScriptGenerator.generateUnixShell(port)
            }
            com.example.network.VpnBypassScriptGenerator.saveScriptToUri(app, uri, content)
                .onSuccess {
                    val name = if (isWindows) "Mirsal-VPN-Bypass.bat" else "Mirsal-VPN-Bypass.sh"
                    _uiMessages.tryEmit("تم حفظ أداة تخطي VPN ($name)")
                }
                .onFailure { err ->
                    _uiMessages.tryEmit(err.message ?: "تعذر حفظ الملف")
                }
        }
    }

    fun shareVpnBypassScript(isWindows: Boolean, onIntentReady: (Intent) -> Unit) {
        viewModelScope.launch {
            val port = httpServer.state.value.port
            val fileName = if (isWindows) {
                com.example.network.VpnBypassScriptGenerator.windowsBatchFilename()
            } else {
                com.example.network.VpnBypassScriptGenerator.unixShellFilename()
            }
            val content = if (isWindows) {
                com.example.network.VpnBypassScriptGenerator.generateWindowsBatch(port)
            } else {
                com.example.network.VpnBypassScriptGenerator.generateUnixShell(port)
            }
            com.example.network.VpnBypassScriptGenerator.buildShareScriptIntent(app, fileName, content)
                .onSuccess(onIntentReady)
                .onFailure { err ->
                    _uiMessages.tryEmit(err.message ?: "تعذر تجهيز ملف التشغيل")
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
            _uiMessages.tryEmit("تم تحديث اسم الجهاز")
        }
    }

    fun updateServerPort(port: Int) {
        viewModelScope.launch {
            preferences.setServerPort(port)
            if (httpServer.state.value.isRunning) {
                startServerInternal(port.coerceIn(1024, 65535), deviceName.value)
            }
            _uiMessages.tryEmit("تم تحديث المنفذ إلى $port")
        }
    }

    fun updateThemeMode(mode: ThemeMode) {
        viewModelScope.launch { preferences.setThemeMode(mode) }
    }

    fun updateAutoStart(enabled: Boolean) {
        viewModelScope.launch { preferences.setAutoStartServer(enabled) }
    }

    fun handleIncomingSharedUri(uri: Uri?, sharedText: String?) {
        viewModelScope.launch {
            if (uri != null) {
                repository.saveIncomingOrOutgoingUri(
                    sessionId = AppDatabase.SESSION_PC_PORTAL,
                    uri = uri,
                    sender = MessageSender.ME,
                    senderName = deviceName.value,
                    caption = sharedText.orEmpty()
                )
                _uiMessages.tryEmit("تمت إضافة الملف إلى بوابة الكمبيوتر")
            } else if (!sharedText.isNullOrBlank()) {
                repository.sendTextMessage(
                    sessionId = AppDatabase.SESSION_PC_PORTAL,
                    text = sharedText,
                    sender = MessageSender.ME,
                    senderName = deviceName.value
                )
                _uiMessages.tryEmit("تم حفظ النص في بوابة الكمبيوتر")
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
