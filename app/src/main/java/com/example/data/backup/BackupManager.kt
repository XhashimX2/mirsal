package com.example.data.backup

import android.content.Context
import android.net.Uri
import android.os.Build
import com.example.data.cloud.CloudBackupSnapshot
import com.example.data.cloud.CloudCall
import com.example.data.cloud.CloudChat
import com.example.data.cloud.CloudMessage
import com.example.data.cloud.CloudSyncRepository
import com.example.data.db.ChatMessageEntity
import com.example.data.db.ChatSessionEntity
import com.example.data.db.MessageStatus
import com.example.data.db.MessageType
import com.example.data.db.TransportMode
import com.example.data.prefs.DevicePreferences
import com.example.data.repo.ChatRepository
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.auth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.Date
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

data class BackupExportSummary(
    val localSessions: Int,
    val localMessages: Int,
    val localFiles: Int,
    val cloudChats: Int,
    val cloudMessages: Int
)

data class BackupImportPromptState(
    val localSessionsRestored: Int,
    val localMessagesRestored: Int,
    val localFilesRestored: Int,
    val cloudChats: List<CloudChat>,
    val cloudMessages: List<CloudMessage>,
    val isCloudSignedIn: Boolean,
    val cloudEmail: String?,
    val existingCloudChatsCount: Int
)

