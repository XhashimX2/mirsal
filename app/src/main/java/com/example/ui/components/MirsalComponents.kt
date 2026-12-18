package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.db.AppDatabase
import com.example.data.db.TransportMode
import com.example.ui.theme.LocalObsidianPalette
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusInfo
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusWarning
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs

data class ChatVisuals(
    val colorHex: Long,
    val emoji: String
)

val CHAT_AVATAR_COLORS: List<Long> = listOf(
    0xFF6D28D9, // Violet
    0xFF4F46E5, // Indigo
    0xFF0E7490, // Cyan
    0xFF047857, // Emerald
    0xFFB45309, // Amber
    0xFFBE123C, // Rose
    0xFF7E22CE, // Purple
    0xFF1D4ED8, // Royal Blue
    0xFF0F766E, // Teal
    0xFFA21CAF  // Fuchsia
)

val CHAT_AVATAR_EMOJIS: List<String> = listOf(
    "💬", "⚡", "🚀", "🔮", "📌", "🧠", "🗂️", "🛡️",
    "🔥", "✨", "🎯", "📱", "💻", "🎧", "🌙", "🔖",
    "💎", "🛰️", "📝", "📦"
)

fun defaultChatVisuals(chatId: String): ChatVisuals {
    if (chatId == "general") {
        return ChatVisuals(colorHex = 0xFF6D28D9, emoji = "💬")
    }
    if (chatId == "saved_notes") {
        return ChatVisuals(colorHex = 0xFF0E7490, emoji = "🔖")
    }
    val hash = abs(chatId.hashCode())
    val color = CHAT_AVATAR_COLORS[hash % CHAT_AVATAR_COLORS.size]
    val emojiPool = CHAT_AVATAR_EMOJIS.filterNot { it == "🔖" }
    val emoji = emojiPool[(hash / 7) % emojiPool.size]
    return ChatVisuals(colorHex = color, emoji = emoji)
}

fun randomChatVisuals(excludeEmoji: String? = null): ChatVisuals {
    val color = CHAT_AVATAR_COLORS.random()
    val pool = CHAT_AVATAR_EMOJIS.filter { it != excludeEmoji }.ifEmpty { CHAT_AVATAR_EMOJIS }
    return ChatVisuals(colorHex = color, emoji = pool.random())
}

fun copyTextToClipboard(context: Context, label: String, text: String) {
    val clean = BidiTextHelper.stripBidiControls(text)
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText(label, clean))
}

/**
 * Renders text with per-paragraph BiDi base direction and Unicode isolate spans so
 * mixed Arabic/English text never reverses word order.
 */
@Composable
fun BidiText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
    color: Color = Color.Unspecified,
    fontWeight: FontWeight? = null,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip
) {
    val formatted = remember(text) { BidiTextHelper.formatBidiDisplay(text) }
    val isRtl = remember(text) { BidiTextHelper.isRtlParagraph(text) }
    val resolvedStyle = style.copy(
        textDirection = if (isRtl) TextDirection.Rtl else TextDirection.Ltr
    )
    Text(
        text = formatted,
        modifier = modifier,
        style = resolvedStyle,
        color = color,
        fontWeight = fontWeight,
        maxLines = maxLines,
        overflow = overflow
    )
}

@Composable
fun ChatAvatarBadge(
    visuals: ChatVisuals,
    size: Dp = 48.dp,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val bgColor = Color(visuals.colorHex)
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(bgColor.copy(alpha = 0.88f))
            .border(1.dp, Color.White.copy(alpha = 0.14f), CircleShape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
    ) {
        Text(
            text = visuals.emoji.ifBlank { "💬" },
            fontSize = (size.value * 0.44f).sp
        )
    }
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
        "Yesterday"
    } else {
        SimpleDateFormat("dd/MM/yy", Locale.US).format(Date(timestamp))
    }
}

fun formatDayBanner(timestamp: Long): String {
    val cal = Calendar.getInstance()
    val todayDay = cal.get(Calendar.DAY_OF_YEAR)
    val todayYear = cal.get(Calendar.YEAR)
    cal.timeInMillis = timestamp
    val msgDay = cal.get(Calendar.DAY_OF_YEAR)
    val msgYear = cal.get(Calendar.YEAR)

    return when {
        todayYear == msgYear && todayDay == msgDay -> "Today"
        todayYear == msgYear && todayDay - msgDay == 1 -> "Yesterday"
        todayYear == msgYear -> SimpleDateFormat("EEE, MMM d", Locale.US).format(Date(timestamp))
        else -> SimpleDateFormat("MMM d, yyyy", Locale.US).format(Date(timestamp))
    }
}

fun dayBucketKey(timestamp: Long): Int {
    val cal = Calendar.getInstance().apply { timeInMillis = timestamp }
    return cal.get(Calendar.YEAR) * 1000 + cal.get(Calendar.DAY_OF_YEAR)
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
    val label = if (isRunning) "Online • :$port" else "Stopped"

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
    val palette = LocalObsidianPalette.current
    val (icon, bg, fg) = when {
        sessionId == AppDatabase.SESSION_PC_PORTAL -> Triple(
            Icons.Filled.Computer,
            palette.accentDeep,
            palette.accentSoftText
        )
        sessionId == AppDatabase.SESSION_LOCAL_VAULT -> Triple(
            Icons.Filled.Bookmark,
            StatusWarning.copy(alpha = 0.18f),
            Color(0xFFF59E0B)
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
            palette.accent
        )
        else -> Triple(
            Icons.Filled.Wifi,
            palette.accentDeep,
            palette.accent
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
    val palette = LocalObsidianPalette.current
    val (label, icon) = when (mode) {
        TransportMode.HOTSPOT -> "Hotspot" to Icons.Filled.WifiTethering
        TransportMode.USB -> "USB" to Icons.Filled.Usb
        TransportMode.LOCAL -> "Local" to Icons.Filled.Bookmark
        TransportMode.PEER -> "Nearby" to Icons.Filled.PhoneAndroid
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
                tint = palette.accent,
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
