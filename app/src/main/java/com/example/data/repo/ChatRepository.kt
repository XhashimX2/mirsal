package com.example.data.repo

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import com.example.data.db.AppDatabase
import com.example.data.db.ChatDao
import com.example.data.db.ChatMessageEntity
import com.example.data.db.ChatSessionEntity
import com.example.data.db.MessageSender
import com.example.data.db.MessageStatus
import com.example.data.db.MessageType
import com.example.data.db.TransportMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.util.Locale
import kotlin.math.max

class ChatRepository(
    private val context: Context,
    private val chatDao: ChatDao
) {
    private val mediaRootDir: File by lazy {
        File(context.filesDir, "mirsal_media").apply { mkdirs() }
    }

    val sessions: Flow<List<ChatSessionEntity>> = chatDao.observeAllSessions()
    val allMediaAndFiles: Flow<List<ChatMessageEntity>> = chatDao.observeAllMediaAndFiles()
    val totalTransferredBytes: Flow<Long> = chatDao.observeTotalTransferredBytes()
    val totalMessageCount: Flow<Int> = chatDao.observeTotalMessageCount()

    suspend fun ensureDefaultWorkspaces() {
        AppDatabase.seedDefaultWorkspaces(chatDao)
    }

    fun observeSession(sessionId: String): Flow<ChatSessionEntity?> = chatDao.observeSession(sessionId)

    fun observeMessages(sessionId: String): Flow<List<ChatMessageEntity>> =
        chatDao.observeMessagesForSession(sessionId)

    fun searchMessages(query: String): Flow<List<ChatMessageEntity>> =
        chatDao.searchMessages(query)

    suspend fun clearUnread(sessionId: String) = chatDao.clearUnread(sessionId)

    suspend fun getRecentMessages(sessionId: String, limit: Int = 100): List<ChatMessageEntity> =
        chatDao.getRecentMessages(sessionId, limit).asReversed()

    suspend fun getAllSessionsOnce(): List<ChatSessionEntity> =
        chatDao.getAllSessionsOnce()

    suspend fun getAllMessagesOnce(): List<ChatMessageEntity> =
        chatDao.getAllMessagesOnce()

    suspend fun restoreLocalBackupData(
        sessions: List<ChatSessionEntity>,
        messages: List<ChatMessageEntity>
    ): Pair<Int, Int> = withContext(Dispatchers.IO) {
        var sessionCount = 0
        var msgCount = 0
        sessions.forEach { session ->
            chatDao.upsertSession(session)
            sessionCount++
        }
        val existing = chatDao.getAllMessagesOnce()
            .map { Triple(it.sessionId, it.timestamp, it.textContent + "|" + it.fileName.orEmpty()) }
            .toHashSet()
        messages.forEach { msg ->
            val key = Triple(msg.sessionId, msg.timestamp, msg.textContent + "|" + msg.fileName.orEmpty())
            if (key !in existing) {
                chatDao.insertMessage(msg.copy(id = 0))
                existing += key
                msgCount++
            }
        }
        sessionCount to msgCount
    }

    suspend fun getMessagesSince(sessionId: String, sinceId: Long): List<ChatMessageEntity> =
        chatDao.getMessagesSince(sessionId, sinceId)

    suspend fun getMessageById(id: Long): ChatMessageEntity? = chatDao.getMessageById(id)

    suspend fun getSessionById(sessionId: String): ChatSessionEntity? = chatDao.getSessionById(sessionId)

    suspend fun upsertPeerSession(
        sessionId: String,
        title: String,
        subtitle: String,
        transportMode: String,
        peerHost: String?,
        peerPort: Int?
    ) {
        val existing = chatDao.getSessionById(sessionId)
        val session = existing?.copy(
            title = title,
            subtitle = subtitle,
            transportMode = transportMode,
            peerHost = peerHost,
            peerPort = peerPort
        ) ?: ChatSessionEntity(
            id = sessionId,
            title = title,
            subtitle = subtitle,
            transportMode = transportMode,
            peerHost = peerHost,
            peerPort = peerPort,
            lastMessagePreview = "Ready to send messages and files",
            lastTimestamp = System.currentTimeMillis()
        )
        chatDao.upsertSession(session)
    }

    suspend fun sendTextMessage(
        sessionId: String,
        text: String,
        sender: String = MessageSender.ME,
        senderName: String = "Me",
        incrementUnread: Boolean = false
    ): ChatMessageEntity {
        val trimmed = text.trim()
        val now = System.currentTimeMillis()
        val entity = ChatMessageEntity(
            sessionId = sessionId,
            sender = sender,
            senderName = senderName,
            type = MessageType.TEXT,
            textContent = trimmed,
            status = if (sender == MessageSender.ME) MessageStatus.SENT else MessageStatus.DELIVERED,
            timestamp = now
        )
        val id = chatDao.insertMessage(entity)
        updateSessionPreview(sessionId, trimmed, MessageType.TEXT, now, incrementUnread)
        return entity.copy(id = id)
    }

    suspend fun saveIncomingOrOutgoingUri(
        sessionId: String,
        uri: Uri,
        sender: String = MessageSender.ME,
        senderName: String = "Me",
        caption: String = ""
    ): Result<ChatMessageEntity> = withContext(Dispatchers.IO) {
        runCatching {
            val startNanos = System.nanoTime()
            val resolver = context.contentResolver
            val rawName = resolveDisplayName(uri) ?: "file_${System.currentTimeMillis()}"
            val mime = resolver.getType(uri) ?: guessMimeType(rawName)
            val destFile = createUniqueMediaFile(rawName)

            var copiedBytes = 0L
            resolver.openInputStream(uri)?.use { input ->
                FileOutputStream(destFile).use { output ->
                    copiedBytes = copyStreamFast(input, output)
                }
            } ?: error("Unable to read selected file")

            val elapsedSec = max((System.nanoTime() - startNanos) / 1_000_000_000.0, 0.001)
            val speedBps = (copiedBytes / elapsedSec).toLong()
            val msgType = classifyMessageType(rawName, mime)
            val now = System.currentTimeMillis()

            val msg = ChatMessageEntity(
                sessionId = sessionId,
                sender = sender,
                senderName = senderName,
                type = msgType,
                textContent = caption,
                fileName = rawName,
                fileSizeBytes = copiedBytes,
                mimeType = mime,
                localFilePath = destFile.absolutePath,
                transferSpeedBytesPerSec = speedBps,
                status = if (sender == MessageSender.ME) MessageStatus.SENT else MessageStatus.DELIVERED,
                timestamp = now
            )
            val id = chatDao.insertMessage(msg)
            val preview = when (msgType) {
                MessageType.IMAGE -> "Photo: $rawName"
                MessageType.APK -> "APK: $rawName"
                else -> "File: $rawName"
            }
            updateSessionPreview(sessionId, preview, msgType, now, sender == MessageSender.PEER)
            msg.copy(id = id)
        }
    }

    suspend fun saveStreamedFileMessage(
        sessionId: String,
        fileName: String,
        mimeType: String?,
        destFile: File,
        fileSize: Long,
        speedBps: Long,
        sender: String,
        senderName: String,
        caption: String = ""
    ): ChatMessageEntity {
        val resolvedMime = mimeType ?: guessMimeType(fileName)
        val msgType = classifyMessageType(fileName, resolvedMime)
        val now = System.currentTimeMillis()
        val msg = ChatMessageEntity(
            sessionId = sessionId,
            sender = sender,
            senderName = senderName,
            type = msgType,
            textContent = caption,
            fileName = fileName,
            fileSizeBytes = fileSize,
            mimeType = resolvedMime,
            localFilePath = destFile.absolutePath,
            transferSpeedBytesPerSec = speedBps,
            status = if (sender == MessageSender.ME) MessageStatus.SENT else MessageStatus.DELIVERED,
            timestamp = now
        )
        val id = chatDao.insertMessage(msg)
        val preview = when (msgType) {
            MessageType.IMAGE -> "Photo: $fileName"
            MessageType.APK -> "APK: $fileName"
            else -> "File: $fileName"
        }
        updateSessionPreview(sessionId, preview, msgType, now, sender == MessageSender.PEER)
        return msg.copy(id = id)
    }

    suspend fun recordSelfApkMessage(
        sessionId: String,
        apkSourcePath: String,
        apkFileName: String,
        senderName: String = "Me"
    ): Result<ChatMessageEntity> = withContext(Dispatchers.IO) {
        runCatching {
            val startNanos = System.nanoTime()
            val src = File(apkSourcePath)
            val dest = createUniqueMediaFile(apkFileName)
            var bytes = 0L
            FileInputStream(src).use { input ->
                FileOutputStream(dest).use { output ->
                    bytes = copyStreamFast(input, output)
                }
            }
            val elapsedSec = max((System.nanoTime() - startNanos) / 1_000_000_000.0, 0.001)
            val speedBps = (bytes / elapsedSec).toLong()
            saveStreamedFileMessage(
                sessionId = sessionId,
                fileName = apkFileName,
                mimeType = "application/vnd.android.package-archive",
                destFile = dest,
                fileSize = bytes,
                speedBps = speedBps,
                sender = MessageSender.ME,
                senderName = senderName,
                caption = "Fast APK installer package"
            )
        }
    }

    suspend fun sendTextAsFile(
        sessionId: String,
        text: String,
        fileName: String,
        mimeType: String,
        sender: String = MessageSender.ME,
        senderName: String = "Me"
    ): Result<ChatMessageEntity> = withContext(Dispatchers.IO) {
        runCatching {
            val bytes = text.toByteArray(Charsets.UTF_8)
            val cleanName = fileName.trim().ifEmpty { "message.txt" }
            val destFile = createUniqueMediaFile(cleanName)
            FileOutputStream(destFile).use { out ->
                out.write(bytes)
                out.flush()
            }
            saveStreamedFileMessage(
                sessionId = sessionId,
                fileName = cleanName,
                mimeType = mimeType,
                destFile = destFile,
                fileSize = bytes.size.toLong(),
                speedBps = 0L,
                sender = sender,
                senderName = senderName,
                caption = ""
            )
        }
    }

    suspend fun editMessageText(message: ChatMessageEntity, newText: String): Boolean = withContext(Dispatchers.IO) {
        val clean = newText.trim()
        if (clean.isEmpty()) return@withContext false
        chatDao.updateMessageText(message.id, clean)
        val latest = chatDao.getRecentMessages(message.sessionId, 1).firstOrNull()
        if (latest?.id == message.id) {
            val session = chatDao.getSessionById(message.sessionId)
            if (session != null) {
                chatDao.upsertSession(
                    session.copy(lastMessagePreview = clean.take(300))
                )
            }
        }
        true
    }

    suspend fun saveFileToPublicDownloads(message: ChatMessageEntity): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val path = message.localFilePath ?: error("File is not available locally")
            val source = File(path)
            if (!source.exists()) error("File not found")
            val name = message.fileName ?: source.name
            val mime = message.mimeType ?: "application/octet-stream"

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, name)
                    put(MediaStore.Downloads.MIME_TYPE, mime)
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/Fast")
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val itemUri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: error("Unable to create file in Downloads")
                resolver.openOutputStream(itemUri)?.use { out ->
                    FileInputStream(source).use { input ->
                        copyStreamFast(input, out)
                    }
                }
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                resolver.update(itemUri, values, null, null)
                "Downloads/Fast/$name"
            } else {
                val dir = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                    "Fast"
                ).apply { mkdirs() }
                val dest = File(dir, name)
                FileInputStream(source).use { input ->
                    FileOutputStream(dest).use { output ->
                        copyStreamFast(input, output)
                    }
                }
                dest.absolutePath
            }
        }
    }

    suspend fun deleteMessage(message: ChatMessageEntity) = withContext(Dispatchers.IO) {
        message.localFilePath?.let { path ->
            runCatching { File(path).delete() }
        }
        chatDao.deleteMessageById(message.id)
    }

    suspend fun clearSessionHistory(sessionId: String) = withContext(Dispatchers.IO) {
        val recent = chatDao.getRecentMessages(sessionId, 5000)
        recent.forEach { msg ->
            msg.localFilePath?.let { runCatching { File(it).delete() } }
        }
        chatDao.clearMessagesForSession(sessionId)
        val existing = chatDao.getSessionById(sessionId)
        if (existing != null) {
            chatDao.upsertSession(
                existing.copy(
                    lastMessagePreview = "Chat history cleared",
                    lastMessageType = MessageType.TEXT,
                    lastTimestamp = System.currentTimeMillis(),
                    unreadCount = 0
                )
            )
        }
    }

    fun createUniqueMediaFile(originalName: String): File {
        val sanitized = originalName.replace(Regex("[^a-zA-Z0-9._\\-\\u0600-\\u06FF]"), "_")
            .ifBlank { "file_${System.currentTimeMillis()}" }
        var candidate = File(mediaRootDir, sanitized)
        if (candidate.exists()) {
            val dotIdx = sanitized.lastIndexOf('.')
            val base = if (dotIdx > 0) sanitized.substring(0, dotIdx) else sanitized
            val ext = if (dotIdx > 0) sanitized.substring(dotIdx) else ""
            candidate = File(mediaRootDir, "${base}_${System.currentTimeMillis()}$ext")
        }
        return candidate
    }

    private suspend fun updateSessionPreview(
        sessionId: String,
        preview: String,
        type: String,
        timestamp: Long,
        incrementUnread: Boolean
    ) {
        val existing = chatDao.getSessionById(sessionId)
        if (existing != null) {
            chatDao.upsertSession(
                existing.copy(
                    lastMessagePreview = preview,
                    lastMessageType = type,
                    lastTimestamp = timestamp,
                    unreadCount = if (incrementUnread) existing.unreadCount + 1 else existing.unreadCount
                )
            )
        } else {
            chatDao.upsertSession(
                ChatSessionEntity(
                    id = sessionId,
                    title = if (sessionId == AppDatabase.SESSION_PC_PORTAL) "Local Device Portal" else sessionId,
                    subtitle = "Local session",
                    transportMode = TransportMode.WIFI,
                    lastMessagePreview = preview,
                    lastMessageType = type,
                    lastTimestamp = timestamp,
                    unreadCount = if (incrementUnread) 1 else 0
                )
            )
        }
    }

    private fun resolveDisplayName(uri: Uri): String? {
        if (uri.scheme == "file") return uri.lastPathSegment
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) return c.getString(idx)
            }
        }
        return uri.lastPathSegment
    }

    companion object {
        private const val BUFFER_SIZE = 65536 // 64 KB high-speed local transfer buffer

        fun copyStreamFast(input: InputStream, output: java.io.OutputStream): Long {
            val buffer = ByteArray(BUFFER_SIZE)
            var total = 0L
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                output.write(buffer, 0, read)
                total += read
            }
            output.flush()
            return total
        }

        fun guessMimeType(fileName: String): String {
            val ext = fileName.substringAfterLast('.', "").lowercase(Locale.US)
            if (ext == "apk") return "application/vnd.android.package-archive"
            return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
        }

        fun classifyMessageType(fileName: String, mimeType: String?): String {
            val lower = fileName.lowercase(Locale.US)
            if (lower.endsWith(".apk") || mimeType == "application/vnd.android.package-archive") {
                return MessageType.APK
            }
            if (mimeType?.startsWith("image/") == true ||
                lower.endsWith(".jpg") || lower.endsWith(".jpeg") ||
                lower.endsWith(".png") || lower.endsWith(".webp") || lower.endsWith(".gif")
            ) {
                return MessageType.IMAGE
            }
            return MessageType.FILE
        }

        fun formatFileSize(bytes: Long): String {
            if (bytes < 1024) return "$bytes B"
            val kb = bytes / 1024.0
            if (kb < 1024) return String.format(Locale.US, "%.1f KB", kb)
            val mb = kb / 1024.0
            if (mb < 1024) return String.format(Locale.US, "%.2f MB", mb)
            val gb = mb / 1024.0
            return String.format(Locale.US, "%.2f GB", gb)
        }

        fun formatSpeed(bytesPerSec: Long): String {
            if (bytesPerSec <= 0L) return ""
            val mbps = bytesPerSec / (1024.0 * 1024.0)
            return if (mbps >= 1.0) {
                String.format(Locale.US, "%.1f MB/s", mbps)
            } else {
                val kbps = bytesPerSec / 1024.0
                String.format(Locale.US, "%.0f KB/s", kbps)
            }
        }
    }
}
