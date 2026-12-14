package com.example.network

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.net.HttpURLConnection
import java.net.URL

data class DiscoveredPeer(
    val serviceName: String,
    val displayName: String,
    val host: String,
    val port: Int,
    val lastSeenMs: Long = System.currentTimeMillis()
) {
    val sessionId: String get() = "peer_${host.replace('.', '_')}_$port"
}

class NsdDiscoveryManager(private val context: Context) {

    companion object {
        const val SERVICE_TYPE = "_mirsal._tcp."
    }

    private val nsdManager: NsdManager by lazy {
        context.getSystemService(Context.NSD_SERVICE) as NsdManager
    }

    private val _peers = MutableStateFlow<List<DiscoveredPeer>>(emptyList())
    val peers: StateFlow<List<DiscoveredPeer>> = _peers.asStateFlow()

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private var registrationListener: NsdManager.RegistrationListener? = null
    private var discoveryListener: NsdManager.DiscoveryListener? = null
    private var registeredServiceName: String? = null

    fun registerService(deviceName: String, port: Int) {
        unregisterService()
        val sanitized = deviceName.replace(Regex("[^a-zA-Z0-9\\-_ ]"), "").ifBlank { Build.MODEL }
        val serviceInfo = NsdServiceInfo().apply {
            serviceName = "Mirsal-$sanitized"
            serviceType = SERVICE_TYPE
            setPort(port)
        }
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(info: NsdServiceInfo) {
                registeredServiceName = info.serviceName
            }
            override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {}
            override fun onServiceUnregistered(arg0: NsdServiceInfo) {}
            override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {}
        }
        registrationListener = listener
        runCatching {
            nsdManager.registerService(serviceInfo, NsdManager.PROTOCOL_DNS_SD, listener)
        }
    }

    fun unregisterService() {
        registrationListener?.let { listener ->
            runCatching { nsdManager.unregisterService(listener) }
        }
        registrationListener = null
        registeredServiceName = null
    }

    fun startDiscovery() {
        stopDiscovery()
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(regType: String) {
                _isScanning.value = true
            }

            override fun onServiceFound(service: NsdServiceInfo) {
                if (!service.serviceType.contains("mirsal")) return
                if (service.serviceName == registeredServiceName) return
                resolvePeer(service)
            }

            override fun onServiceLost(service: NsdServiceInfo) {
                _peers.value = _peers.value.filterNot { it.serviceName == service.serviceName }
            }

            override fun onDiscoveryStopped(serviceType: String) {
                _isScanning.value = false
            }

            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                _isScanning.value = false
            }

            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {
                _isScanning.value = false
            }
        }
        discoveryListener = listener
        runCatching {
            nsdManager.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
        }
    }

    @Suppress("DEPRECATION")
    private fun resolvePeer(serviceInfo: NsdServiceInfo) {
        runCatching {
            nsdManager.resolveService(serviceInfo, object : NsdManager.ResolveListener {
                override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {}
                override fun onServiceResolved(resolved: NsdServiceInfo) {
                    val host = resolved.host?.hostAddress ?: return
                    val port = resolved.port
                    val cleanName = resolved.serviceName.removePrefix("Mirsal-").ifBlank { host }
                    val peer = DiscoveredPeer(
                        serviceName = resolved.serviceName,
                        displayName = cleanName,
                        host = host,
                        port = port
                    )
                    val current = _peers.value.filterNot { it.host == host && it.port == port }
                    _peers.value = current + peer
                }
            })
        }
    }

    fun stopDiscovery() {
        discoveryListener?.let { listener ->
            runCatching { nsdManager.stopServiceDiscovery(listener) }
        }
        discoveryListener = null
        _isScanning.value = false
    }

    suspend fun sendTextToPeer(
        host: String,
        port: Int,
        senderName: String,
        text: String,
        targetSessionId: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val url = URL("http://$host:$port/api/messages")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 5000
                readTimeout = 8000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            }
            val payload = JSONObject().apply {
                put("sessionId", targetSessionId)
                put("text", text)
                put("senderName", senderName)
            }.toString().toByteArray(Charsets.UTF_8)
            conn.outputStream.use { it.write(payload) }
            val code = conn.responseCode
            conn.disconnect()
            if (code !in 200..299) error("فشل الإرسال إلى الجهاز ($code)")
        }
    }

    suspend fun sendFileToPeer(
        host: String,
        port: Int,
        senderName: String,
        file: File,
        fileName: String,
        mimeType: String,
        targetSessionId: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val url = URL("http://$host:$port/api/upload")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 6000
                readTimeout = 30000
                doOutput = true
                setChunkedStreamingMode(65536)
                setRequestProperty("Content-Type", "application/octet-stream")
                setRequestProperty("X-File-Name", java.net.URLEncoder.encode(fileName, "UTF-8"))
                setRequestProperty("X-Mime-Type", mimeType)
                setRequestProperty("X-Sender-Name", java.net.URLEncoder.encode(senderName, "UTF-8"))
                setRequestProperty("X-Session-Id", targetSessionId)
            }
            DataOutputStream(conn.outputStream).use { out ->
                FileInputStream(file).use { input ->
                    val buf = ByteArray(65536)
                    while (true) {
                        val r = input.read(buf)
                        if (r <= 0) break
                        out.write(buf, 0, r)
                    }
                    out.flush()
                }
            }
            val code = conn.responseCode
            conn.disconnect()
            if (code !in 200..299) error("فشل إرسال الملف ($code)")
        }
    }
}
