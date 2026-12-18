package com.example.ui.screens

import android.content.Intent
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.repo.ChatRepository
import com.example.network.DiscoveredPeer
import com.example.network.LocalServerState
import com.example.network.NetworkSnapshot
import com.example.ui.components.ServerStatusPill
import com.example.ui.components.copyTextToClipboard
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalObsidianPalette
import com.example.ui.theme.StatusInfo
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusWarning

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConnectionHubScreen(
    networkSnapshot: NetworkSnapshot,
    serverState: LocalServerState,
    discoveredPeers: List<DiscoveredPeer>,
    isScanning: Boolean,
    onBack: (() -> Unit)? = null,
    onToggleServer: () -> Unit,
    onRefreshNetwork: () -> Unit,
    onOpenPeer: (DiscoveredPeer) -> Unit,
    onOpenFolderSync: () -> Unit,
    onOpenWifiSettings: () -> Intent,
    onOpenTetheringSettings: () -> Intent,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val palette = LocalObsidianPalette.current
    val port = serverState.port

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = palette.bar,
                    titleContentColor = MaterialTheme.colorScheme.onSurface
                ),
                navigationIcon = {
                    if (onBack != null) {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                    }
                },
                title = {
                    Column {
                        Text("Local Connection Hub", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text(
                            "Offline Wi-Fi, Hotspot & USB transfer options",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    IconButton(onClick = onRefreshNetwork, modifier = Modifier.testTag("refresh_network_button")) {
                        Icon(Icons.Filled.Refresh, contentDescription = "Refresh network")
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = palette.bar),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Image(
                            painter = painterResource(id = R.drawable.img_local_bridge),
                            contentDescription = "Local transfer bridge",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(145.dp)
                                .clip(RoundedCornerShape(14.dp))
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("Local Server", style = MaterialTheme.typography.titleLarge)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    ServerStatusPill(isRunning = serverState.isRunning, port = serverState.port)
                                }
                                val speedStr = ChatRepository.formatSpeed(serverState.lastTransferSpeedBps)
                                if (speedStr.isNotEmpty()) {
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Filled.Speed, contentDescription = null, tint = palette.accent, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Last speed: $speedStr", style = MaterialTheme.typography.labelMedium, color = palette.accent)
                                    }
                                }
                            }
                            Switch(
                                checked = serverState.isRunning,
                                onCheckedChange = { onToggleServer() },
                                modifier = Modifier.testTag("server_power_switch")
                            )
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        Button(
                            onClick = onOpenFolderSync,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = palette.accent,
                                contentColor = palette.onAccent
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("hub_open_folder_sync_button")
                        ) {
                            Icon(Icons.Filled.Sync, null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Open Local Folder Sync Manager", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            item {
                val localhostEndpoint = "127.0.0.1:$port"
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = palette.bar),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("vpn_safe_mode_card")
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                Icon(Icons.Filled.Shield, contentDescription = null, tint = StatusInfo, modifier = Modifier.size(24.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("VPN-Safe Mode", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            }
                            if (networkSnapshot.isPhoneVpnActive) {
                                Surface(color = StatusWarning.copy(alpha = 0.18f), shape = RoundedCornerShape(50)) {
                                    Text(
                                        text = "Phone VPN Active",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = StatusWarning,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }

                        if (networkSnapshot.isPhoneVpnActive) {
                            val ignored = networkSnapshot.ignoredVpnInterfaces.joinToString(", ")
                            Text(
                                text = if (ignored.isNotEmpty()) {
                                    "VPN interfaces ($ignored) are ignored automatically so Wi-Fi and Hotspot IPs remain accurate."
                                } else {
                                    "Phone VPN detected — Fast uses real LAN interfaces only."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = StatusSuccess
                            )
                        }

                        Text(
                            text = "If a desktop VPN blocks LAN traffic, use USB ADB forwarding with localhost:",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Surface(
                            color = palette.surfaceVariant,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = localhostEndpoint,
                                    style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMonoFamily),
                                    color = StatusInfo,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = {
                                        copyTextToClipboard(context, "Fast Localhost", "127.0.0.1")
                                        onShowMessage("Copied localhost (127.0.0.1)")
                                    },
                                    modifier = Modifier.testTag("copy_localhost_vpn_button")
                                ) {
                                    Icon(Icons.Filled.ContentCopy, contentDescription = "Copy 127.0.0.1")
                                }
                            }
                        }
                    }
                }
            }

            item {
                val wifiIp = networkSnapshot.wifiIp
                val wifiDisplay = wifiIp?.let { "$it  (Port: $port)" }
                TransportOptionCard(
                    title = "1. Home Wi-Fi",
                    subtitle = "Connect both devices to the same router and use the IP below.",
                    icon = Icons.Filled.Wifi,
                    accentColor = palette.accent,
                    endpointValue = wifiDisplay,
                    unavailableHint = "Not connected to Wi-Fi",
                    actionLabel = "Wi-Fi Settings",
                    onActionClick = { runCatching { context.startActivity(onOpenWifiSettings()) } },
                    onCopyClick = {
                        if (wifiIp != null) {
                            copyTextToClipboard(context, "Wi-Fi IP", wifiIp)
                            onShowMessage("Copied Wi-Fi IP: $wifiIp")
                        }
                    },
                    onShareClick = wifiIp?.let { ip ->
                        {
                            val intent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, "Fast Host: $ip\nPort: $port")
                            }
                            context.startActivity(Intent.createChooser(intent, "Share local connection"))
                        }
                    }
                )
            }

            item {
                val hotspotIp = networkSnapshot.hotspotIp
                val hotspotDisplay = hotspotIp?.let { "$it  (Port: $port)" }
                TransportOptionCard(
                    title = "2. Mobile Hotspot",
                    subtitle = "Enable your phone Hotspot and connect the other device directly.",
                    icon = Icons.Filled.WifiTethering,
                    accentColor = StatusSuccess,
                    endpointValue = hotspotDisplay,
                    unavailableHint = "Hotspot inactive (usually 192.168.43.1:$port)",
                    actionLabel = "Hotspot Settings",
                    onActionClick = { runCatching { context.startActivity(onOpenTetheringSettings()) } },
                    onCopyClick = {
                        if (hotspotIp != null) {
                            copyTextToClipboard(context, "Hotspot IP", hotspotIp)
                            onShowMessage("Copied Hotspot IP: $hotspotIp")
                        }
                    },
                    onShareClick = null
                )
            }

            item {
                val usbIp = networkSnapshot.usbIp
                val usbDisplay = usbIp?.let { "$it  (Port: $port)" }
                val adbCmd = "adb forward tcp:$port tcp:$port"
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = palette.bar),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Usb, contentDescription = null, tint = StatusInfo, modifier = Modifier.size(24.dp))
                            Spacer(modifier = Modifier.width(10.dp))
                            Text("3. USB Cable (Tethering / ADB)", style = MaterialTheme.typography.titleMedium)
                        }
                        Surface(
                            color = palette.surfaceVariant,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = usbDisplay ?: "Waiting for USB tethering…",
                                    style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFamily),
                                    color = if (usbDisplay != null) StatusInfo else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f)
                                )
                                if (usbIp != null) {
                                    IconButton(onClick = {
                                        copyTextToClipboard(context, "USB IP", usbIp)
                                        onShowMessage("Copied USB IP: $usbIp")
                                    }) {
                                        Icon(Icons.Filled.ContentCopy, contentDescription = "Copy")
                                    }
                                }
                            }
                        }

                        Surface(
                            color = palette.surfaceVariant,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = adbCmd,
                                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFamily),
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = {
                                        copyTextToClipboard(context, "ADB Command", adbCmd)
                                        onShowMessage("Copied ADB command")
                                    },
                                    modifier = Modifier.testTag("copy_adb_button")
                                ) {
                                    Icon(Icons.Filled.ContentCopy, contentDescription = "Copy ADB command")
                                }
                            }
                        }

                        OutlinedButton(
                            onClick = { runCatching { context.startActivity(onOpenTetheringSettings()) } },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Filled.Settings, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Open USB & Tethering Settings")
                        }
                    }
                }
            }

            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = palette.bar),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.Devices, contentDescription = null, tint = StatusWarning, modifier = Modifier.size(24.dp))
                                Spacer(modifier = Modifier.width(10.dp))
                                Text("4. Nearby Fast Phones", style = MaterialTheme.typography.titleMedium)
                            }
                            FilledTonalButton(onClick = onRefreshNetwork, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)) {
                                Text(if (isScanning) "Scanning…" else "Scan")
                            }
                        }
                        if (discoveredPeers.isEmpty()) {
                            Text(
                                text = "Open Fast with Local Server active on another phone on the same Wi-Fi or Hotspot to see it here.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            items(discoveredPeers, key = { it.sessionId }) { peer ->
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = palette.surfaceVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenPeer(peer) }
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(text = peer.displayName, style = MaterialTheme.typography.titleMedium)
                            Text(text = "${peer.host}:${peer.port}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Button(onClick = { onOpenPeer(peer) }) {
                            Text("Open")
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun TransportOptionCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accentColor: Color,
    endpointValue: String?,
    unavailableHint: String,
    actionLabel: String,
    onActionClick: () -> Unit,
    onCopyClick: (String) -> Unit,
    onShareClick: ((String) -> Unit)?
) {
    val palette = LocalObsidianPalette.current
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = palette.bar),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, contentDescription = null, tint = accentColor, modifier = Modifier.size(24.dp))
                Spacer(modifier = Modifier.width(10.dp))
                Text(text = title, style = MaterialTheme.typography.titleMedium)
            }
            Text(text = subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Surface(
                color = palette.surfaceVariant,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = endpointValue ?: unavailableHint,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontFamily = if (endpointValue != null) JetBrainsMonoFamily else MaterialTheme.typography.bodyMedium.fontFamily
                        ),
                        color = if (endpointValue != null) accentColor else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    if (endpointValue != null) {
                        Row {
                            IconButton(onClick = { onCopyClick(endpointValue) }) {
                                Icon(Icons.Filled.ContentCopy, contentDescription = "Copy")
                            }
                            if (onShareClick != null) {
                                IconButton(onClick = { onShareClick(endpointValue) }) {
                                    Icon(Icons.Filled.Share, contentDescription = "Share")
                                }
                            }
                        }
                    }
                }
            }
            OutlinedButton(onClick = onActionClick, modifier = Modifier.fillMaxWidth()) {
                Text(actionLabel)
            }
        }
    }
}
