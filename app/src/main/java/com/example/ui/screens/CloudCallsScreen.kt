package com.example.ui.screens

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CallMade
import androidx.compose.material.icons.automirrored.filled.CallMissed
import androidx.compose.material.icons.automirrored.filled.CallReceived
import androidx.compose.material.icons.filled.AddIcCall
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.cloud.CloudCall
import com.example.data.cloud.CloudCallStatus
import com.example.data.cloud.CloudSyncRepository
import com.example.ui.components.BidiText
import com.example.ui.components.ChatAvatarBadge
import com.example.ui.components.ChatVisuals
import com.example.ui.components.defaultChatVisuals
import com.example.ui.components.formatTimeShort
import com.example.ui.theme.LocalObsidianPalette
import com.example.ui.theme.StatusError
import com.example.ui.viewmodel.CloudSyncViewModel
import com.example.ui.viewmodel.CloudUiState
import com.google.firebase.Timestamp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CloudCallsTab(
    viewModel: CloudSyncViewModel,
    chatVisualsMap: Map<String, ChatVisuals> = emptyMap(),
    modifier: Modifier = Modifier
) {
    val palette = LocalObsidianPalette.current
    val calls by viewModel.callsState.collectAsStateWithLifecycle()
    val chatsState by viewModel.chatsState.collectAsStateWithLifecycle()
    val chats = (chatsState as? CloudUiState.Success)?.data.orEmpty()
    var showRingPicker by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = palette.bar,
                    titleContentColor = MaterialTheme.colorScheme.onSurface
                ),
                title = {
                    Column {
                        Text("Calls", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text(
                            "Ring-only alerts across your devices (no voice audio)",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showRingPicker = true },
                containerColor = palette.accent,
                contentColor = palette.onAccent,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.testTag("start_ring_fab")
            ) {
                Icon(Icons.Filled.AddIcCall, contentDescription = "Send ring alert")
            }
        }
    ) { innerPadding ->
        if (calls.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(64.dp)
                            .clip(CircleShape)
                            .background(palette.accentDeep)
                    ) {
                        Icon(Icons.Filled.NotificationsActive, null, tint = palette.accent, modifier = Modifier.size(30.dp))
                    }
                    Text("No ring alerts yet", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        "Tap the Ring button inside any chat or use + below to ring your other signed-in devices.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentPadding = PaddingValues(bottom = 88.dp)
            ) {
                items(calls, key = { it.id }) { call ->
                    val cid = call.chatId.ifBlank { CloudSyncRepository.CHAT_GENERAL }
                    val visuals = chatVisualsMap[cid] ?: defaultChatVisuals(cid)
                    CallHistoryRow(
                        call = call,
                        visuals = visuals,
                        myDeviceId = viewModel.deviceId,
                        onRingAgain = {
                            val targetTitle = call.chatTitle.ifBlank { "Cloud Ring" }
                            viewModel.startRing(cid, targetTitle)
                        }
                    )
                    HorizontalDivider(
                        color = palette.divider.copy(alpha = 0.55f),
                        modifier = Modifier.padding(start = 74.dp, end = 16.dp)
                    )
                }
            }
        }
    }

    if (showRingPicker) {
        AlertDialog(
            onDismissRequest = { showRingPicker = false },
            title = { Text("Ring devices in chat") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (chats.isEmpty()) {
                        TextButton(onClick = {
                            showRingPicker = false
                            viewModel.startRing(CloudSyncRepository.CHAT_GENERAL, "General Cloud")
                        }) {
                            Text("Ring General Cloud")
                        }
                    } else {
                        chats.forEach { chat ->
                            val visuals = chatVisualsMap[chat.id] ?: defaultChatVisuals(chat.id)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        showRingPicker = false
                                        viewModel.startRing(chat.id, chat.title)
                                    }
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                ChatAvatarBadge(visuals = visuals, size = 30.dp)
                                Spacer(modifier = Modifier.width(10.dp))
                                BidiText(chat.title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                                Icon(Icons.Filled.Call, null, tint = palette.accent, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showRingPicker = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun CallHistoryRow(
    call: CloudCall,
    visuals: ChatVisuals,
    myDeviceId: String,
    onRingAgain: () -> Unit
) {
    val palette = LocalObsidianPalette.current
    val isOutgoing = call.callerDeviceId == myDeviceId
    val status = CloudCallStatus.safeParse(call.status)
    val tsMillis = (call.createdAt ?: call.updatedAt ?: Timestamp.now()).toDate().time

    val (dirIcon, tint, statusLabel) = when {
        status == CloudCallStatus.MISSED || status == CloudCallStatus.DECLINED -> Triple(
            Icons.AutoMirrored.Filled.CallMissed,
            StatusError,
            if (status == CloudCallStatus.DECLINED) "Declined" else "Missed"
        )
        isOutgoing -> Triple(
            Icons.AutoMirrored.Filled.CallMade,
            palette.accent,
            when (status) {
                CloudCallStatus.RINGING -> "Ringing…"
                CloudCallStatus.ACKNOWLEDGED -> "Acknowledged by ${call.responderDevice ?: "device"}"
                else -> "Outgoing ring"
            }
        )
        else -> Triple(
            Icons.AutoMirrored.Filled.CallReceived,
            palette.accent,
            when (status) {
                CloudCallStatus.RINGING -> "Ringing now"
                CloudCallStatus.ACKNOWLEDGED -> "Acknowledged"
                else -> "Incoming ring"
            }
        )
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onRingAgain)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ChatAvatarBadge(visuals = visuals, size = 46.dp)
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            BidiText(
                text = call.chatTitle.ifBlank { "Cloud Ring" },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(dirIcon, contentDescription = null, tint = tint, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(5.dp))
                Text(
                    text = "$statusLabel • ${call.callerDevice} • ${formatTimeShort(tsMillis)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        IconButton(onClick = onRingAgain) {
            Icon(Icons.Filled.Call, contentDescription = "Ring again", tint = palette.accent)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CloudDevicesTab(
    viewModel: CloudSyncViewModel,
    modifier: Modifier = Modifier
) {
    val palette = LocalObsidianPalette.current
    val devices by viewModel.devicesState.collectAsStateWithLifecycle()

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = palette.bar,
                    titleContentColor = MaterialTheme.colorScheme.onSurface
                ),
                title = {
                    Column {
                        Text("Linked Devices", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text(
                            "Devices sharing your Fast cloud chats",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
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
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = palette.surfaceVariant),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(palette.accentDeep)
                        ) {
                            Icon(Icons.Filled.Devices, null, tint = palette.accent)
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Quick Ping All Devices", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text(
                                "Send a test ring alert to your other signed-in devices.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(
                            onClick = { viewModel.startRing(CloudSyncRepository.CHAT_GENERAL, "Device Ping") },
                            modifier = Modifier.testTag("ring_all_devices_button")
                        ) {
                            Icon(Icons.Filled.Call, contentDescription = "Ring all", tint = palette.accent)
                        }
                    }
                }
            }

            items(devices, key = { it.id }) { dev ->
                val isCurrent = dev.id == viewModel.deviceId
                val tsMillis = (dev.updatedAt ?: dev.createdAt ?: Timestamp.now()).toDate().time
                Surface(
                    color = palette.bar,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Filled.PhoneAndroid,
                            contentDescription = null,
                            tint = if (isCurrent) palette.accent else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(28.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isCurrent) "${dev.deviceName} (This device)" else dev.deviceName,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = "${dev.platform} • Active ${formatTimeShort(tsMillis)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun CloudRingOverlay(
    incomingRing: CloudCall?,
    outgoingRing: CloudCall?,
    viewModel: CloudSyncViewModel
) {
    val active = incomingRing ?: outgoingRing ?: return
    val isIncoming = incomingRing != null
    val context = LocalContext.current
    val palette = LocalObsidianPalette.current

    val transition = rememberInfiniteTransition(label = "ring_pulse")
    val pulse by transition.animateFloat(
        initialValue = 0.94f,
        targetValue = 1.12f,
        animationSpec = infiniteRepeatable(
            animation = tween(700),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_scale"
    )

    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = false,
            dismissOnClickOutside = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(palette.canvas),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(top = 48.dp)
                ) {
                    Text(
                        text = if (isIncoming) "INCOMING MIRSAL RING" else "RINGING DEVICES…",
                        style = MaterialTheme.typography.labelLarge,
                        color = palette.accent,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    BidiText(
                        text = active.chatTitle.ifBlank { "Cloud Ring" },
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = if (isIncoming) {
                            "From ${active.callerDevice.ifBlank { "Other Device" }} • Ring alert only"
                        } else {
                            "Waiting for another device to acknowledge…"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(140.dp)
                        .scale(pulse)
                        .clip(CircleShape)
                        .background(palette.accent.copy(alpha = 0.22f))
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(104.dp)
                            .clip(CircleShape)
                            .background(palette.accent)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.NotificationsActive,
                            contentDescription = "Ringing",
                            tint = palette.onAccent,
                            modifier = Modifier.size(48.dp)
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 36.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (isIncoming) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            IconButton(
                                onClick = { viewModel.declineRing(context, active) },
                                modifier = Modifier
                                    .size(68.dp)
                                    .clip(CircleShape)
                                    .background(StatusError)
                                    .testTag("ring_decline_button")
                            ) {
                                Icon(Icons.Filled.CallEnd, contentDescription = "Decline", tint = Color.White, modifier = Modifier.size(30.dp))
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            Text("Decline", color = MaterialTheme.colorScheme.onBackground, style = MaterialTheme.typography.labelMedium)
                        }

                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            IconButton(
                                onClick = { viewModel.acknowledgeRing(context, active) },
                                modifier = Modifier
                                    .size(68.dp)
                                    .clip(CircleShape)
                                    .background(palette.accent)
                                    .testTag("ring_ack_button")
                            ) {
                                Icon(Icons.Filled.Check, contentDescription = "Acknowledge", tint = palette.onAccent, modifier = Modifier.size(32.dp))
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            Text("Acknowledge", color = MaterialTheme.colorScheme.onBackground, style = MaterialTheme.typography.labelMedium)
                        }
                    } else {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            IconButton(
                                onClick = { viewModel.endOutgoingRing(active) },
                                modifier = Modifier
                                    .size(68.dp)
                                    .clip(CircleShape)
                                    .background(StatusError)
                                    .testTag("ring_cancel_button")
                            ) {
                                Icon(Icons.Filled.CallEnd, contentDescription = "Cancel ring", tint = Color.White, modifier = Modifier.size(30.dp))
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            Text("Cancel", color = MaterialTheme.colorScheme.onBackground, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }
    }
}
