package com.example.cloud

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.RemoteInput
import com.example.data.cloud.CloudCallStatus
import com.example.data.cloud.CloudMessage
import com.example.data.cloud.CloudMsgType
import com.example.data.cloud.CloudSyncRepository
import com.example.data.prefs.DevicePreferences
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class NotificationReplyReceiver : BroadcastReceiver() {

    companion object {
        const val ACTION_REPLY = "com.example.mirsal.ACTION_CLOUD_REPLY"
        const val ACTION_MARK_READ = "com.example.mirsal.ACTION_CLOUD_MARK_READ"
        const val ACTION_CALL_ACK = "com.example.mirsal.ACTION_CLOUD_CALL_ACK"
        const val ACTION_CALL_DECLINE = "com.example.mirsal.ACTION_CLOUD_CALL_DECLINE"

        const val EXTRA_CHAT_ID = "extra_chat_id"
        const val EXTRA_CHAT_TITLE = "extra_chat_title"
        const val EXTRA_SENDER_DEVICE = "extra_sender_device"
        const val EXTRA_ORIGINAL_TEXT = "extra_original_text"
        const val EXTRA_CALL_ID = "extra_call_id"
    }

    override fun onReceive(context: Context, intent: Intent) {
        val appContext = context.applicationContext
        val action = intent.action ?: return

        if (action == ACTION_CALL_ACK || action == ACTION_CALL_DECLINE) {
            RingtonePlayer.stopRinging()
            val callId = intent.getStringExtra(EXTRA_CALL_ID).orEmpty()
            if (callId.isNotBlank()) {
                CloudNotificationHelper.cancelCallNotification(appContext, callId)
            }
            val uid = Firebase.auth.currentUser?.uid ?: return
            if (callId.isBlank()) return
            val pending = goAsync()
            CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                try {
                    val prefs = DevicePreferences(appContext)
                    val deviceName = prefs.deviceName.first()
                    val repo = CloudSyncRepository(appContext)
                    val nextStatus = if (action == ACTION_CALL_ACK) {
                        CloudCallStatus.ACKNOWLEDGED
                    } else {
                        CloudCallStatus.DECLINED
                    }
                    repo.updateCloudCallStatus(uid, callId, nextStatus, deviceName)
                } finally {
                    pending.finish()
                }
            }
            return
        }

        if (action == ACTION_MARK_READ) {
            val chatId = intent.getStringExtra(EXTRA_CHAT_ID).orEmpty()
            if (chatId.isBlank()) return
            CloudNotificationHelper.cancelChatNotification(appContext, chatId)
            val uid = Firebase.auth.currentUser?.uid ?: return
            val pending = goAsync()
            CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                try {
                    val repo = CloudSyncRepository(appContext)
                    repo.updateChatMetadata(userId = uid, chatId = chatId, unreadCount = 0)
                } finally {
                    pending.finish()
                }
            }
            return
        }

        if (action == ACTION_REPLY) {
            val replyText = RemoteInput.getResultsFromIntent(intent)
                ?.getCharSequence(CloudNotificationHelper.KEY_TEXT_REPLY)
                ?.toString()
                ?.trim()
                .orEmpty()
            val chatId = intent.getStringExtra(EXTRA_CHAT_ID).orEmpty()
            if (replyText.isBlank() || chatId.isBlank()) return

            val chatTitle = intent.getStringExtra(EXTRA_CHAT_TITLE) ?: "Cloud Chat"
            val senderDevice = intent.getStringExtra(EXTRA_SENDER_DEVICE) ?: "Other Device"
            val originalText = intent.getStringExtra(EXTRA_ORIGINAL_TEXT).orEmpty()
            val uid = Firebase.auth.currentUser?.uid ?: return

            val pending = goAsync()
            CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                try {
                    val prefs = DevicePreferences(appContext)
                    val deviceName = prefs.deviceName.first()
                    val deviceId = prefs.getOrCreateDeviceId()
                    val soundUri = prefs.messageSoundUri.first()
                    val vibrate = prefs.vibrationEnabled.first()
                    val headsUp = prefs.headsUpEnabled.first()

                    val repo = CloudSyncRepository(appContext)
                    val res = repo.sendCloudText(
                        userId = uid,
                        chatId = chatId,
                        senderDevice = deviceName,
                        senderDeviceId = deviceId,
                        text = replyText
                    )
                    if (res.isSuccess) {
                        repo.updateChatMetadata(userId = uid, chatId = chatId, unreadCount = 0)
                        CloudNotificationHelper.showIncomingMessageNotification(
                            context = appContext,
                            message = CloudMessage(
                                chatId = chatId,
                                senderDevice = senderDevice,
                                msgType = CloudMsgType.TEXT.name,
                                textContent = originalText
                            ),
                            chatTitle = chatTitle,
                            soundUriString = soundUri,
                            vibrationEnabled = vibrate,
                            headsUpEnabled = headsUp,
                            repliedSummaryText = replyText
                        )
                    }
                } finally {
                    pending.finish()
                }
            }
        }
    }
}
