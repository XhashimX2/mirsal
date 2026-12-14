package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.data.db.AppDatabase
import com.example.data.db.TransportMode
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusInfo
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusWarning
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

fun copyTextToClipboard(context: Context, label: String, text: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
}

fun formatTimeShort(timestamp: Long): String {
    val cal = Calendar.getInstance()
    val todayDay = cal.get(Calendar.DAY_OF_YEAR)
    val todayYear = cal.get(Calendar.YEAR)
    cal.timeInMillis = timestamp
    val msgDay = cal.get(Calendar.DAY_OF_YEAR)
    val msgYear = cal.get(Calendar.YEAR)

    return if (todayYear == msgYear && todayDay == msgDay) {
        SimpleDateFormat("HH:mm", Locale.US).format(Date(timestamp))
    } else if (todayYear == msgYear && todayDay - msgDay == 1) {
        "أمس"
    } else {
        SimpleDateFormat("dd/MM", Locale.US).format(Date(timestamp))
    }
}

fun formatClockOnly(timestamp: Long): String =
    SimpleDateFormat("HH:mm", Locale.US).format(Date(timestamp))

@Composable
fun ServerStatusPill(
    isRunning: Boolean,
    port: Int,
    modifier: Modifier = Modifier
) {
    val bgColor = if (isRunning) StatusSuccess.copy(alpha = 0.14f) else StatusError.copy(alpha = 0.14f)
    val dotColor = if (isRunning) StatusSuccess else StatusError
    val label = if (isRunning) "متصل • :$port" else "متوقف"

    Surface(
        color = bgColor,
        shape = RoundedCornerShape(50),
        modifier = modifier
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = dotColor,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
fun SessionAvatar(
    sessionId: String,
    transportMode: String,
    size: Dp = 48.dp
) {
    val (icon, bg, fg) = when {
        sessionId == AppDatabase.SESSION_PC_PORTAL -> Triple(
            Icons.Filled.Computer,
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.onPrimaryContainer
        )
        sessionId == AppDatabase.SESSION_LOCAL_VAULT -> Triple(
            Icons.Filled.Bookmark,
            StatusWarning.copy(alpha = 0.18f),
            Color(0xFFB45309)
        )
        transportMode == TransportMode.USB -> Triple(
            Icons.Filled.Usb,
            StatusInfo.copy(alpha = 0.18f),
            StatusInfo
        )
        transportMode == TransportMode.HOTSPOT -> Triple(
            Icons.Filled.WifiTethering,
            StatusSuccess.copy(alpha = 0.18f),
            StatusSuccess
        )
        transportMode == TransportMode.PEER -> Triple(
            Icons.Filled.PhoneAndroid,
            MaterialTheme.colorScheme.secondaryContainer,
            MaterialTheme.colorScheme.primary
        )
        else -> Triple(
            Icons.Filled.Wifi,
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.primary
        )
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(bg)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = fg,
            modifier = Modifier.size(size * 0.52f)
        )
    }
}

@Composable
fun TransportBadge(mode: String, modifier: Modifier = Modifier) {
    val (label, icon) = when (mode) {
        TransportMode.HOTSPOT -> "نقطة اتصال" to Icons.Filled.WifiTethering
        TransportMode.USB -> "USB" to Icons.Filled.Usb
        TransportMode.LOCAL -> "محلي" to Icons.Filled.Bookmark
        TransportMode.PEER -> "جهاز قريب" to Icons.Filled.PhoneAndroid
        else -> "Wi-Fi" to Icons.Filled.Wifi
    }
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(8.dp),
        modifier = modifier
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(12.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
