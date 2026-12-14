package com.example.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

object MessageType {
    const val TEXT = "TEXT"
    const val IMAGE = "IMAGE"
    const val FILE = "FILE"
    const val APK = "APK"
}

object MessageSender {
    const val ME = "ME"
    const val PEER = "PEER"
    const val SYSTEM = "SYSTEM"
}

object MessageStatus {
    const val SENDING = "SENDING"
    const val SENT = "SENT"
    const val DELIVERED = "DELIVERED"
    const val FAILED = "FAILED"
}

object TransportMode {
    const val WIFI = "WIFI"
    const val HOTSPOT = "HOTSPOT"
    const val USB = "USB"
    const val LOCAL = "LOCAL"
    const val PEER = "PEER"
}

@Entity(tableName = "chat_sessions")
data class ChatSessionEntity(
    @PrimaryKey val id: String,
    val title: String,
    val subtitle: String,
    val transportMode: String = TransportMode.WIFI,
    val peerHost: String? = null,
    val peerPort: Int? = null,
    val lastMessagePreview: String = "",
    val lastMessageType: String = MessageType.TEXT,
    val lastTimestamp: Long = System.currentTimeMillis(),
    val unreadCount: Int = 0,
    val isPinned: Boolean = false
)

@Entity(
    tableName = "chat_messages",
    indices = [Index(value = ["sessionId", "timestamp"])]
)
data class ChatMessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: String,
    val sender: String,
    val senderName: String,
    val type: String,
    val textContent: String = "",
    val fileName: String? = null,
    val fileSizeBytes: Long = 0L,
    val mimeType: String? = null,
    val localFilePath: String? = null,
    val transferSpeedBytesPerSec: Long = 0L,
    val status: String = MessageStatus.SENT,
    val timestamp: Long = System.currentTimeMillis()
)
