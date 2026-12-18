package com.example.cloud

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import androidx.core.app.RemoteInput
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.cloud.CloudCall
import com.example.data.cloud.CloudMessage
import com.example.data.cloud.CloudMsgType

object CloudNotificationHelper {
    const val LISTENER_CHANNEL_ID = "mirsal_cloud_listener"
    const val LISTENER_NOTIFICATION_ID = 5001

    private const val MSG_CHANNEL_PREFIX = "mirsal_msg_"
    private const val CALL_CHANNEL_PREFIX = "mirsal_call_"

    const val KEY_TEXT_REPLY = "key_text_reply"
    const val EXTRA_OPEN_CHAT_ID = "extra_open_chat_id"
    const val EXTRA_OPEN_CALL_ID = "extra_open_call_id"

    fun hasNotificationPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun ensureListenerChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            LISTENER_CHANNEL_ID,
            context.getString(R.string.cloud_listener_channel_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = context.getString(R.string.cloud_listener_channel_desc)
            setShowBadge(false)
        }
        nm.createNotificationChannel(channel)
    }

    fun buildListenerServiceNotification(context: Context): Notification {
        ensureListenerChannel(context)
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingOpen = PendingIntent.getActivity(
            context,
            510,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(context, LISTENER_CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(context.getString(R.string.cloud_listener_notif_title))
            .setContentText(context.getString(R.string.cloud_listener_notif_desc))
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(pendingOpen)
            .build()
    }

    fun showIncomingMessageNotification(
        context: Context,
        message: CloudMessage,
        chatTitle: String,
        soundUriString: String?,
        vibrationEnabled: Boolean,
        headsUpEnabled: Boolean,
        repliedSummaryText: String? = null
    ) {
        if (!hasNotificationPermission(context)) return

        val channelId = ensureMessageChannel(
            context = context,
            soundUriString = soundUriString,
            vibrationEnabled = vibrationEnabled,
            headsUpEnabled = headsUpEnabled
        )

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_CHAT_ID, message.chatId)
        }
        val openPending = PendingIntent.getActivity(
            context,
            chatNotifId(message.chatId),
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val remoteInput = RemoteInput.Builder(KEY_TEXT_REPLY)
            .setLabel(context.getString(R.string.notif_reply_hint))
            .build()

        val replyIntent = Intent(context, NotificationReplyReceiver::class.java).apply {
            action = NotificationReplyReceiver.ACTION_REPLY
            putExtra(NotificationReplyReceiver.EXTRA_CHAT_ID, message.chatId)
            putExtra(NotificationReplyReceiver.EXTRA_CHAT_TITLE, chatTitle)
            putExtra(NotificationReplyReceiver.EXTRA_SENDER_DEVICE, message.senderDevice)
            putExtra(NotificationReplyReceiver.EXTRA_ORIGINAL_TEXT, formatBodyText(message))
        }
        val replyPendingFlags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        val replyPending = PendingIntent.getBroadcast(
            context,
            chatNotifId(message.chatId) + 1,
            replyIntent,
            replyPendingFlags
        )

        val replyAction = NotificationCompat.Action.Builder(
            R.mipmap.ic_launcher,
            context.getString(R.string.notif_action_reply),
            replyPending
        )
            .addRemoteInput(remoteInput)
            .setAllowGeneratedReplies(true)
            .build()

        val markReadIntent = Intent(context, NotificationReplyReceiver::class.java).apply {
            action = NotificationReplyReceiver.ACTION_MARK_READ
            putExtra(NotificationReplyReceiver.EXTRA_CHAT_ID, message.chatId)
        }
        val markReadPending = PendingIntent.getBroadcast(
            context,
            chatNotifId(message.chatId) + 2,
            markReadIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val markReadAction = NotificationCompat.Action.Builder(
            0,
            context.getString(R.string.notif_action_mark_read),
            markReadPending
        ).build()

        val senderPerson = Person.Builder()
            .setName("${message.senderDevice.ifBlank { "Other Device" }} • $chatTitle")
            .build()
        val mePerson = Person.Builder()
            .setName("You")
            .build()

        val style = NotificationCompat.MessagingStyle(mePerson)
            .setConversationTitle(chatTitle)
            .addMessage(
                formatBodyText(message),
                message.createdAt?.toDate()?.time ?: System.currentTimeMillis(),
                senderPerson
            )

        if (!repliedSummaryText.isNullOrBlank()) {
            style.addMessage(repliedSummaryText, System.currentTimeMillis(), mePerson)
        }

        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setStyle(style)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setPriority(if (headsUpEnabled) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setOnlyAlertOnce(repliedSummaryText != null)
            .setContentIntent(openPending)
            .addAction(replyAction)
            .addAction(markReadAction)

        if (!vibrationEnabled) {
            builder.setVibrate(longArrayOf(0L))
        }

        runCatching {
            NotificationManagerCompat.from(context).notify(chatNotifId(message.chatId), builder.build())
        }
    }

    fun showIncomingRingNotification(
        context: Context,
        call: CloudCall,
        vibrationEnabled: Boolean
    ) {
        if (!hasNotificationPermission(context)) return

        val channelId = ensureCallChannel(context, vibrationEnabled)
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_CALL_ID, call.id)
            putExtra(EXTRA_OPEN_CHAT_ID, call.chatId)
        }
        val openPending = PendingIntent.getActivity(
            context,
            callNotifId(call.id),
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val ackIntent = Intent(context, NotificationReplyReceiver::class.java).apply {
            action = NotificationReplyReceiver.ACTION_CALL_ACK
            putExtra(NotificationReplyReceiver.EXTRA_CALL_ID, call.id)
        }
        val ackPending = PendingIntent.getBroadcast(
            context,
            callNotifId(call.id) + 1,
            ackIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val declineIntent = Intent(context, NotificationReplyReceiver::class.java).apply {
            action = NotificationReplyReceiver.ACTION_CALL_DECLINE
            putExtra(NotificationReplyReceiver.EXTRA_CALL_ID, call.id)
        }
        val declinePending = PendingIntent.getBroadcast(
            context,
            callNotifId(call.id) + 2,
            declineIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = call.chatTitle.ifBlank { "Fast Ring Alert" }
        val caller = call.callerDevice.ifBlank { "Your other device" }

        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Incoming Ring • $title")
            .setContentText("Ringing from $caller")
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setOngoing(true)
            .setAutoCancel(false)
            .setSilent(true) // RingtonePlayer handles continuous custom looping ringtone + vibration
            .setContentIntent(openPending)
            .addAction(0, "Acknowledge", ackPending)
            .addAction(0, "Decline", declinePending)
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(callNotifId(call.id), notification)
        }
    }

    fun cancelChatNotification(context: Context, chatId: String) {
        NotificationManagerCompat.from(context).cancel(chatNotifId(chatId))
    }

    fun cancelCallNotification(context: Context, callId: String) {
        NotificationManagerCompat.from(context).cancel(callNotifId(callId))
    }

    fun chatNotifId(chatId: String): Int = 6000 + (chatId.hashCode() and 0x0FFF)

    fun callNotifId(callId: String): Int = 8000 + (callId.hashCode() and 0x0FFF)

    private fun ensureMessageChannel(
        context: Context,
        soundUriString: String?,
        vibrationEnabled: Boolean,
        headsUpEnabled: Boolean
    ): String {
        val soundKey = (soundUriString ?: "default").hashCode()
        val channelId = "$MSG_CHANNEL_PREFIX${soundKey}_${if (vibrationEnabled) 1 else 0}_${if (headsUpEnabled) 1 else 0}"
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return channelId

        val nm = context.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(channelId) == null) {
            // Remove older message channels so sound/vibration changes apply cleanly
            nm.notificationChannels
                .filter { it.id.startsWith(MSG_CHANNEL_PREFIX) && it.id != channelId }
                .forEach { nm.deleteNotificationChannel(it.id) }

            val importance = if (headsUpEnabled) {
                NotificationManager.IMPORTANCE_HIGH
            } else {
                NotificationManager.IMPORTANCE_DEFAULT
            }
            val channel = NotificationChannel(
                channelId,
                context.getString(R.string.cloud_msg_channel_name),
                importance
            ).apply {
                description = context.getString(R.string.cloud_msg_channel_desc)
                enableVibration(vibrationEnabled)
                val uri = RingtonePlayer.parseNotificationUri(soundUriString)
                setSound(
                    uri,
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
            }
            nm.createNotificationChannel(channel)
        }
        return channelId
    }

    private fun ensureCallChannel(context: Context, vibrationEnabled: Boolean): String {
        val channelId = "${CALL_CHANNEL_PREFIX}${if (vibrationEnabled) 1 else 0}"
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return channelId

        val nm = context.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(channelId) == null) {
            nm.notificationChannels
                .filter { it.id.startsWith(CALL_CHANNEL_PREFIX) && it.id != channelId }
                .forEach { nm.deleteNotificationChannel(it.id) }

            val channel = NotificationChannel(
                channelId,
                context.getString(R.string.cloud_call_channel_name),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = context.getString(R.string.cloud_call_channel_desc)
                enableVibration(false) // RingtonePlayer drives ringtone + vibration waveform
                setSound(null, null)
            }
            nm.createNotificationChannel(channel)
        }
        return channelId
    }

    private fun formatBodyText(msg: CloudMessage): String {
        val type = CloudMsgType.safeParse(msg.msgType)
        return when {
            msg.textContent.isNotBlank() -> msg.textContent
            type == CloudMsgType.IMAGE -> "Photo: ${msg.fileName ?: "image"}"
            type == CloudMsgType.FILE -> "File: ${msg.fileName ?: "attachment"}"
            else -> "New cloud message"
        }
    }
}
