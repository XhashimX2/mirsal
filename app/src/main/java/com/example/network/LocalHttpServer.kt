package com.example.network

import android.content.Context
import com.example.apk.ApkExporter
import com.example.data.db.AppDatabase
import com.example.data.db.ChatMessageEntity
import com.example.data.db.MessageSender
import com.example.data.repo.ChatRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.util.Locale
import kotlin.math.max

data class LocalServerState(
    val isRunning: Boolean = false,
    val port: Int = 8080,
    val lastTransferSpeedBps: Long = 0L,
    val activeRequests: Int = 0,
    val errorMessage: String? = null
)

class LocalHttpServer(
    private val context: Context,
    private val repository: ChatRepository,
    private val apkExporter: ApkExporter
) {
    private val _state = MutableStateFlow(LocalServerState())
    val state: StateFlow<LocalServerState> = _state.asStateFlow()

    private var serverScope: CoroutineScope? = null
    private var acceptJob: Job? = null
    private var serverSocket: ServerSocket? = null
    private var currentDeviceName: String = "Mirsal"

    fun updateDeviceName(name: String) {
        currentDeviceName = name
    }

    fun start(port: Int, deviceName: String) {
        if (_state.value.isRunning && _state.value.port == port) {
            currentDeviceName = deviceName
            return
        }
        stop()
        currentDeviceName = deviceName
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        serverScope = scope
        acceptJob = scope.launch {
            var boundPort = port
            var socket: ServerSocket? = null
            for (candidate in listOf(port, port + 1, port + 2, 0)) {
                try {
                    socket = ServerSocket().apply {
                        reuseAddress = true
                        receiveBufferSize = 262144
                        bind(InetSocketAddress("0.0.0.0", candidate), 64)
                    }
                    boundPort = socket.localPort
                    break
                } catch (_: Exception) {
                    runCatching { socket?.close() }
                    socket = null
                }
            }

            if (socket == null) {
                _state.value = LocalServerState(
                    isRunning = false,
                    port = port,
                    errorMessage = "تعذر تشغيل الخادم على المنفذ $port"
                )
                return@launch
            }

            serverSocket = socket
            _state.value = LocalServerState(isRunning = true, port = boundPort, errorMessage = null)

            while (isActive && !socket.isClosed) {
                try {
                    val client = socket.accept().apply {
                        tcpNoDelay = true
                        sendBufferSize = 262144
                        receiveBufferSize = 262144
                        soTimeout = 60_000
                    }
                    launch { handleClient(client) }
                } catch (_: Exception) {
                    if (socket.isClosed) break
                }
            }
        }
    }

    fun stop() {
        runCatching { serverSocket?.close() }
        serverSocket = null
        acceptJob?.cancel()
        acceptJob = null
        serverScope?.cancel()
        serverScope = null
        _state.value = _state.value.copy(isRunning = false, activeRequests = 0)
    }

    private suspend fun handleClient(socket: Socket) {
        _state.value = _state.value.copy(activeRequests = _state.value.activeRequests + 1)
        try {
            socket.use { sock ->
                val input = BufferedInputStream(sock.getInputStream(), 65536)
                val output = BufferedOutputStream(sock.getOutputStream(), 65536)

                val rawHeader = readHttpHeaders(input) ?: return
                val lines = rawHeader.split("\r\n")
                if (lines.isEmpty()) return
                val requestLine = lines[0].split(" ")
                if (requestLine.size < 2) return

                val method = requestLine[0].uppercase(Locale.US)
                val fullTarget = requestLine[1]
                val path = fullTarget.substringBefore('?')
                val query = fullTarget.substringAfter('?', "")

                val headers = mutableMapOf<String, String>()
                for (i in 1 until lines.size) {
                    val idx = lines[i].indexOf(':')
                    if (idx > 0) {
                        val k = lines[i].substring(0, idx).trim().lowercase(Locale.US)
                        val v = lines[i].substring(idx + 1).trim()
                        headers[k] = v
                    }
                }

                when {
                    method == "OPTIONS" -> sendSimpleResponse(output, 204, "No Content", "text/plain", ByteArray(0))
                    method == "GET" && path == "/" -> {
                        val html = WebPortalHtml.render(currentDeviceName, _state.value.port)
                            .toByteArray(Charsets.UTF_8)
                        sendSimpleResponse(output, 200, "OK", "text/html; charset=utf-8", html)
                    }
                    method == "GET" && path == "/api/info" -> {
                        val apkInfo = apkExporter.getApkInfo()
                        val json = JSONObject().apply {
                            put("deviceName", currentDeviceName)
                            put("port", _state.value.port)
                            put("versionName", apkInfo.versionName)
                            put("apkSizeBytes", apkInfo.sizeBytes)
                        }.toString().toByteArray(Charsets.UTF_8)
                        sendSimpleResponse(output, 200, "OK", "application/json; charset=utf-8", json)
                    }
                    method == "GET" && path == "/api/messages" -> {
                        val params = parseQueryParams(query)
                        val sessionId = params["sessionId"] ?: AppDatabase.SESSION_PC_PORTAL
                        val sinceId = params["since"]?.toLongOrNull() ?: 0L
                        val items = if (sinceId > 0L) {
                            repository.getMessagesSince(sessionId, sinceId)
                        } else {
                            repository.getRecentMessages(sessionId, 120)
                        }
                        val arr = JSONArray()
                        items.forEach { arr.put(messageToJson(it)) }
                        sendSimpleResponse(
                            output,
                            200,
                            "OK",
                            "application/json; charset=utf-8",
                            arr.toString().toByteArray(Charsets.UTF_8)
                        )
                    }
                    method == "POST" && path == "/api/messages" -> {
                        val bodyBytes = readRequestBodyBytes(input, headers)
                        val json = JSONObject(String(bodyBytes, Charsets.UTF_8))
                        val sessionId = json.optString("sessionId", AppDatabase.SESSION_PC_PORTAL)
                            .ifBlank { AppDatabase.SESSION_PC_PORTAL }
                        val text = json.optString("text", "").trim()
                        val senderName = json.optString("senderName", "متصفح الكمبيوتر").ifBlank { "متصفح الكمبيوتر" }
                        if (text.isNotEmpty()) {
                            if (sessionId != AppDatabase.SESSION_PC_PORTAL &&
                                sessionId != AppDatabase.SESSION_LOCAL_VAULT &&
                                repository.getSessionById(sessionId) == null
                            ) {
                                repository.upsertPeerSession(
                                    sessionId = sessionId,
                                    title = senderName,
                                    subtitle = "جهاز متصل محلياً",
                                    transportMode = com.example.data.db.TransportMode.PEER,
                                    peerHost = sock.inetAddress?.hostAddress,
                                    peerPort = null
                                )
                            }
                            repository.sendTextMessage(
                                sessionId = sessionId,
                                text = text,
                                sender = MessageSender.PEER,
                                senderName = senderName,
                                incrementUnread = true
                            )
                        }
                        val okJson = JSONObject().put("status", "ok").toString().toByteArray(Charsets.UTF_8)
                        sendSimpleResponse(output, 200, "OK", "application/json; charset=utf-8", okJson)
                    }
                    method == "POST" && path == "/api/upload" -> {
                        handleFileUpload(input, output, headers, sock.inetAddress?.hostAddress)
                    }
                    method == "GET" && path.startsWith("/api/files/") -> {
                        val msgId = path.removePrefix("/api/files/").toLongOrNull()
                        val msg = msgId?.let { repository.getMessageById(it) }
                        val file = msg?.localFilePath?.let { File(it) }
                        if (msg == null || file == null || !file.exists()) {
                            sendSimpleResponse(output, 404, "Not Found", "text/plain; charset=utf-8", "File not found".toByteArray())
                        } else {
                            val mime = msg.mimeType ?: "application/octet-stream"
                            val disposition = if (mime.startsWith("image/")) "inline" else "attachment"
                            streamFileResponse(output, file, mime, msg.fileName ?: file.name, disposition)
                        }
                    }
                    method == "GET" && (path == "/download/mirsal.apk" || path == "/apk") -> {
                        val apkInfo = apkExporter.getApkInfo()
                        val apkFile = File(apkInfo.sourcePath)
                        if (apkFile.exists()) {
                            streamFileResponse(
                                output,
                                apkFile,
                                "application/vnd.android.package-archive",
                                apkInfo.suggestedFileName,
                                "attachment"
                            )
                        } else {
                            sendSimpleResponse(output, 404, "Not Found", "text/plain", ByteArray(0))
                        }
                    }
                    method == "GET" && path == "/download/Mirsal-VPN-Bypass.bat" -> {
                        val script = VpnBypassScriptGenerator.generateWindowsBatch(_state.value.port)
                            .toByteArray(Charsets.UTF_8)
                        sendAttachmentBytes(
                            output,
                            "application/octet-stream",
                            VpnBypassScriptGenerator.windowsBatchFilename(),
                            script
                        )
                    }
                    method == "GET" && path == "/download/Mirsal-VPN-Bypass.sh" -> {
                        val script = VpnBypassScriptGenerator.generateUnixShell(_state.value.port)
                            .toByteArray(Charsets.UTF_8)
                        sendAttachmentBytes(
                            output,
                            "text/x-shellscript; charset=utf-8",
                            VpnBypassScriptGenerator.unixShellFilename(),
                            script
                        )
                    }
                    else -> {
                        sendSimpleResponse(output, 404, "Not Found", "text/plain; charset=utf-8", "Not found".toByteArray())
                    }
                }
            }
        } catch (_: Exception) {
            // Connection reset or client disconnected mid-transfer
        } finally {
            _state.value = _state.value.copy(activeRequests = (_state.value.activeRequests - 1).coerceAtLeast(0))
        }
    }

    private suspend fun handleFileUpload(
        input: BufferedInputStream,
        output: BufferedOutputStream,
        headers: Map<String, String>,
        remoteIp: String?
    ) {
        val rawName = headers["x-file-name"]?.let {
            runCatching { URLDecoder.decode(it, "UTF-8") }.getOrDefault(it)
        } ?: "upload_${System.currentTimeMillis()}"
        val mime = headers["x-mime-type"] ?: ChatRepository.guessMimeType(rawName)
        val sessionId = headers["x-session-id"]?.ifBlank { AppDatabase.SESSION_PC_PORTAL }
            ?: AppDatabase.SESSION_PC_PORTAL
        val senderName = headers["x-sender-name"]?.let {
            runCatching { URLDecoder.decode(it, "UTF-8") }.getOrDefault(it)
        }?.ifBlank { "متصفح الكمبيوتر" } ?: "متصفح الكمبيوتر"

        val destFile = repository.createUniqueMediaFile(rawName)
        val startNanos = System.nanoTime()
        var writtenBytes = 0L

        FileOutputStream(destFile).use { fos ->
            val transferEnc = headers["transfer-encoding"]?.lowercase(Locale.US)
            if (transferEnc == "chunked") {
                writtenBytes = copyChunkedBody(input, fos)
            } else {
                val contentLength = headers["content-length"]?.toLongOrNull() ?: 0L
                writtenBytes = copyFixedLength(input, fos, contentLength)
            }
            fos.flush()
        }

        val elapsedSec = max((System.nanoTime() - startNanos) / 1_000_000_000.0, 0.001)
        val speedBps = (writtenBytes / elapsedSec).toLong()
        _state.value = _state.value.copy(lastTransferSpeedBps = speedBps)

        if (sessionId != AppDatabase.SESSION_PC_PORTAL &&
            sessionId != AppDatabase.SESSION_LOCAL_VAULT &&
            repository.getSessionById(sessionId) == null
        ) {
            repository.upsertPeerSession(
                sessionId = sessionId,
                title = senderName,
                subtitle = "جهاز متصل محلياً",
                transportMode = com.example.data.db.TransportMode.PEER,
                peerHost = remoteIp,
                peerPort = null
            )
        }

        val saved = repository.saveStreamedFileMessage(
            sessionId = sessionId,
            fileName = rawName,
            mimeType = mime,
            destFile = destFile,
            fileSize = writtenBytes,
            speedBps = speedBps,
            sender = MessageSender.PEER,
            senderName = senderName
        )

        val okJson = messageToJson(saved).toString().toByteArray(Charsets.UTF_8)
        sendSimpleResponse(output, 200, "OK", "application/json; charset=utf-8", okJson)
    }

    private fun readHttpHeaders(input: InputStream): String? {
        val baos = ByteArrayOutputStream(1024)
        var state = 0
        while (baos.size() < 32768) {
            val b = input.read()
            if (b == -1) return null
            baos.write(b)
            state = when (state) {
                0 -> if (b == '\r'.code) 1 else 0
                1 -> if (b == '\n'.code) 2 else if (b == '\r'.code) 1 else 0
                2 -> if (b == '\r'.code) 3 else 0
                3 -> if (b == '\n'.code) 4 else 0
                else -> 0
            }
            if (state == 4) break
        }
        return String(baos.toByteArray(), Charsets.ISO_8859_1).trimEnd('\r', '\n')
    }

    private fun readRequestBodyBytes(input: InputStream, headers: Map<String, String>): ByteArray {
        val baos = ByteArrayOutputStream()
        if (headers["transfer-encoding"]?.lowercase(Locale.US) == "chunked") {
            copyChunkedBody(input, baos)
        } else {
            val len = headers["content-length"]?.toLongOrNull() ?: 0L
            copyFixedLength(input, baos, len.coerceAtMost(2_000_000L))
        }
        return baos.toByteArray()
    }

    private fun copyFixedLength(input: InputStream, output: OutputStream, length: Long): Long {
        if (length <= 0L) return 0L
        val buf = ByteArray(65536)
        var remaining = length
        var total = 0L
        while (remaining > 0L) {
            val toRead = minOf(buf.size.toLong(), remaining).toInt()
            val read = input.read(buf, 0, toRead)
            if (read <= 0) break
            output.write(buf, 0, read)
            remaining -= read
            total += read
        }
        return total
    }

    private fun copyChunkedBody(input: InputStream, output: OutputStream): Long {
        var total = 0L
        val buf = ByteArray(65536)
        while (true) {
            val line = readAsciiLine(input) ?: break
            val sizeHex = line.substringBefore(';').trim()
            if (sizeHex.isEmpty()) continue
            val chunkSize = sizeHex.toIntOrNull(16) ?: break
            if (chunkSize == 0) {
                readAsciiLine(input) // trailing CRLF
                break
            }
            var rem = chunkSize
            while (rem > 0) {
                val read = input.read(buf, 0, minOf(buf.size, rem))
                if (read <= 0) break
                output.write(buf, 0, read)
                rem -= read
                total += read
            }
            readAsciiLine(input) // CRLF after chunk
        }
        return total
    }

    private fun readAsciiLine(input: InputStream): String? {
        val sb = StringBuilder()
        while (true) {
            val b = input.read()
            if (b == -1) return if (sb.isEmpty()) null else sb.toString()
            if (b == '\n'.code) break
            if (b != '\r'.code) sb.append(b.toChar())
        }
        return sb.toString()
    }

    private fun sendSimpleResponse(
        output: OutputStream,
        code: Int,
        reason: String,
        contentType: String,
        body: ByteArray
    ) {
        val header = buildString {
            append("HTTP/1.1 $code $reason\r\n")
            append("Content-Type: $contentType\r\n")
            append("Content-Length: ${body.size}\r\n")
            append("Access-Control-Allow-Origin: *\r\n")
            append("Access-Control-Allow-Headers: Content-Type, X-File-Name, X-Mime-Type, X-Session-Id, X-Sender-Name\r\n")
            append("Access-Control-Allow-Methods: GET, POST, OPTIONS\r\n")
            append("Connection: close\r\n\r\n")
        }.toByteArray(Charsets.ISO_8859_1)
        output.write(header)
        if (body.isNotEmpty()) output.write(body)
        output.flush()
    }

    private fun sendAttachmentBytes(
        output: OutputStream,
        contentType: String,
        fileName: String,
        body: ByteArray
    ) {
        val header = buildString {
            append("HTTP/1.1 200 OK\r\n")
            append("Content-Type: $contentType\r\n")
            append("Content-Length: ${body.size}\r\n")
            append("Content-Disposition: attachment; filename=\"$fileName\"\r\n")
            append("Access-Control-Allow-Origin: *\r\n")
            append("Connection: close\r\n\r\n")
        }.toByteArray(Charsets.ISO_8859_1)
        output.write(header)
        if (body.isNotEmpty()) output.write(body)
        output.flush()
    }

    private fun streamFileResponse(
        output: OutputStream,
        file: File,
        contentType: String,
        fileName: String,
        disposition: String
    ) {
        val len = file.length()
        val encodedName = java.net.URLEncoder.encode(fileName, "UTF-8").replace("+", "%20")
        val header = buildString {
            append("HTTP/1.1 200 OK\r\n")
            append("Content-Type: $contentType\r\n")
            append("Content-Length: $len\r\n")
            append("Content-Disposition: $disposition; filename*=UTF-8''$encodedName\r\n")
            append("Access-Control-Allow-Origin: *\r\n")
            append("Connection: close\r\n\r\n")
        }.toByteArray(Charsets.ISO_8859_1)
        output.write(header)
        val startNanos = System.nanoTime()
        FileInputStream(file).use { fis ->
            ChatRepository.copyStreamFast(fis, output)
        }
        val elapsedSec = max((System.nanoTime() - startNanos) / 1_000_000_000.0, 0.001)
        val speedBps = (len / elapsedSec).toLong()
        if (len > 4096) {
            _state.value = _state.value.copy(lastTransferSpeedBps = speedBps)
        }
    }

    private fun messageToJson(msg: ChatMessageEntity): JSONObject = JSONObject().apply {
        put("id", msg.id)
        put("sessionId", msg.sessionId)
        put("sender", msg.sender)
        put("senderName", msg.senderName)
        put("type", msg.type)
        put("textContent", msg.textContent)
        put("fileName", msg.fileName ?: "")
        put("fileSizeBytes", msg.fileSizeBytes)
        put("mimeType", msg.mimeType ?: "")
        put("speedLabel", ChatRepository.formatSpeed(msg.transferSpeedBytesPerSec))
        put("timestamp", msg.timestamp)
    }

    private fun parseQueryParams(query: String): Map<String, String> {
        if (query.isBlank()) return emptyMap()
        return query.split('&').mapNotNull { pair ->
            val idx = pair.indexOf('=')
            if (idx <= 0) null
            else {
                val k = URLDecoder.decode(pair.substring(0, idx), "UTF-8")
                val v = URLDecoder.decode(pair.substring(idx + 1), "UTF-8")
                k to v
            }
        }.toMap()
    }
}
