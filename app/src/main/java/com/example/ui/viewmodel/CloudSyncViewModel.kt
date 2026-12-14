package com.example.ui.viewmodel

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.cloud.CloudDevice
import com.example.data.cloud.CloudMessage
import com.example.data.cloud.CloudSyncRepository
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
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
    private val currentUserId: String,
    private val deviceName: String
) : ViewModel() {

    companion object {
        private const val TAG = "CloudSyncVM"
        private const val STOP_TIMEOUT_MILLIS = 5000L
    }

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
                emit(CloudUiState.Error(rootError.localizedMessage ?: "تعذر تحميل رسائل السحابة"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = CloudUiState.Loading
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

    private val _isSending = MutableStateFlow(false)
    val isSending: StateFlow<Boolean> = _isSending.asStateFlow()

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val events: SharedFlow<String> = _events.asSharedFlow()

    init {
        viewModelScope.launch {
            repository.registerDevice(currentUserId, deviceName)
        }
    }

    fun sendText(text: String) {
        if (text.isBlank()) return
        viewModelScope.launch {
            _isSending.value = true
            repository.sendCloudText(currentUserId, deviceName, text)
                .onFailure { err ->
                    _events.tryEmit(err.localizedMessage ?: "تعذر إرسال الرسالة السحابية")
                }
            _isSending.value = false
        }
    }

    fun sendAttachment(context: Context, uri: Uri) {
        viewModelScope.launch {
            _isSending.value = true
            repository.sendCloudAttachment(context.applicationContext, currentUserId, deviceName, uri)
                .onSuccess {
                    _events.tryEmit("تمت مزامنة المرفق عبر السحابة")
                }
                .onFailure { err ->
                    _events.tryEmit(err.localizedMessage ?: "تعذر رفع المرفق السحابي")
                }
            _isSending.value = false
        }
    }

    fun deleteMessage(messageId: String) {
        viewModelScope.launch {
            repository.deleteCloudMessage(currentUserId, messageId)
                .onFailure { err ->
                    _events.tryEmit(err.localizedMessage ?: "تعذر حذف الرسالة")
                }
        }
    }

    fun saveAttachmentToDownloads(context: Context, message: CloudMessage) {
        viewModelScope.launch {
            repository.saveCloudAttachmentToDownloads(context.applicationContext, message)
                .onSuccess { path -> _events.tryEmit("تم الحفظ في $path") }
                .onFailure { err -> _events.tryEmit(err.localizedMessage ?: "تعذر حفظ الملف") }
        }
    }
}
