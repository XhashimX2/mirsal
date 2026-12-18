package com.example.cloud

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import com.example.data.cloud.CloudCall
import com.example.data.cloud.CloudCallStatus
import com.example.data.cloud.CloudChat
import com.example.data.cloud.CloudMessage
import com.example.data.cloud.CloudSyncRepository
import com.example.data.prefs.DevicePreferences
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class CloudListenerService : Service() {

    companion object {
        private const val TAG = "CloudListenerService"
        const val ACTION_START = "com.example.mirsal.START_CLOUD_LISTENER"
        const val ACTION_STOP = "com.example.mirsal.STOP_CLOUD_LISTENER"

        @Volatile
        var isRunning: Boolean = false
            private set

        @Volatile
        var activeChatId: String? = null

        @Volatile
        var isAppInForeground: Boolean = false

        fun start(context: Context) {
            val intent = Intent(context, CloudListenerService::class.java).apply {
                action = ACTION_START
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, CloudListenerService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var monitorJob: Job? = null

    private val seenMessageIds = mutableSetOf<String>()
    private var messagesPrimed = false

    private val seenCallIds = mutableSetOf<String>()
    private var callsPrimed = false
    private var activeCallId: String? = null

    private var cachedChats: Map<String, CloudChat> = emptyMap()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopServiceCleanly()
            return START_NOT_STICKY
        }

        val uid = Firebase.auth.currentUser?.uid
        if (uid.isNullOrBlank()) {
            stopServiceCleanly()
            return START_NOT_STICKY
        }

        val notif = CloudNotificationHelper.buildListenerServiceNotification(this)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                CloudNotificationHelper.LISTENER_NOTIFICATION_ID,
                notif,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            startForeground(CloudNotificationHelper.LISTENER_NOTIFICATION_ID, notif)
        }

        isRunning = true
        startMonitoring(uid)
        return START_STICKY
    }

    private fun startMonitoring(uid: String) {
        monitorJob?.cancel()
        messagesPrimed = false
        callsPrimed = false
        seenMessageIds.clear()
        seenCallIds.clear()

        monitorJob = serviceScope.launch {
            val prefs = DevicePreferences(applicationContext)
            val repo = CloudSyncRepository(applicationContext)
            val myDeviceId = prefs.getOrCreateDeviceId()

            launch {
                repo.observeCloudChats(uid)
                    .catch { e -> Log.w(TAG, "Chats listener error", e) }
                    .collect { list ->
                        cachedChats = list.associateBy { it.id }
                    }
            }

            launch {
                combine(
                    repo.observeCloudMessages(uid).catch { emit(emptyList()) },
                    prefs.notificationsEnabled,
                    prefs.messageSoundUri,
                    prefs.vibrationEnabled,
                    prefs.headsUpEnabled
                ) { messages, enabled, soundUri, vibrate, headsUp ->
                    NotificationTick(messages, enabled, soundUri, vibrate, headsUp)
                }.collect { tick ->
                    handleMessageSnapshot(tick, myDeviceId)
                }
            }

            launch {
                combine(
                    repo.observeCloudCalls(uid).catch { emit(emptyList()) },
                    prefs.callRingtoneUri,
                    prefs.vibrationEnabled
                ) { calls, ringUri, vibrate ->
                    Triple(calls, ringUri, vibrate)
                }.collect { (calls, ringUri, vibrate) ->
                    handleCallsSnapshot(calls, ringUri, vibrate, myDeviceId)
                }
            }
        }
    }

    private fun handleMessageSnapshot(tick: NotificationTick, myDeviceId: String) {
        val list = tick.messages
        if (!messagesPrimed) {
            list.forEach { if (it.id.isNotBlank()) seenMessageIds.add(it.id) }
            messagesPrimed = true
            return
        }

        val newMessages = list.filter { it.id.isNotBlank() && seenMessageIds.add(it.id) }
        if (!tick.enabled) return

        for (msg in newMessages) {
            // Skip messages sent by this device
            if (msg.senderDeviceId.isNotBlank() && msg.senderDeviceId == myDeviceId) continue

            // Skip notification if user is actively looking at that exact chat on screen
            if (isAppInForeground && activeChatId == msg.chatId) continue

            val chat = cachedChats[msg.chatId]
            if (chat?.muted == true) continue

            val chatTitle = chat?.title?.takeIf { it.isNotBlank() } ?: "Cloud Chat"
            CloudNotificationHelper.showIncomingMessageNotification(
                context = applicationContext,
                message = msg,
                chatTitle = chatTitle,
                soundUriString = tick.soundUri,
                vibrationEnabled = tick.vibration,
                headsUpEnabled = tick.headsUp
            )
        }
    }

    private fun handleCallsSnapshot(
        calls: List<CloudCall>,
        ringUri: String?,
        vibrate: Boolean,
        myDeviceId: String
    ) {
        val now = System.currentTimeMillis()
        if (!callsPrimed) {
            calls.forEach { call ->
                val ageMs = now - (call.createdAt?.toDate()?.time ?: now)
                if (call.id.isNotBlank() &&
                    (call.status != CloudCallStatus.RINGING.name || ageMs > 45_000L)
                ) {
                    seenCallIds.add(call.id)
                }
            }
            callsPrimed = true
        }

        // Stop ringing if the currently tracked incoming call is no longer RINGING
        activeCallId?.let { currentId ->
            val current = calls.firstOrNull { it.id == currentId }
            if (current == null || current.status != CloudCallStatus.RINGING.name) {
                RingtonePlayer.stopRinging()
                CloudNotificationHelper.cancelCallNotification(applicationContext, currentId)
                activeCallId = null
            }
        }

        val incomingRings = calls.filter { call ->
            call.id.isNotBlank() &&
                call.status == CloudCallStatus.RINGING.name &&
                (call.callerDeviceId.isBlank() || call.callerDeviceId != myDeviceId)
        }

        for (ring in incomingRings) {
            val ageMs = now - (ring.createdAt?.toDate()?.time ?: now)
            if (ageMs > 45_000L) {
                seenCallIds.add(ring.id)
                continue
            }
            if (seenCallIds.add(ring.id)) {
                activeCallId = ring.id
                // When app UI is not in foreground, service owns ringtone + call notification;
                // when app UI is in foreground, ViewModel displays the Incoming Ring overlay and plays ringtone.
                if (!isAppInForeground) {
                    RingtonePlayer.startRinging(applicationContext, ringUri, vibrate)
                }
                CloudNotificationHelper.showIncomingRingNotification(
                    context = applicationContext,
                    call = ring,
                    vibrationEnabled = vibrate
                )
            }
        }
    }

    private fun stopServiceCleanly() {
        isRunning = false
        monitorJob?.cancel()
        RingtonePlayer.stopRinging()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        isRunning = false
        monitorJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    private data class NotificationTick(
        val messages: List<CloudMessage>,
        val enabled: Boolean,
        val soundUri: String?,
        val vibration: Boolean,
        val headsUp: Boolean
    )
}
