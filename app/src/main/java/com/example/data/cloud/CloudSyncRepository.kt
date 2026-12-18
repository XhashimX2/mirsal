package com.example.data.cloud

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.Base64
import com.example.R
import com.example.data.repo.ChatRepository
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

data class CloudBackupSnapshot(
    val chats: List<CloudChat>,
    val messages: List<CloudMessage>,
    val calls: List<CloudCall>
)

class CloudSyncRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    companion object {
        const val CHAT_GENERAL = "general"
        const val CHAT_SAVED = "saved_notes"
        const val MAX_TEXT_LENGTH = 200_000 // Firestore 1 MiB safe chunk size when auto-split is enabled
        const val MAX_CLOUD_ATTACHMENT_BYTES = 500_000
        const val MAX_BASE64_LENGTH = 720_000

        /**
         * Splits long text cleanly at paragraph, line, or word boundaries so no chunk
         * exceeds [maxLen] characters (matching Firestore rules & Python desktop client).
         */
        fun splitMessageIntoChunks(text: String, maxLen: Int = MAX_TEXT_LENGTH): List<String> {
            val trimmed = text.trim()
            if (trimmed.isEmpty()) return emptyList()
            if (trimmed.length <= maxLen) return listOf(trimmed)

            val chunks = mutableListOf<String>()
            var remaining = trimmed
            val minPreferredSplit = (maxLen * 0.45).toInt().coerceAtLeast(1)

            while (remaining.length > maxLen) {
                val window = remaining.substring(0, maxLen)
                var splitIdx = window.lastIndexOf("\n\n")
                if (splitIdx < minPreferredSplit) {
                    splitIdx = window.lastIndexOf('\n')
                }
                if (splitIdx < minPreferredSplit) {
                    splitIdx = window.lastIndexOf(' ')
                }
                if (splitIdx < 1) {
                    splitIdx = maxLen
                }
                val part = remaining.substring(0, splitIdx).trimEnd()
                if (part.isNotEmpty()) {
                    chunks += part
                }
                remaining = remaining.substring(splitIdx).trimStart()
            }
            if (remaining.isNotEmpty()) {
                chunks += remaining
            }
            return chunks
        }
    }

    private fun requireUserId(): String {
        return auth.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("Please sign in with Google first")
    }

    private fun sanitizeId(raw: String): String {
        val clean = raw.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(120)
        return clean.ifBlank { "chat_${UUID.randomUUID().toString().replace("-", "").take(12)}" }
    }

    fun observeCloudChats(userId: String): Flow<List<CloudChat>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user changed" }
        val path = "users/$uid/cloud_chats"
        emitAll(
            db.collection("users").document(uid).collection("cloud_chats")
                .orderBy("updatedAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snap ->
                    snap.toObjects(
                        CloudChat::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeCloudMessages(userId: String): Flow<List<CloudMessage>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user changed" }
        val path = "users/$uid/cloud_messages"
        emitAll(
            db.collection("users").document(uid).collection("cloud_messages")
                .orderBy("createdAt", Query.Direction.ASCENDING)
                .snapshots()
                .map { snap ->
                    snap.toObjects(
                        CloudMessage::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeCloudCalls(userId: String): Flow<List<CloudCall>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user changed" }
        val path = "users/$uid/cloud_calls"
        emitAll(
            db.collection("users").document(uid).collection("cloud_calls")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snap ->
                    snap.toObjects(
                        CloudCall::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeCloudDevices(userId: String): Flow<List<CloudDevice>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user changed" }
        val path = "users/$uid/devices"
        emitAll(
            db.collection("users").document(uid).collection("devices")
                .snapshots()
                .map { snap ->
                    snap.toObjects(
                        CloudDevice::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun ensureDefaultCloudChats(userId: String, deviceName: String): Result<Unit> {
        val path = "users/$userId/cloud_chats"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch" }
            val chatsRef = db.collection("users").document(uid).collection("cloud_chats")
            val existing = chatsRef.limit(1).get().await()
            if (existing.isEmpty) {
                val cleanDevice = deviceName.trim().ifEmpty { "Android" }.take(60)
                val generalPayload = mapOf(
                    "userId" to uid,
                    "title" to "General Cloud",
                    "subtitle" to "Synced across all your devices",
                    "pinned" to true,
                    "muted" to false,
                    "archived" to false,
                    "lastMessagePreview" to "Tap to send messages, photos, or ring alerts",
                    "lastMessageType" to CloudMsgType.TEXT.name,
                    "lastSenderDevice" to cleanDevice,
                    "unreadCount" to 0,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                val savedPayload = mapOf(
                    "userId" to uid,
                    "title" to "Saved Notes & Files",
                    "subtitle" to "Personal cross-device vault",
                    "pinned" to false,
                    "muted" to true,
                    "archived" to false,
                    "lastMessagePreview" to "Keep links, notes, and quick attachments here",
                    "lastMessageType" to CloudMsgType.TEXT.name,
                    "lastSenderDevice" to cleanDevice,
                    "unreadCount" to 0,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                chatsRef.document(CHAT_GENERAL).set(generalPayload).await()
                chatsRef.document(CHAT_SAVED).set(savedPayload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun createCloudChat(
        userId: String,
        title: String,
        subtitle: String,
        creatorDevice: String
    ): Result<String> {
        val cleanTitle = title.trim().take(80)
        if (cleanTitle.isEmpty()) return Result.failure(IllegalArgumentException("Chat title is required"))
        val cleanSubtitle = subtitle.trim().take(140)
        val cleanDevice = creatorDevice.trim().ifEmpty { "Android" }.take(60)
        val chatId = "chat_" + UUID.randomUUID().toString().replace("-", "").take(16)
        val docPath = "users/$userId/cloud_chats/$chatId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch" }
            val payload = mapOf(
                "userId" to uid,
                "title" to cleanTitle,
                "subtitle" to cleanSubtitle,
                "pinned" to false,
                "muted" to false,
                "archived" to false,
                "lastMessagePreview" to "New cloud chat created",
                "lastMessageType" to CloudMsgType.TEXT.name,
                "lastSenderDevice" to cleanDevice,
                "unreadCount" to 0,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.collection("users").document(uid).collection("cloud_chats")
                .document(chatId).set(payload).await()
            Result.success(chatId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateChatMetadata(
        userId: String,
        chatId: String,
        title: String? = null,
        subtitle: String? = null,
        pinned: Boolean? = null,
        muted: Boolean? = null,
        archived: Boolean? = null,
        unreadCount: Int? = null
    ): Result<Unit> {
        val safeChatId = sanitizeId(chatId)
        val docPath = "users/$userId/cloud_chats/$safeChatId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch" }
            val updates = mutableMapOf<String, Any>("updatedAt" to FieldValue.serverTimestamp())
            title?.let { updates["title"] = it.trim().ifEmpty { "Cloud Chat" }.take(80) }
            subtitle?.let { updates["subtitle"] = it.trim().take(140) }
            pinned?.let { updates["pinned"] = it }
            muted?.let { updates["muted"] = it }
            archived?.let { updates["archived"] = it }
            unreadCount?.let { updates["unreadCount"] = it.coerceIn(0, 100000) }
            db.collection("users").document(uid).collection("cloud_chats")
                .document(safeChatId).update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun clearChatMessages(userId: String, chatId: String): Result<Unit> {
        val safeChatId = sanitizeId(chatId)
        val path = "users/$userId/cloud_messages"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch" }
            val msgsRef = db.collection("users").document(uid).collection("cloud_messages")
            val snap = msgsRef.whereEqualTo("chatId", safeChatId).get().await()
            val docs = snap.documents
            for (chunk in docs.chunked(400)) {
                val batch = db.batch()
                chunk.forEach { batch.delete(it.reference) }
                batch.commit().await()
            }
            val chatRef = db.collection("users").document(uid).collection("cloud_chats").document(safeChatId)
            val chatDoc = chatRef.get().await()
            if (chatDoc.exists()) {
                chatRef.update(
                    mapOf(
                        "lastMessagePreview" to "Chat cleared",
                        "lastMessageType" to CloudMsgType.TEXT.name,
                        "unreadCount" to 0,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteCloudChat(userId: String, chatId: String): Result<Unit> {
        val safeChatId = sanitizeId(chatId)
        val docPath = "users/$userId/cloud_chats/$safeChatId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch" }
            clearChatMessages(uid, safeChatId).getOrThrow()
            db.collection("users").document(uid).collection("cloud_chats")
                .document(safeChatId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun registerDevice(
        userId: String,
        deviceId: String,
        deviceName: String
    ): Result<Unit> {
        val cleanName = deviceName.trim().ifEmpty { "Android Device" }.take(60)
        val safeDeviceId = sanitizeId(deviceId).take(64)
        val docPath = "users/$userId/devices/$safeDeviceId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch" }
            val docRef = db.collection("users").document(uid)
                .collection("devices").document(safeDeviceId)
            val existing = docRef.get().await()
            if (existing.exists()) {
                docRef.update(
                    mapOf(
                        "deviceName" to cleanName,
                        "platform" to "ANDROID",
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                docRef.set(
                    mapOf(
                        "userId" to uid,
                        "deviceName" to cleanName,
                        "platform" to "ANDROID",
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun sendCloudText(
        userId: String,
        chatId: String,
        senderDevice: String,
        senderDeviceId: String,
        text: String,
        replyTo: CloudMessage? = null,
        autoSplit: Boolean = true
    ): Result<Int> {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return Result.failure(IllegalArgumentException("Message is empty"))
        val chunks = if (autoSplit) {
            splitMessageIntoChunks(trimmed, MAX_TEXT_LENGTH)
        } else {
            listOf(trimmed)
        }
        val safeChatId = sanitizeId(chatId)
        val cleanDevice = senderDevice.trim().ifEmpty { "Android" }.take(60)
        val cleanDeviceId = senderDeviceId.trim().take(100)
        val path = "users/$userId/cloud_messages"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch" }
            val msgsRef = db.collection("users").document(uid).collection("cloud_messages")

            chunks.forEachIndexed { index, part ->
                val partReply = if (index == 0) replyTo else null
                val docRef = msgsRef.document()
                @Suppress("UNCHECKED_CAST")
                val payload = mapOf(
                    "userId" to uid,
                    "chatId" to safeChatId,
                    "senderDevice" to cleanDevice,
                    "senderDeviceId" to cleanDeviceId,
                    "msgType" to CloudMsgType.TEXT.name,
                    "textContent" to part,
                    "fileSizeBytes" to 0L,
                    "replyToId" to partReply?.id?.takeIf { it.isNotBlank() }?.take(128),
                    "replyToText" to partReply?.let { buildReplySnippet(it).take(300) },
                    "replyToDevice" to partReply?.senderDevice?.takeIf { it.isNotBlank() }?.take(60),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null } as Map<String, Any>
                docRef.set(payload).await()
            }

            updateParentChatPreview(
                uid = uid,
                chatId = safeChatId,
                preview = chunks.last().take(300),
                msgType = CloudMsgType.TEXT.name,
                senderDevice = cleanDevice
            )
            Result.success(chunks.size)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun sendCloudAttachment(
        context: Context,
        userId: String,
        chatId: String,
        senderDevice: String,
        senderDeviceId: String,
        uri: Uri,
        caption: String = "",
        replyTo: CloudMessage? = null
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val safeChatId = sanitizeId(chatId)
        val path = "users/$userId/cloud_messages"
        try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch" }

            val resolver = context.contentResolver
            val rawName = resolveDisplayName(context, uri).take(200)
            val mime = (resolver.getType(uri) ?: ChatRepository.guessMimeType(rawName)).take(100)
            val isImage = mime.startsWith("image/")

            val rawBytes = resolver.openInputStream(uri)?.use { it.readBytes() }
                ?: return@withContext Result.failure(IllegalStateException("Unable to read selected file"))

            val finalBytes: ByteArray
            val finalMime: String
            val finalName: String

            if (isImage) {
                finalBytes = compressImageToCloudLimit(rawBytes)
                finalMime = if (finalBytes !== rawBytes) "image/jpeg" else mime
                finalName = if (finalBytes !== rawBytes && !rawName.endsWith(".jpg", true)) {
                    "${rawName.substringBeforeLast('.')}.jpg".take(200)
                } else {
                    rawName
                }
            } else {
                if (rawBytes.size > MAX_CLOUD_ATTACHMENT_BYTES) {
                    return@withContext Result.failure(
                        IllegalArgumentException(
                            "File (${ChatRepository.formatFileSize(rawBytes.size.toLong())}) exceeds the 500 KB cloud sync limit. Use Local Wi-Fi/USB for large files."
                        )
                    )
                }
                finalBytes = rawBytes
                finalMime = mime
                finalName = rawName
            }

            if (finalBytes.size > MAX_CLOUD_ATTACHMENT_BYTES) {
                return@withContext Result.failure(
                    IllegalArgumentException("Compressed file still exceeds the 500 KB cloud limit")
                )
            }

            val encoded = Base64.encodeToString(finalBytes, Base64.NO_WRAP)
            if (encoded.length > MAX_BASE64_LENGTH) {
                return@withContext Result.failure(IllegalArgumentException("Encoded payload exceeds maximum cloud size"))
            }

            val cleanDevice = senderDevice.trim().ifEmpty { "Android" }.take(60)
            val cleanDeviceId = senderDeviceId.trim().take(100)
            val cleanCaption = caption.trim().take(MAX_TEXT_LENGTH)
            val msgType = if (isImage) CloudMsgType.IMAGE.name else CloudMsgType.FILE.name

            val docRef = db.collection("users").document(uid)
                .collection("cloud_messages").document()

            @Suppress("UNCHECKED_CAST")
            val payload = mapOf(
                "userId" to uid,
                "chatId" to safeChatId,
                "senderDevice" to cleanDevice,
                "senderDeviceId" to cleanDeviceId,
                "msgType" to msgType,
                "textContent" to cleanCaption,
                "fileName" to finalName,
                "mimeType" to finalMime,
                "fileSizeBytes" to finalBytes.size.toLong(),
                "payloadBase64" to encoded,
                "replyToId" to replyTo?.id?.takeIf { it.isNotBlank() }?.take(128),
                "replyToText" to replyTo?.let { buildReplySnippet(it).take(300) },
                "replyToDevice" to replyTo?.senderDevice?.takeIf { it.isNotBlank() }?.take(60),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null } as Map<String, Any>

            docRef.set(payload).await()
            val preview = cleanCaption.ifBlank {
                if (isImage) "Photo: $finalName" else "File: $finalName"
            }
            updateParentChatPreview(
                uid = uid,
                chatId = safeChatId,
                preview = preview.take(300),
                msgType = msgType,
                senderDevice = cleanDevice
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun sendCloudTextAsFile(
        userId: String,
        chatId: String,
        senderDevice: String,
        senderDeviceId: String,
        text: String,
        fileName: String,
        mimeType: String = "text/plain",
        replyTo: CloudMessage? = null
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val safeChatId = sanitizeId(chatId)
        val path = "users/$userId/cloud_messages"
        try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch" }

            val rawBytes = text.toByteArray(Charsets.UTF_8)
            if (rawBytes.isEmpty()) {
                return@withContext Result.failure(IllegalArgumentException("Message is empty"))
            }
            if (rawBytes.size > MAX_CLOUD_ATTACHMENT_BYTES) {
                return@withContext Result.failure(
                    IllegalArgumentException(
                        "Generated text file (${ChatRepository.formatFileSize(rawBytes.size.toLong())}) exceeds the 500 KB cloud limit. Use Local transfer for huge files."
                    )
                )
            }
            val encoded = Base64.encodeToString(rawBytes, Base64.NO_WRAP)
            if (encoded.length > MAX_BASE64_LENGTH) {
                return@withContext Result.failure(IllegalArgumentException("Encoded file exceeds cloud limit"))
            }

            val cleanName = fileName.trim().ifEmpty { "message.txt" }.take(200)
            val cleanMime = mimeType.trim().ifEmpty { "text/plain" }.take(100)
            val cleanDevice = senderDevice.trim().ifEmpty { "Android" }.take(60)
            val cleanDeviceId = senderDeviceId.trim().take(100)

            val docRef = db.collection("users").document(uid)
                .collection("cloud_messages").document()

            @Suppress("UNCHECKED_CAST")
            val payload = mapOf(
                "userId" to uid,
                "chatId" to safeChatId,
                "senderDevice" to cleanDevice,
                "senderDeviceId" to cleanDeviceId,
                "msgType" to CloudMsgType.FILE.name,
                "textContent" to "",
                "fileName" to cleanName,
                "mimeType" to cleanMime,
                "fileSizeBytes" to rawBytes.size.toLong(),
                "payloadBase64" to encoded,
                "replyToId" to replyTo?.id?.takeIf { it.isNotBlank() }?.take(128),
                "replyToText" to replyTo?.let { buildReplySnippet(it).take(300) },
                "replyToDevice" to replyTo?.senderDevice?.takeIf { it.isNotBlank() }?.take(60),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null } as Map<String, Any>

            docRef.set(payload).await()
            updateParentChatPreview(
                uid = uid,
                chatId = safeChatId,
                preview = "File: $cleanName".take(300),
                msgType = CloudMsgType.FILE.name,
                senderDevice = cleanDevice
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun editCloudMessage(
        userId: String,
        messageId: String,
        chatId: String,
        newText: String,
        isLatestInChat: Boolean = false
    ): Result<Unit> {
        val cleanText = newText.trim()
        if (cleanText.isEmpty()) return Result.failure(IllegalArgumentException("Message cannot be empty"))
        if (messageId.isBlank()) return Result.failure(IllegalArgumentException("Invalid message ID"))
        val safeChatId = sanitizeId(chatId)
        val docPath = "users/$userId/cloud_messages/$messageId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch" }
            db.collection("users").document(uid)
                .collection("cloud_messages").document(messageId)
                .update(
                    mapOf(
                        "textContent" to cleanText,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            if (isLatestInChat) {
                runCatching {
                    db.collection("users").document(uid)
                        .collection("cloud_chats").document(safeChatId)
                        .update(
                            mapOf(
                                "lastMessagePreview" to cleanText.take(300),
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        ).await()
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun forwardCloudMessages(
        userId: String,
        targetChatId: String,
        senderDevice: String,
        senderDeviceId: String,
        sources: List<CloudMessage>
    ): Result<Int> {
        if (sources.isEmpty()) return Result.success(0)
        val safeChatId = sanitizeId(targetChatId)
        val cleanDevice = senderDevice.trim().ifEmpty { "Android" }.take(60)
        val cleanDeviceId = senderDeviceId.trim().take(100)
        val path = "users/$userId/cloud_messages"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch" }
            val msgsRef = db.collection("users").document(uid).collection("cloud_messages")
            var lastPreview = "Forwarded message"
            var lastType = CloudMsgType.TEXT.name

            for (source in sources) {
                val docRef = msgsRef.document()
                @Suppress("UNCHECKED_CAST")
                val payload = mapOf(
                    "userId" to uid,
                    "chatId" to safeChatId,
                    "senderDevice" to cleanDevice,
                    "senderDeviceId" to cleanDeviceId,
                    "msgType" to source.msgType,
                    "textContent" to source.textContent.take(MAX_TEXT_LENGTH),
                    "fileName" to source.fileName?.take(200),
                    "mimeType" to source.mimeType?.take(100),
                    "fileSizeBytes" to source.fileSizeBytes,
                    "payloadBase64" to source.payloadBase64?.take(MAX_BASE64_LENGTH),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null } as Map<String, Any>
                docRef.set(payload).await()
                lastPreview = source.textContent.ifBlank { source.fileName ?: "Forwarded message" }
                lastType = source.msgType
            }

            updateParentChatPreview(
                uid = uid,
                chatId = safeChatId,
                preview = lastPreview.take(300),
                msgType = lastType,
                senderDevice = cleanDevice
            )
            Result.success(sources.size)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteCloudMessages(userId: String, messageIds: List<String>): Result<Unit> {
        val validIds = messageIds.filter { it.isNotBlank() }.distinct()
        if (validIds.isEmpty()) return Result.success(Unit)
        val path = "users/$userId/cloud_messages"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch" }
            val col = db.collection("users").document(uid).collection("cloud_messages")
            for (chunk in validIds.chunked(400)) {
                val batch = db.batch()
                chunk.forEach { id -> batch.delete(col.document(id)) }
                batch.commit().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun fetchCloudBackupSnapshot(userId: String): Result<CloudBackupSnapshot> {
        val path = "users/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch" }
            val userDoc = db.collection("users").document(uid)
            val chats = userDoc.collection("cloud_chats")
                .orderBy("updatedAt", Query.Direction.DESCENDING)
                .get().await()
                .toObjects(CloudChat::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            val messages = userDoc.collection("cloud_messages")
                .orderBy("createdAt", Query.Direction.ASCENDING)
                .get().await()
                .toObjects(CloudMessage::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            val calls = userDoc.collection("cloud_calls")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .get().await()
                .toObjects(CloudCall::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            Result.success(CloudBackupSnapshot(chats = chats, messages = messages, calls = calls))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path)
            Result.failure(e)
        }
    }

    suspend fun restoreCloudBackup(
        userId: String,
        chats: List<CloudChat>,
        messages: List<CloudMessage>,
        fallbackDeviceName: String
    ): Result<Int> {
        val path = "users/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch" }
            val userDoc = db.collection("users").document(uid)
            val chatsCol = userDoc.collection("cloud_chats")
            val msgsCol = userDoc.collection("cloud_messages")

            val existingChatIds = chatsCol.get().await().documents.map { it.id }.toSet()
            val existingMsgIds = msgsCol.get().await().documents.map { it.id }.toSet()

            var uploadedCount = 0
            val cleanFallbackDev = fallbackDeviceName.trim().ifEmpty { "Android" }.take(60)

            for (chat in chats) {
                val cid = sanitizeId(chat.id)
                val safeTitle = chat.title.trim().ifEmpty { "Cloud Chat" }.take(80)
                val safeSub = chat.subtitle.trim().take(140)
                val safePreview = chat.lastMessagePreview.trim().take(300)
                val safeType = CloudMsgType.safeParse(chat.lastMessageType).name
                val safeDev = chat.lastSenderDevice.trim().ifEmpty { cleanFallbackDev }.take(60)

                if (cid in existingChatIds) {
                    chatsCol.document(cid).update(
                        mapOf(
                            "title" to safeTitle,
                            "subtitle" to safeSub,
                            "pinned" to chat.pinned,
                            "muted" to chat.muted,
                            "archived" to chat.archived,
                            "lastMessagePreview" to safePreview,
                            "lastMessageType" to safeType,
                            "lastSenderDevice" to safeDev,
                            "unreadCount" to chat.unreadCount.coerceIn(0, 100000),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                } else {
                    chatsCol.document(cid).set(
                        mapOf(
                            "userId" to uid,
                            "title" to safeTitle,
                            "subtitle" to safeSub,
                            "pinned" to chat.pinned,
                            "muted" to chat.muted,
                            "archived" to chat.archived,
                            "lastMessagePreview" to safePreview,
                            "lastMessageType" to safeType,
                            "lastSenderDevice" to safeDev,
                            "unreadCount" to chat.unreadCount.coerceIn(0, 100000),
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
                uploadedCount++
            }

            val pendingPayloads = mutableListOf<Pair<String, Map<String, Any>>>()
            val nowMs = System.currentTimeMillis()
            for (msg in messages) {
                val baseId = msg.id.takeIf { it.isNotBlank() }?.let { sanitizeId(it) }
                    ?: ("msg_" + UUID.randomUUID().toString().replace("-", "").take(16))
                if (baseId in existingMsgIds) continue

                val safeChatId = sanitizeId(msg.chatId.ifBlank { CHAT_GENERAL })
                val safeType = CloudMsgType.safeParse(msg.msgType).name
                val safeDev = msg.senderDevice.trim().ifEmpty { cleanFallbackDev }.take(60)
                val createdTs = msg.createdAt?.let { ts ->
                    if (ts.toDate().time <= nowMs) ts else Timestamp.now()
                }

                val textParts = if (safeType == CloudMsgType.TEXT.name && msg.textContent.length > MAX_TEXT_LENGTH) {
                    splitMessageIntoChunks(msg.textContent, MAX_TEXT_LENGTH)
                } else {
                    listOf(msg.textContent.take(MAX_TEXT_LENGTH))
                }

                textParts.forEachIndexed { idx, partText ->
                    val docId = if (idx == 0) baseId else sanitizeId("${baseId}_p${idx + 1}")
                    if (docId !in existingMsgIds) {
                        @Suppress("UNCHECKED_CAST")
                        val payload = mapOf(
                            "userId" to uid,
                            "chatId" to safeChatId,
                            "senderDevice" to safeDev,
                            "senderDeviceId" to msg.senderDeviceId.take(100),
                            "msgType" to safeType,
                            "textContent" to partText,
                            "fileName" to msg.fileName?.take(200),
                            "mimeType" to msg.mimeType?.take(100),
                            "fileSizeBytes" to msg.fileSizeBytes.coerceIn(0L, 524288L),
                            "payloadBase64" to msg.payloadBase64?.take(MAX_BASE64_LENGTH),
                            "replyToId" to msg.replyToId?.takeIf { it.isNotBlank() }?.take(128),
                            "replyToText" to msg.replyToText?.take(300),
                            "replyToDevice" to msg.replyToDevice?.takeIf { it.isNotBlank() }?.take(60),
                            "createdAt" to (createdTs ?: FieldValue.serverTimestamp()),
                            "updatedAt" to FieldValue.serverTimestamp()
                        ).filterValues { it != null } as Map<String, Any>
                        pendingPayloads += docId to payload
                    }
                }
            }

            for (chunk in pendingPayloads.chunked(250)) {
                val batch = db.batch()
                chunk.forEach { (docId, payload) ->
                    batch.set(msgsCol.document(docId), payload)
                }
                batch.commit().await()
                uploadedCount += chunk.size
            }

            Result.success(uploadedCount)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun startCloudRing(
        userId: String,
        chatId: String,
        chatTitle: String,
        callerDevice: String,
        callerDeviceId: String
    ): Result<String> {
        val safeChatId = sanitizeId(chatId)
        val cleanTitle = chatTitle.trim().ifEmpty { "Cloud Ring" }.take(80)
        val cleanDevice = callerDevice.trim().ifEmpty { "Android" }.take(60)
        val cleanDeviceId = callerDeviceId.trim().ifEmpty { "unknown_dev" }.take(100)
        val path = "users/$userId/cloud_calls"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch" }
            val docRef = db.collection("users").document(uid)
                .collection("cloud_calls").document()
            val payload = mapOf(
                "userId" to uid,
                "chatId" to safeChatId,
                "chatTitle" to cleanTitle,
                "callerDevice" to cleanDevice,
                "callerDeviceId" to cleanDeviceId,
                "status" to CloudCallStatus.RINGING.name,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateCloudCallStatus(
        userId: String,
        callId: String,
        status: CloudCallStatus,
        responderDevice: String? = null
    ): Result<Unit> {
        if (status == CloudCallStatus.RINGING) {
            return Result.failure(IllegalArgumentException("Cannot update to RINGING"))
        }
        val docPath = "users/$userId/cloud_calls/$callId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch" }
            require(callId.isNotBlank()) { "Invalid call id" }
            @Suppress("UNCHECKED_CAST")
            val updates = mapOf(
                "status" to status.name,
                "responderDevice" to responderDevice?.trim()?.take(60)?.takeIf { it.isNotEmpty() },
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null } as Map<String, Any>
            db.collection("users").document(uid)
                .collection("cloud_calls").document(callId)
                .update(updates)
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun saveCloudAttachmentToDownloads(context: Context, msg: CloudMessage): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val b64 = msg.payloadBase64 ?: error("No attachment in this message")
                val bytes = Base64.decode(b64, Base64.DEFAULT)
                val name = msg.fileName ?: "mirsal_cloud_${System.currentTimeMillis()}"
                val mime = msg.mimeType ?: "application/octet-stream"

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val values = ContentValues().apply {
                        put(MediaStore.Downloads.DISPLAY_NAME, name)
                        put(MediaStore.Downloads.MIME_TYPE, mime)
                        put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/MirsalCloud")
                        put(MediaStore.Downloads.IS_PENDING, 1)
                    }
                    val resolver = context.contentResolver
                    val itemUri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                        ?: error("Unable to create file in Downloads")
                    resolver.openOutputStream(itemUri)?.use { it.write(bytes) }
                    values.clear()
                    values.put(MediaStore.Downloads.IS_PENDING, 0)
                    resolver.update(itemUri, values, null, null)
                    "Downloads/FastCloud/$name"
                } else {
                    val dir = File(
                        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                        "FastCloud"
                    ).apply { mkdirs() }
                    val dest = File(dir, name)
                    FileOutputStream(dest).use { it.write(bytes) }
                    dest.absolutePath
                }
            }
        }

    private suspend fun updateParentChatPreview(
        uid: String,
        chatId: String,
        preview: String,
        msgType: String,
        senderDevice: String
    ) {
        val chatRef = db.collection("users").document(uid)
            .collection("cloud_chats").document(chatId)
        val snap = runCatching { chatRef.get().await() }.getOrNull()
        if (snap != null && snap.exists()) {
            runCatching {
                chatRef.update(
                    mapOf(
                        "lastMessagePreview" to preview,
                        "lastMessageType" to msgType,
                        "lastSenderDevice" to senderDevice,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
        } else {
            val title = if (chatId == CHAT_GENERAL) "General Cloud" else chatId
            runCatching {
                chatRef.set(
                    mapOf(
                        "userId" to uid,
                        "title" to title,
                        "subtitle" to "Synced across devices",
                        "pinned" to (chatId == CHAT_GENERAL),
                        "muted" to false,
                        "archived" to false,
                        "lastMessagePreview" to preview,
                        "lastMessageType" to msgType,
                        "lastSenderDevice" to senderDevice,
                        "unreadCount" to 0,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
        }
    }

    private fun buildReplySnippet(msg: CloudMessage): String {
        return msg.textContent.ifBlank {
            msg.fileName?.let { "Attachment: $it" } ?: "Message"
        }
    }

    private fun compressImageToCloudLimit(rawBytes: ByteArray): ByteArray {
        if (rawBytes.size <= MAX_CLOUD_ATTACHMENT_BYTES) return rawBytes
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, bounds)
        var sample = 1
        while ((bounds.outWidth / sample) > 1280 || (bounds.outHeight / sample) > 1280) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        val bmp = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, opts) ?: return rawBytes
        var quality = 85
        var outBytes: ByteArray
        do {
            val baos = ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.JPEG, quality, baos)
            outBytes = baos.toByteArray()
            quality -= 15
        } while (outBytes.size > MAX_CLOUD_ATTACHMENT_BYTES && quality >= 25)
        bmp.recycle()
        return outBytes
    }

    private fun resolveDisplayName(context: Context, uri: Uri): String {
        if (uri.scheme == "file") return uri.lastPathSegment ?: "file"
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) return c.getString(idx) ?: "file"
            }
        }
        return uri.lastPathSegment ?: "file_${System.currentTimeMillis()}"
    }
}
