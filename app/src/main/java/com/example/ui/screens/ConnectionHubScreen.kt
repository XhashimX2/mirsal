package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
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
import com.example.ui.theme.StatusInfo
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusWarning

@Composable
fun ConnectionHubScreen(
    networkSnapshot: NetworkSnapshot,
    serverState: LocalServerState,
    discoveredPeers: List<DiscoveredPeer>,
    isScanning: Boolean,
    onToggleServer: () -> Unit,
    onRefreshNetwork: () -> Unit,
    onOpenPeer: (DiscoveredPeer) -> Unit,
    onOpenWifiSettings: () -> Intent,
    onOpenTetheringSettings: () -> Intent,
    onExportVpnScript: (Uri, Boolean) -> Unit,
    onShareVpnScript: (Boolean, (Intent) -> Unit) -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val port = serverState.port

    var pendingIsWindows by remember { mutableStateOf(true) }
    val saveScriptLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        uri?.let { onExportVpnScript(it, pendingIsWindows) }
    }

    Scaffold(modifier = modifier.fillMaxSize()) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(
                            text = "طرق الاتصال المحلية",
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "اختر الواي فاي المنزلي أو نقطة الاتصال أو USB",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(
                        onClick = onRefreshNetwork,
                        modifier = Modifier.testTag("refresh_network_button")
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = "تحديث الشبكة")
                    }
                }
            }

            // Hero + Server Control Card
            item {
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Image(
                            painter = painterResource(id = R.drawable.img_local_bridge),
                            contentDescription = "الجسر المحلي بين الهاتف والكمبيوتر",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(145.dp)
                                .clip(RoundedCornerShape(16.dp))
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = "خادم مرسال المحلي",
                                        style = MaterialTheme.typography.titleLarge
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    ServerStatusPill(
                                        isRunning = serverState.isRunning,
                                        port = serverState.port
                                    )
                                }
                                val speedStr = ChatRepository.formatSpeed(serverState.lastTransferSpeedBps)
                                if (speedStr.isNotEmpty()) {
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            Icons.Filled.Speed,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = "آخر سرعة نقل مسجلة: $speedStr",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            }
                            Switch(
                                checked = serverState.isRunning,
                                onCheckedChange = { onToggleServer() },
                                modifier = Modifier.testTag("server_power_switch")
                            )
                        }
                    }
                }
            }

            // 0. VPN Safe Mode Card
            item {
                val localhostUrl = "http://127.0.0.1:$port"
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("vpn_safe_mode_card")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        StatusInfo.copy(alpha = 0.12f),
                                        MaterialTheme.colorScheme.surface
                                    )
                                )
                            )
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Shield,
                                    contentDescription = null,
                                    tint = StatusInfo,
                                    modifier = Modifier.size(26.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "وضع الاتصال الآمن مع VPN",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            if (networkSnapshot.isPhoneVpnActive) {
                                Surface(
                                    color = StatusWarning.copy(alpha = 0.18f),
                                    shape = RoundedCornerShape(50)
                                ) {
                                    Text(
                                        text = "VPN نشط بالهاتف",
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
                                    "تم رصد VPN على هاتفك وتجاهل واجهات ($ignored) تلقائياً للحفاظ على دقة عنوان Wi-Fi و Hotspot."
                                } else {
                                    "تم رصد VPN على هاتفك — يواصل التطبيق استخدام واجهات الشبكة المحلية الحقيقية فقط."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = StatusSuccess
                            )
                        }

                        Text(
                            text = "عند تشغيل VPN على الكمبيوتر، قد يمنع كروم فتح عناوين 192.168.x.x. الحل الأسرع والأضمن هو التوصيل بكيبل USB واستخدام رابط Localhost التالي (لا يمر عبر أي VPN):",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = localhostUrl,
                                    style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMonoFamily),
                                    color = StatusInfo,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = {
                                        copyTextToClipboard(context, "Mirsal Localhost URL", localhostUrl)
                                        onShowMessage("تم نسخ رابط Localhost الآمن مع VPN")
                                    },
                                    modifier = Modifier.testTag("copy_localhost_vpn_button")
                                ) {
                                    Icon(Icons.Filled.ContentCopy, contentDescription = "نسخ رابط Localhost")
                                }
                            }
                        }

                        Text(
                            text = "ملف تشغيل بضغطة واحدة للكمبيوتر: صدّر هذا الملف مرة واحدة إلى سطح المكتب؛ عند وصل الكيبل والضغط عليه يفتح كروم فوراً على $localhostUrl بدون كتابة أي أوامر:",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = {
                                    pendingIsWindows = true
                                    saveScriptLauncher.launch("Mirsal-VPN-Bypass.bat")
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("export_vpn_bat_button")
                            ) {
                                Icon(Icons.Filled.SaveAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("حفظ .bat (Windows)")
                            }
                            OutlinedButton(
                                onClick = {
                                    onShareVpnScript(true) { intent ->
                                        context.startActivity(Intent.createChooser(intent, "مشاركة أداة تخطي VPN"))
                                    }
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("share_vpn_bat_button")
                            ) {
                                Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("إرسال للكمبيوتر")
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilledTonalButton(
                                onClick = {
                                    pendingIsWindows = false
                                    saveScriptLauncher.launch("Mirsal-VPN-Bypass.sh")
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Filled.Terminal, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("نسخة Mac / Linux (.sh)")
                            }
                        }

                        Text(
                            text = "💡 للاتصال عبر Wi-Fi مع بقاء VPN الكمبيوتر شغالاً: فعّل خيار «Allow LAN Traffic / السماح بالشبكة المحلية» داخل إعدادات برنامج VPN.",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // 1. Home Wi-Fi Mode
            item {
                val wifiUrl = networkSnapshot.wifiIp?.let { "http://$it:$port" }
                TransportOptionCard(
                    title = "1. الواي فاي المنزلي (Home Wi-Fi)",
                    subtitle = "الأسرع للمنزل والمكتب: صل الهاتف والكمبيوتر بنفس الراوتر ثم افتح الرابط في المتصفح.",
                    icon = Icons.Filled.Wifi,
                    accentColor = MaterialTheme.colorScheme.primary,
                    endpointValue = wifiUrl,
                    unavailableHint = "غير متصل بشبكة Wi-Fi حالياً",
                    actionLabel = "إعدادات Wi-Fi",
                    onActionClick = {
                        runCatching { context.startActivity(onOpenWifiSettings()) }
                    },
                    onCopyClick = { url ->
                        copyTextToClipboard(context, "Wi-Fi URL", url)
                        onShowMessage("تم نسخ رابط Wi-Fi")
                    },
                    onShareClick = { url ->
                        val intent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, url)
                        }
                        context.startActivity(Intent.createChooser(intent, "مشاركة رابط مرسال"))
                    }
                )
            }

            // 2. Hotspot Mode
            item {
                val hotspotUrl = networkSnapshot.hotspotIp?.let { "http://$it:$port" }
                TransportOptionCard(
                    title = "2. نقطة الاتصال (Hotspot / هوت سبوت)",
                    subtitle = "مثالي عند عدم توفر راوتر: شغّل نقطة الاتصال من هاتفك، اربط الكمبيوتر بها، وافتح الرابط.",
                    icon = Icons.Filled.WifiTethering,
                    accentColor = StatusSuccess,
                    endpointValue = hotspotUrl,
                    unavailableHint = "نقطة الاتصال غير مفعّلة (الافتراضي غالباً 192.168.43.1:$port)",
                    actionLabel = "فتح إعدادات نقطة الاتصال",
                    onActionClick = {
                        runCatching { context.startActivity(onOpenTetheringSettings()) }
                    },
                    onCopyClick = { url ->
                        copyTextToClipboard(context, "Hotspot URL", url)
                        onShowMessage("تم نسخ رابط نقطة الاتصال")
                    },
                    onShareClick = null
                )
            }

            // 3. USB Cable Mode (Tethering + ADB Tunnel)
            item {
                val usbUrl = networkSnapshot.usbIp?.let { "http://$it:$port" }
                val adbCmd = "adb forward tcp:$port tcp:$port"
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Filled.Usb,
                                contentDescription = null,
                                tint = StatusInfo,
                                modifier = Modifier.size(26.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = "3. كيبل USB (ربط مباشر بدون واي فاي)",
                                style = MaterialTheme.typography.titleMedium
                            )
                        }
                        Text(
                            text = "الخيار أ: فعّل «ربط USB» من إعدادات الشبكة بالهاتف بعد توصيل الكيبل.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = usbUrl ?: "في انتظار تفعيل ربط USB...",
                                    style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFamily),
                                    color = if (usbUrl != null) StatusInfo else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f)
                                )
                                if (usbUrl != null) {
                                    IconButton(onClick = {
                                        copyTextToClipboard(context, "USB URL", usbUrl)
                                        onShowMessage("تم نسخ رابط USB")
                                    }) {
                                        Icon(Icons.Filled.ContentCopy, contentDescription = "نسخ")
                                    }
                                }
                            }
                        }

                        Text(
                            text = "الخيار ب (نفق ADB عبر الكيبل): نفّذ الأمر التالي على الكمبيوتر ثم افتح http://localhost:$port",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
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
                                        onShowMessage("تم نسخ أمر ADB")
                                    },
                                    modifier = Modifier.testTag("copy_adb_button")
                                ) {
                                    Icon(Icons.Filled.ContentCopy, contentDescription = "نسخ أمر ADB")
                                }
                            }
                        }

                        OutlinedButton(
                            onClick = {
                                runCatching { context.startActivity(onOpenTetheringSettings()) }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Filled.Settings, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("فتح إعدادات ربط USB ونقطة الاتصال")
                        }
                    }
                }
            }

            // 4. Nearby Mirsal Android Devices
            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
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
                                Icon(
                                    Icons.Filled.Devices,
                                    contentDescription = null,
                                    tint = StatusWarning,
                                    modifier = Modifier.size(24.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = "4. أجهزة مرسال القريبة (هاتف ↔ هاتف)",
                                    style = MaterialTheme.typography.titleMedium
                                )
                            }
                            FilledTonalButton(
                                onClick = onRefreshNetwork,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                            ) {
                                Text(if (isScanning) "جاري البحث…" else "بحث")
                            }
                        }

                        if (discoveredPeers.isEmpty()) {
                            Text(
                                text = "افتح تطبيق مرسال على هاتف آخر متصل بنفس الواي فاي أو نقطة الاتصال ليظهر هنا تلقائياً.",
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
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)),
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
                            Text(
                                text = "${peer.host}:${peer.port}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Button(onClick = { onOpenPeer(peer) }) {
                            Text("فتح المحادثة")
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
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, contentDescription = null, tint = accentColor, modifier = Modifier.size(26.dp))
                Spacer(modifier = Modifier.width(10.dp))
                Text(text = title, style = MaterialTheme.typography.titleMedium)
            }
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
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
                                Icon(Icons.Filled.ContentCopy, contentDescription = "نسخ")
                            }
                            if (onShareClick != null) {
                                IconButton(onClick = { onShareClick(endpointValue) }) {
                                    Icon(Icons.Filled.Share, contentDescription = "مشاركة")
                                }
                            }
                        }
                    }
                }
            }

            OutlinedButton(
                onClick = onActionClick,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(actionLabel)
            }
        }
    }
}
