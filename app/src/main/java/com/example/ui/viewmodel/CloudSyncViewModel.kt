package com.example.ui.viewmodel

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.cloud.CloudListenerService
import com.example.cloud.CloudNotificationHelper
import com.example.data.cloud.CloudCall
import com.example.data.cloud.CloudCallStatus
import com.example.data.cloud.CloudChat
import com.example.data.cloud.CloudDevice
import com.example.data.cloud.CloudMessage
import com.example.data.cloud.CloudSyncRepository
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface CloudUiState<out T> {
    data object Loading : CloudUiState<Nothing>
    data class Success<T>(val data: T) : CloudUiState<T>
    data class Error(val message: String) : CloudUiState<Nothing>
}

class CloudSyncViewModel(
    private val repository: CloudSyncRepository,
    val currentUserId: String,
    val deviceName: String,
    val deviceId: String
) : ViewModel() {

    companion object {
        private const val TAG = "CloudSyncVM"
        private const val STOP_TIMEOUT_MILLIS = 5000L
        private const val RING_EXPIRY_MS = 45_000L
    }

    val chatsState: StateFlow<CloudUiState<List<CloudChat>>> =
        repository.observeCloudChats(currentUserId)
            .map<List<CloudChat>, CloudUiState<List<CloudChat>>> { list ->
                val sorted = list.sortedWith(
                    compareByDescending<CloudChat> { it.pinned }
                        .thenByDescending { it.updatedAt?.toDate()?.time ?: 0L }
                )
                CloudUiState.Success(sorted)
            }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "Error observing cloud chats", rootError)
                emit(CloudUiState.Error(rootError.localizedMessage ?: "Failed to load cloud chats"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = CloudUiState.Loading
            )

    val messagesState: StateFlow<CloudUiState<List<CloudMessage>>> =
        repository.observeCloudMessages(currentUserId)
            .map<List<CloudMessage>, CloudUiState<List<CloudMessage>>> { CloudUiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "Error observing cloud messages", rootError)
                emit(CloudUiState.Error(rootError.localizedMessage ?: "Failed to load cloud messages"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = CloudUiState.Loading
            )

    val callsState: StateFlow<List<CloudCall>> =
        repository.observeCloudCalls(currentUserId)
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                Log.w(TAG, "Error observing cloud calls", firestoreError ?: error)
                emit(emptyList())
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = emptyList()
            )

    val devicesState: StateFlow<List<CloudDevice>> =
        repository.observeCloudDevices(currentUserId)
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                Log.w(TAG, "Error observing cloud devices", firestoreError ?: error)
                emit(emptyList())
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = emptyList()
            )

    val activeIncomingRing: StateFlow<CloudCall?> = callsState.map { calls ->
        val now = System.currentTimeMillis()
        calls.firstOrNull { call ->
            val createdMs = call.createdAt?.toDate()?.time ?: now
            call.status == CloudCallStatus.RINGING.name &&
                (call.callerDeviceId.isBlank() || call.callerDeviceId != deviceId) &&
                (now - createdMs) <= RING_EXPIRY_MS
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), null)

    val activeOutgoingRing: StateFlow<CloudCall?> = callsState.map { calls ->
        val now = System.currentTimeMillis()
        calls.firstOrNull { call ->
            val createdMs = call.createdAt?.toDate()?.time ?: now
            call.status == CloudCallStatus.RINGING.name &&
                call.callerDeviceId == deviceId &&
                (now - createdMs) <= RING_EXPIRY_MS
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), null)

    private val _isSending = MutableStateFlow(false)
    val isSending: StateFlow<Boolean> = _isSending.asStateFlow()

    private val _replyingTo = MutableStateFlow<CloudMessage?>(null)
    val replyingTo: StateFlow<CloudMessage?> = _replyingTo.asStateFlow()

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val events: SharedFlow<String> = _events.asSharedFlow()

    private var outgoingTimeoutJob: Job? = null

    init {
        viewModelScope.launch {
            repository.registerDevice(currentUserId, deviceId, deviceName)
            repository.ensureDefaultCloudChats(currentUserId, deviceName)
        }
    }

    fun setActiveChat(context: Context, chatId: String?) {
        CloudListenerService.activeChatId = chatId
        if (!chatId.isNullOrBlank()) {
            CloudNotificationHelper.cancelChatNotification(context.applicationContext, chatId)
            viewModelScope.launch {
                repository.updateChatMetadata(currentUserId, chatId, unreadCount = 0)
            }
        }
    }

    fun setReplyingTo(message: CloudMessage?) {
        _replyingTo.value = message
    }

    fun createChat(title: String, subtitle: String, onCreated: (String) -> Unit = {}) {
        viewModelScope.launch {
            repository.createCloudChat(currentUserId, title, subtitle, deviceName)
                .onSuccess { chatId -> onCreated(chatId) }
                .onFailure { err -> _events.tryEmit(err.localizedMessage ?: "Failed to create chat") }
        }
    }

    fun renameChat(chatId: String, newTitle: String) {
        viewModelScope.launch {
            repository.updateChatMetadata(currentUserId, chatId, title = newTitle)
                .onSuccess { _events.tryEmit("Chat renamed") }
                .onFailure { err -> _events.tryEmit(err.localizedMessage ?: "Failed to rename chat") }
        }
    }

    fun togglePin(chat: CloudChat) {
        viewModelScope.launch {
            val next = !chat.pinned
            repository.updateChatMetadata(currentUserId, chat.id, pinned = next)
                .onSuccess { _events.tryEmit(if (next) "Chat pinned" else "Chat unpinned") }
                .onFailure { err -> _events.tryEmit(err.localizedMessage ?: "Failed to update pin") }
        }
    }

    fun toggleMute(chat: CloudChat) {
        viewModelScope.launch {
            val next = !chat.muted
            repository.updateChatMetadata(currentUserId, chat.id, muted = next)
                .onSuccess { _events.tryEmit(if (next) "Notifications muted for ${chat.title}" else "Notifications unmuted") }
                .onFailure { err -> _events.tryEmit(err.localizedMessage ?: "Failed to update mute") }
        }
    }

    fun clearChat(chatId: String) {
        viewModelScope.launch {
            repository.clearChatMessages(currentUserId, chatId)
                .onSuccess { _events.tryEmit("Chat cleared") }
                .onFailure { err -> _events.tryEmit(err.localizedMessage ?: "Failed to clear chat") }
        }
    }

    fun deleteChat(chatId: String, onDeleted: () -> Unit = {}) {
        viewModelScope.launch {
            repository.deleteCloudChat(currentUserId, chatId)
                .onSuccess {
                    _events.tryEmit("Chat deleted")
                    onDeleted()
                }
                .onFailure { err -> _events.tryEmit(err.localizedMessage ?: "Failed to delete chat") }
        }
    }

    fun sendText(chatId: String, text: String, autoSplit: Boolean = true) {
        if (text.isBlank()) return
        val reply = _replyingTo.value
        _replyingTo.value = null
        viewModelScope.launch {
            _isSending.value = true
            repository.sendCloudText(
                userId = currentUserId,
                chatId = chatId,
                senderDevice = deviceName,
                senderDeviceId = deviceId,
                text = text,
                replyTo = reply,
                autoSplit = autoSplit
            ).onSuccess { partCount ->
                if (partCount > 1) {
                    _events.tryEmit("Long message split and sent in $partCount parts")
                }
            }.onFailure { err ->
                _events.tryEmit(err.localizedMessage ?: "Failed to send message")
            }
            _isSending.value = false
        }
    }

    fun sendAttachment(context: Context, chatId: String, uri: Uri, caption: String = "") {
        val reply = _replyingTo.value
        _replyingTo.value = null
        viewModelScope.launch {
            _isSending.value = true
            repository.sendCloudAttachment(
                context = context.applicationContext,
                userId = currentUserId,
                chatId = chatId,
                senderDevice = deviceName,
                senderDeviceId = deviceId,
                uri = uri,
                caption = caption,
                replyTo = reply
            )
                .onSuccess { _events.tryEmit("Attachment synced to cloud") }
                .onFailure { err -> _events.tryEmit(err.localizedMessage ?: "Failed to upload attachment") }
            _isSending.value = false
        }
    }

    fun sendTextAsFile(
        chatId: String,
        text: String,
        fileName: String,
        mimeType: String = "text/plain"
    ) {
        if (text.isBlank()) return
        val reply = _replyingTo.value
        _replyingTo.value = null
        viewModelScope.launch {
            _isSending.value = true
            repository.sendCloudTextAsFile(
                userId = currentUserId,
                chatId = chatId,
                senderDevice = deviceName,
                senderDeviceId = deviceId,
                text = text,
                fileName = fileName,
                mimeType = mimeType,
                replyTo = reply
            )
                .onSuccess { _events.tryEmit("Sent as file: $fileName") }
                .onFailure { err -> _events.tryEmit(err.localizedMessage ?: "Failed to send text as file") }
            _isSending.value = false
        }
    }

    fun editMessage(message: CloudMessage, newText: String, isLatestInChat: Boolean) {
        val clean = newText.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            repository.editCloudMessage(
                userId = currentUserId,
                messageId = message.id,
                chatId = message.chatId.ifBlank { CloudSyncRepository.CHAT_GENERAL },
                newText = clean,
                isLatestInChat = isLatestInChat
            )
                .onSuccess { _events.tryEmit("Message updated") }
                .onFailure { err -> _events.tryEmit(err.localizedMessage ?: "Failed to edit message") }
        }
    }

    fun forwardMessages(targetChatId: String, sources: List<CloudMessage>) {
        if (sources.isEmpty()) return
        viewModelScope.launch {
            _isSending.value = true
            repository.forwardCloudMessages(
                userId = currentUserId,
                targetChatId = targetChatId,
                senderDevice = deviceName,
                senderDeviceId = deviceId,
                sources = sources
            )
                .onSuccess { count ->
                    val label = if (count == 1) "Message forwarded" else "$count messages forwarded"
                    _events.tryEmit(label)
                }
                .onFailure { err -> _events.tryEmit(err.localizedMessage ?: "Failed to forward") }
            _isSending.value = false
        }
    }

    fun deleteMessages(messageIds: List<String>) {
        if (messageIds.isEmpty()) return
        viewModelScope.launch {
            repository.deleteCloudMessages(currentUserId, messageIds)
                .onSuccess {
                    if (messageIds.size > 1) {
                        _events.tryEmit("${messageIds.size} messages deleted")
                    }
                }
                .onFailure { err -> _events.tryEmit(err.localizedMessage ?: "Failed to delete message(s)") }
        }
    }

    fun saveAttachmentToDownloads(context: Context, message: CloudMessage) {
        viewModelScope.launch {
            repository.saveCloudAttachmentToDownloads(context.applicationContext, message)
                .onSuccess { path -> _events.tryEmit("Saved to $path") }
                .onFailure { err -> _events.tryEmit(err.localizedMessage ?: "Failed to save file") }
        }
    }

    fun startRing(chatId: String, chatTitle: String) {
        viewModelScope.launch {
            repository.startCloudRing(
                userId = currentUserId,
                chatId = chatId,
                chatTitle = chatTitle,
                callerDevice = deviceName,
                callerDeviceId = deviceId
            ).onSuccess { callId ->
                outgoingTimeoutJob?.cancel()
                outgoingTimeoutJob = viewModelScope.launch {
                    delay(30_000L)
                    val stillRinging = callsState.value.any {
                        it.id == callId && it.status == CloudCallStatus.RINGING.name
                    }
                    if (stillRinging) {
                        repository.updateCloudCallStatus(
                            currentUserId,
                            callId,
                            CloudCallStatus.MISSED,
                            null
                        )
                    }
                }
            }.onFailure { err ->
                _events.tryEmit(err.localizedMessage ?: "Unable to send ring alert")
            }
        }
    }

    fun acknowledgeRing(context: Context, call: CloudCall) {
        CloudNotificationHelper.cancelCallNotification(context.applicationContext, call.id)
        viewModelScope.launch {
            repository.updateCloudCallStatus(
                currentUserId,
                call.id,
                CloudCallStatus.ACKNOWLEDGED,
                deviceName
            ).onSuccess {
                _events.tryEmit("Ring acknowledged")
            }
        }
    }

    fun declineRing(context: Context, call: CloudCall) {
        CloudNotificationHelper.cancelCallNotification(context.applicationContext, call.id)
        viewModelScope.launch {
            repository.updateCloudCallStatus(
                currentUserId,
                call.id,
                CloudCallStatus.DECLINED,
                deviceName
            )
        }
    }

    fun endOutgoingRing(call: CloudCall) {
        outgoingTimeoutJob?.cancel()
        viewModelScope.launch {
            repository.updateCloudCallStatus(
                currentUserId,
                call.id,
                CloudCallStatus.ENDED,
                null
            )
        }
    }
}