class BackupManager(
    private val context: Context,
    private val repository: ChatRepository,
    private val preferences: DevicePreferences
) {
    suspend fun exportBackupToZip(
        destUri: Uri,
        cloudSnapshot: CloudBackupSnapshot?
    ): Result<BackupExportSummary> = withContext(Dispatchers.IO) {
        runCatching {
            val sessions = repository.getAllSessionsOnce()
            val messages = repository.getAllMessagesOnce()
            val prefsJson = preferences.exportAllPreferencesJson()

            val manifest = JSONObject().apply {
                put("format", "mirsal_backup_v2")
                put("exportedAtMs", System.currentTimeMillis())
                put("platform", "ANDROID")
                put("deviceModel", Build.MODEL ?: "Android")
                put("includesCloud", cloudSnapshot != null)
                put("localSessionsCount", sessions.size)
                put("localMessagesCount", messages.size)
                put("cloudChatsCount", cloudSnapshot?.chats?.size ?: 0)
                put("cloudMessagesCount", cloudSnapshot?.messages?.size ?: 0)
            }

            val sessionsArr = JSONArray()
            sessions.forEach { s ->
                sessionsArr.put(JSONObject().apply {
                    put("id", s.id)
                    put("title", s.title)
                    put("subtitle", s.subtitle)
                    put("transportMode", s.transportMode)
                    put("peerHost", s.peerHost ?: "")
                    put("peerPort", s.peerPort ?: -1)
                    put("lastMessagePreview", s.lastMessagePreview)
                    put("lastMessageType", s.lastMessageType)
                    put("lastTimestamp", s.lastTimestamp)
                    put("unreadCount", s.unreadCount)
                    put("isPinned", s.isPinned)
                })
            }

            val attachedFiles = mutableListOf<Pair<String, File>>()
            val usedEntryNames = hashSetOf<String>()
            val messagesArr = JSONArray()
            messages.forEach { m ->
                var archiveRelPath = ""
                val localFile = m.localFilePath?.let(::File)?.takeIf { it.exists() && it.isFile && it.length() <= MAX_SINGLE_FILE_BYTES }
                if (localFile != null) {
                    val baseName = (m.fileName ?: localFile.name)
                        .replace(Regex("[^a-zA-Z0-9._\\-\\u0600-\\u06FF]"), "_")
                        .ifBlank { "file_${m.id}" }
                    var candidate = "local_files/${m.id}_$baseName"
                    var suffix = 1
                    while (candidate in usedEntryNames) {
                        candidate = "local_files/${m.id}_${suffix}_$baseName"
                        suffix++
                    }
                    usedEntryNames += candidate
                    attachedFiles += candidate to localFile
                    archiveRelPath = candidate
                }

                messagesArr.put(JSONObject().apply {
                    put("id", m.id)
                    put("sessionId", m.sessionId)
                    put("sender", m.sender)
                    put("senderName", m.senderName)
                    put("type", m.type)
                    put("textContent", m.textContent)
                    put("fileName", m.fileName ?: "")
                    put("fileSizeBytes", m.fileSizeBytes)
                    put("mimeType", m.mimeType ?: "")
                    put("archiveFilePath", archiveRelPath)
                    put("transferSpeedBytesPerSec", m.transferSpeedBytesPerSec)
                    put("status", m.status)
                    put("timestamp", m.timestamp)
                })
            }

            val cloudChatsArr = JSONArray()
            val cloudMessagesArr = JSONArray()
            val cloudCallsArr = JSONArray()

            cloudSnapshot?.chats?.forEach { c ->
                cloudChatsArr.put(JSONObject().apply {
                    put("id", c.id)
                    put("title", c.title)
                    put("subtitle", c.subtitle)
                    put("pinned", c.pinned)
                    put("muted", c.muted)
                    put("archived", c.archived)
                    put("lastMessagePreview", c.lastMessagePreview)
                    put("lastMessageType", c.lastMessageType)
                    put("lastSenderDevice", c.lastSenderDevice)
                    put("unreadCount", c.unreadCount)
                    put("createdAtMs", c.createdAt?.toDate()?.time ?: 0L)
                    put("updatedAtMs", c.updatedAt?.toDate()?.time ?: 0L)
                })
            }

            cloudSnapshot?.messages?.forEach { msg ->
                cloudMessagesArr.put(JSONObject().apply {
                    put("id", msg.id)
                    put("chatId", msg.chatId)
                    put("senderDevice", msg.senderDevice)
                    put("senderDeviceId", msg.senderDeviceId)
                    put("msgType", msg.msgType)
                    put("textContent", msg.textContent)
                    put("fileName", msg.fileName ?: "")
                    put("mimeType", msg.mimeType ?: "")
                    put("fileSizeBytes", msg.fileSizeBytes)
                    put("payloadBase64", msg.payloadBase64 ?: "")
                    put("replyToId", msg.replyToId ?: "")
                    put("replyToText", msg.replyToText ?: "")
                    put("replyToDevice", msg.replyToDevice ?: "")
                    put("createdAtMs", msg.createdAt?.toDate()?.time ?: 0L)
                    put("updatedAtMs", msg.updatedAt?.toDate()?.time ?: 0L)
                })
            }

            cloudSnapshot?.calls?.forEach { call ->
                cloudCallsArr.put(JSONObject().apply {
                    put("id", call.id)
                    put("chatId", call.chatId)
                    put("chatTitle", call.chatTitle)
                    put("callerDevice", call.callerDevice)
                    put("callerDeviceId", call.callerDeviceId)
                    put("responderDevice", call.responderDevice ?: "")
                    put("status", call.status)
                    put("createdAtMs", call.createdAt?.toDate()?.time ?: 0L)
                })
            }

            context.contentResolver.openOutputStream(destUri)?.use { rawOut ->
                ZipOutputStream(BufferedOutputStream(rawOut)).use { zos ->
                    writeJsonEntry(zos, "manifest.json", manifest.toString(2))
                    writeJsonEntry(zos, "preferences.json", prefsJson.toString(2))
                    writeJsonEntry(zos, "local_sessions.json", sessionsArr.toString(2))
                    writeJsonEntry(zos, "local_messages.json", messagesArr.toString(2))
                    if (cloudSnapshot != null) {
                        writeJsonEntry(zos, "cloud_chats.json", cloudChatsArr.toString(2))
                        writeJsonEntry(zos, "cloud_messages.json", cloudMessagesArr.toString(2))
                        writeJsonEntry(zos, "cloud_calls.json", cloudCallsArr.toString(2))
                    }
                    attachedFiles.forEach { (entryName, file) ->
                        zos.putNextEntry(ZipEntry(entryName))
                        FileInputStream(file).use { fis ->
                            ChatRepository.copyStreamFast(fis, zos)
                        }
                        zos.closeEntry()
                    }
                }
            } ?: error("Unable to open backup destination")

            BackupExportSummary(
                localSessions = sessions.size,
                localMessages = messages.size,
                localFiles = attachedFiles.size,
                cloudChats = cloudSnapshot?.chats?.size ?: 0,
                cloudMessages = cloudSnapshot?.messages?.size ?: 0
            )
        }
    }

    suspend fun inspectAndRestoreLocal(
        srcUri: Uri,
        cloudRepository: CloudSyncRepository?
    ): Result<BackupImportPromptState> = withContext(Dispatchers.IO) {
        runCatching {
            val jsonEntries = mutableMapOf<String, String>()
            val restoredFilesByArchivePath = mutableMapOf<String, File>()
            var restoredFilesCount = 0

            context.contentResolver.openInputStream(srcUri)?.use { rawIn ->
                ZipInputStream(BufferedInputStream(rawIn)).use { zis ->
                    var entry = zis.nextEntry
                    while (entry != null) {
                        val name = entry.name.replace('\\', '/').trimStart('/')
                        val isSafe = !entry.isDirectory &&
                            name.isNotBlank() &&
                            !name.contains('\u0000') &&
                            !name.split('/').any { it == ".." || it == "." }

                        if (isSafe) {
                            if (name.endsWith(".json", ignoreCase = true)) {
                                jsonEntries[name] = readStreamBoundedString(zis, MAX_JSON_ENTRY_BYTES)
                            } else if (name.startsWith("local_files/")) {
                                val fileName = name.substringAfterLast('/')
                                if (fileName.isNotBlank()) {
                                    val dest = repository.createUniqueMediaFile(fileName)
                                    FileOutputStream(dest).use { fos ->
                                        ChatRepository.copyStreamFast(zis, fos)
                                    }
                                    restoredFilesByArchivePath[name] = dest
                                    restoredFilesCount++
                                }
                            }
                        }
                        zis.closeEntry()
                        entry = zis.nextEntry
                    }
                }
            } ?: error("Unable to open backup archive")

            if (jsonEntries.isEmpty()) {
                error("Selected file is not a valid Mirsal backup archive")
            }

            jsonEntries["preferences.json"]?.let { rawPrefs ->
                runCatching { JSONObject(rawPrefs) }.getOrNull()?.let { prefJson ->
                    preferences.importAllPreferencesJson(prefJson)
                }
            }

            val parsedSessions = parseLocalSessions(jsonEntries["local_sessions.json"])
            val parsedMessages = parseLocalMessages(
                jsonEntries["local_messages.json"],
                restoredFilesByArchivePath
            )
            val (sessionsRestored, messagesRestored) = repository.restoreLocalBackupData(
                sessions = parsedSessions,
                messages = parsedMessages
            )

            val cloudChats = parseCloudChats(jsonEntries["cloud_chats.json"])
            val cloudMessages = parseCloudMessages(jsonEntries["cloud_messages.json"])

            val currentUser = Firebase.auth.currentUser
            val existingCloudCount = if (currentUser != null && cloudRepository != null) {
                cloudRepository.fetchCloudBackupSnapshot(currentUser.uid)
                    .getOrNull()?.chats?.size ?: 0
            } else {
                0
            }

            BackupImportPromptState(
                localSessionsRestored = sessionsRestored,
                localMessagesRestored = messagesRestored,
                localFilesRestored = restoredFilesCount,
                cloudChats = cloudChats,
                cloudMessages = cloudMessages,
                isCloudSignedIn = currentUser != null,
                cloudEmail = currentUser?.email,
                existingCloudChatsCount = existingCloudCount
            )
        }
    }

    private fun writeJsonEntry(zos: ZipOutputStream, name: String, content: String) {
        zos.putNextEntry(ZipEntry(name))
        zos.write(content.toByteArray(Charsets.UTF_8))
        zos.closeEntry()
    }

    private fun readStreamBoundedString(input: ZipInputStream, maxBytes: Int): String {
        val baos = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0
        while (true) {
            val read = input.read(buf)
            if (read <= 0) break
            total += read
            if (total > maxBytes) error("Backup JSON entry exceeds maximum allowed size")
            baos.write(buf, 0, read)
        }
        return baos.toString("UTF-8")
    }

    private fun parseLocalSessions(raw: String?): List<ChatSessionEntity> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optString("id").takeIf { it.isNotBlank() } ?: continue
                    val port = o.optInt("peerPort", -1).takeIf { it > 0 }
                    add(
                        ChatSessionEntity(
                            id = id,
                            title = o.optString("title", id).ifBlank { id },
                            subtitle = o.optString("subtitle", ""),
                            transportMode = o.optString("transportMode", TransportMode.WIFI),
                            peerHost = o.optString("peerHost").takeIf { it.isNotBlank() },
                            peerPort = port,
                            lastMessagePreview = o.optString("lastMessagePreview", ""),
                            lastMessageType = o.optString("lastMessageType", MessageType.TEXT),
                            lastTimestamp = o.optLong("lastTimestamp", System.currentTimeMillis()),
                            unreadCount = o.optInt("unreadCount", 0),
                            isPinned = o.optBoolean("isPinned", false)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun parseLocalMessages(
        raw: String?,
        restoredFiles: Map<String, File>
    ): List<ChatMessageEntity> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val sessionId = o.optString("sessionId").takeIf { it.isNotBlank() } ?: continue
                    val archiveRel = o.optString("archiveFilePath")
                    val restoredFile = restoredFiles[archiveRel]
                    add(
                        ChatMessageEntity(
                            id = 0,
                            sessionId = sessionId,
                            sender = o.optString("sender", "ME"),
                            senderName = o.optString("senderName", "Device"),
                            type = o.optString("type", MessageType.TEXT),
                            textContent = o.optString("textContent", ""),
                            fileName = o.optString("fileName").takeIf { it.isNotBlank() },
                            fileSizeBytes = o.optLong("fileSizeBytes", 0L),
                            mimeType = o.optString("mimeType").takeIf { it.isNotBlank() },
                            localFilePath = restoredFile?.absolutePath,
                            transferSpeedBytesPerSec = o.optLong("transferSpeedBytesPerSec", 0L),
                            status = o.optString("status", MessageStatus.SENT),
                            timestamp = o.optLong("timestamp", System.currentTimeMillis())
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun parseCloudChats(raw: String?): List<CloudChat> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optString("id").takeIf { it.isNotBlank() } ?: continue
                    val createdMs = o.optLong("createdAtMs", 0L)
                    val updatedMs = o.optLong("updatedAtMs", 0L)
                    add(
                        CloudChat(
                            id = id,
                            title = o.optString("title", id),
                            subtitle = o.optString("subtitle", ""),
                            pinned = o.optBoolean("pinned", false),
                            muted = o.optBoolean("muted", false),
                            archived = o.optBoolean("archived", false),
                            lastMessagePreview = o.optString("lastMessagePreview", ""),
                            lastMessageType = o.optString("lastMessageType", "TEXT"),
                            lastSenderDevice = o.optString("lastSenderDevice", ""),
                            unreadCount = o.optInt("unreadCount", 0),
                            createdAt = if (createdMs > 0L) Timestamp(Date(createdMs)) else null,
                            updatedAt = if (updatedMs > 0L) Timestamp(Date(updatedMs)) else null
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun parseCloudMessages(raw: String?): List<CloudMessage> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val createdMs = o.optLong("createdAtMs", 0L)
                    val updatedMs = o.optLong("updatedAtMs", 0L)
                    add(
                        CloudMessage(
                            id = o.optString("id", ""),
                            chatId = o.optString("chatId", "general"),
                            senderDevice = o.optString("senderDevice", ""),
                            senderDeviceId = o.optString("senderDeviceId", ""),
                            msgType = o.optString("msgType", "TEXT"),
                            textContent = o.optString("textContent", ""),
                            fileName = o.optString("fileName").takeIf { it.isNotBlank() },
                            mimeType = o.optString("mimeType").takeIf { it.isNotBlank() },
                            fileSizeBytes = o.optLong("fileSizeBytes", 0L),
                            payloadBase64 = o.optString("payloadBase64").takeIf { it.isNotBlank() },
                            replyToId = o.optString("replyToId").takeIf { it.isNotBlank() },
                            replyToText = o.optString("replyToText").takeIf { it.isNotBlank() },
                            replyToDevice = o.optString("replyToDevice").takeIf { it.isNotBlank() },
                            createdAt = if (createdMs > 0L) Timestamp(Date(createdMs)) else null,
                            updatedAt = if (updatedMs > 0L) Timestamp(Date(updatedMs)) else null
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    companion object {
        private const val MAX_JSON_ENTRY_BYTES = 16 * 1024 * 1024 // 16 MB JSON limit
        private const val MAX_SINGLE_FILE_BYTES = 100L * 1024L * 1024L // 100 MB safety cap per attachment in ZIP
    }
}
