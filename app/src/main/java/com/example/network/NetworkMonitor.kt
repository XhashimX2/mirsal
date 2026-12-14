package com.example.network

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.provider.Settings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.net.Inet4Address
import java.net.NetworkInterface

data class DetectedInterface(
    val interfaceName: String,
    val ipAddress: String,
    val category: InterfaceCategory
)

enum class InterfaceCategory {
    WIFI,
    HOTSPOT,
    USB,
    OTHER
}

data class NetworkSnapshot(
    val wifiIp: String? = null,
    val hotspotIp: String? = null,
    val usbIp: String? = null,
    val allInterfaces: List<DetectedInterface> = emptyList(),
    val isWifiConnected: Boolean = false,
    val isPhoneVpnActive: Boolean = false,
    val ignoredVpnInterfaces: List<String> = emptyList()
) {
    val primaryIp: String?
        get() = wifiIp ?: hotspotIp ?: usbIp ?: allInterfaces.firstOrNull()?.ipAddress
}

class NetworkMonitor(private val context: Context) {

    private val _snapshot = MutableStateFlow(NetworkSnapshot())
    val snapshot: StateFlow<NetworkSnapshot> = _snapshot.asStateFlow()

    private val connectivityManager =
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) = refresh()
        override fun onLost(network: Network) = refresh()
        override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) = refresh()
    }

    fun startMonitoring() {
        refresh()
        runCatching {
            connectivityManager.registerDefaultNetworkCallback(networkCallback)
        }
    }

    fun stopMonitoring() {
        runCatching {
            connectivityManager.unregisterNetworkCallback(networkCallback)
        }
    }

    @Suppress("DEPRECATION")
    fun refresh() {
        val detected = mutableListOf<DetectedInterface>()
        val ignoredVpn = mutableListOf<String>()
        var wifiConnected = false
        var vpnActive = false

        runCatching {
            // Check all networks (not just activeNetwork, since activeNetwork becomes VPN when VPN is on!)
            val allNetworks = connectivityManager.allNetworks
            for (net in allNetworks) {
                val caps = connectivityManager.getNetworkCapabilities(net) ?: continue
                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
                    wifiConnected = true
                }
                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) {
                    vpnActive = true
                }
            }
        }

        runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces()
            while (interfaces != null && interfaces.hasMoreElements()) {
                val iface = interfaces.nextElement()
                if (!iface.isUp || iface.isLoopback) continue
                val name = iface.name.lowercase()

                // Explicitly ignore VPN tunnel interfaces (tun0, tap0, wg0, ppp0, tailscale0, etc.)
                if (isVpnInterfaceName(name)) {
                    vpnActive = true
                    ignoredVpn.add(iface.name)
                    continue
                }

                // Skip cellular rmnet / dummy interfaces for local LAN sharing
                if (name.startsWith("rmnet") || name.startsWith("ccmni") ||
                    name.startsWith("pdp") || name.startsWith("dummy") || name.startsWith("lo")
                ) {
                    continue
                }

                val addrs = iface.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        val ip = addr.hostAddress ?: continue
                        val category = classifyInterface(name, ip, wifiConnected)
                        detected.add(DetectedInterface(iface.name, ip, category))
                    }
                }
            }
        }

        val wifiIp = detected.firstOrNull { it.category == InterfaceCategory.WIFI }?.ipAddress
        val hotspotIp = detected.firstOrNull { it.category == InterfaceCategory.HOTSPOT }?.ipAddress
        val usbIp = detected.firstOrNull { it.category == InterfaceCategory.USB }?.ipAddress

        _snapshot.value = NetworkSnapshot(
            wifiIp = wifiIp,
            hotspotIp = hotspotIp,
            usbIp = usbIp,
            allInterfaces = detected,
            isWifiConnected = wifiConnected || wifiIp != null,
            isPhoneVpnActive = vpnActive,
            ignoredVpnInterfaces = ignoredVpn.distinct()
        )
    }

    private fun isVpnInterfaceName(name: String): Boolean {
        return name.startsWith("tun") ||
            name.startsWith("tap") ||
            name.startsWith("ppp") ||
            name.startsWith("wg") ||
            name.startsWith("utun") ||
            name.startsWith("ipsec") ||
            name.startsWith("tailscale") ||
            name.contains("vpn")
    }

    private fun classifyInterface(name: String, ip: String, wifiConnected: Boolean): InterfaceCategory {
        return when {
            name.contains("rndis") || name.contains("usb") || name.contains("ncm") -> InterfaceCategory.USB
            name.startsWith("ap") || name.startsWith("swlan") || name == "wlan1" ||
                ip.startsWith("192.168.43.") || ip.startsWith("192.168.49.") -> InterfaceCategory.HOTSPOT
            name.startsWith("wlan") || name.startsWith("eth") -> {
                if (wifiConnected) InterfaceCategory.WIFI else InterfaceCategory.HOTSPOT
            }
            else -> InterfaceCategory.OTHER
        }
    }

    fun openWifiSettingsIntent(): Intent =
        Intent(Settings.ACTION_WIFI_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun openTetheringSettingsIntent(): Intent =
        Intent(Settings.ACTION_WIRELESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}
