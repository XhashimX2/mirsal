package com.example.ui.theme

import androidx.compose.ui.graphics.Color

enum class AppAccentPalette(
    val displayName: String,
    val previewColor: Color,
    val deepColor: Color
) {
    OBSIDIAN_VIOLET(
        displayName = "Obsidian Violet",
        previewColor = Color(0xFF9F7AEA),
        deepColor = Color(0xFF3B2667)
    ),
    MIDNIGHT_INDIGO(
        displayName = "Midnight Indigo",
        previewColor = Color(0xFF818CF8),
        deepColor = Color(0xFF282E66)
    ),
    AMETHYST_ROSE(
        displayName = "Amethyst Rose",
        previewColor = Color(0xFFE879F9),
        deepColor = Color(0xFF561D63)
    ),
    EMERALD_CLASSIC(
        displayName = "Emerald Classic",
        previewColor = Color(0xFF00A884),
        deepColor = Color(0xFF005C4B)
    )
}

data class ObsidianPaletteTokens(
    val canvas: Color,
    val bar: Color,
    val surface: Color,
    val surfaceVariant: Color,
    val incomingBubble: Color,
    val outgoingBubble: Color,
    val accent: Color,
    val accentDeep: Color,
    val onAccent: Color,
    val accentSoftText: Color,
    val readTick: Color,
    val codeBg: Color,
    val codeBorder: Color,
    val wallpaperPattern: Color,
    val divider: Color
)

fun obsidianPaletteFor(
    palette: AppAccentPalette,
    darkTheme: Boolean
): ObsidianPaletteTokens {
    if (!darkTheme) {
        return when (palette) {
            AppAccentPalette.OBSIDIAN_VIOLET -> ObsidianPaletteTokens(
                canvas = Color(0xFFF3EFFB),
                bar = Color(0xFFFFFFFF),
                surface = Color(0xFFF9F7FD),
                surfaceVariant = Color(0xFFECE6F8),
                incomingBubble = Color(0xFFFFFFFF),
                outgoingBubble = Color(0xFFE2D4FC),
                accent = Color(0xFF7C3AED),
                accentDeep = Color(0xFF5B21B6),
                onAccent = Color.White,
                accentSoftText = Color(0xFF4C1D95),
                readTick = Color(0xFF2563EB),
                codeBg = Color(0xFF181A24),
                codeBorder = Color(0xFF332D4D),
                wallpaperPattern = Color(0xFF8B5CF6).copy(alpha = 0.06f),
                divider = Color(0xFFDDD4EE)
            )
            AppAccentPalette.MIDNIGHT_INDIGO -> ObsidianPaletteTokens(
                canvas = Color(0xFFEEF1FB),
                bar = Color(0xFFFFFFFF),
                surface = Color(0xFFF6F8FE),
                surfaceVariant = Color(0xFFE5EAF8),
                incomingBubble = Color(0xFFFFFFFF),
                outgoingBubble = Color(0xFFD8E0FE),
                accent = Color(0xFF4F46E5),
                accentDeep = Color(0xFF3730A3),
                onAccent = Color.White,
                accentSoftText = Color(0xFF312E81),
                readTick = Color(0xFF0284C7),
                codeBg = Color(0xFF161925),
                codeBorder = Color(0xFF2B3152),
                wallpaperPattern = Color(0xFF6366F1).copy(alpha = 0.06f),
                divider = Color(0xFFD5DCF0)
            )
            AppAccentPalette.AMETHYST_ROSE -> ObsidianPaletteTokens(
                canvas = Color(0xFFFAF0FB),
                bar = Color(0xFFFFFFFF),
                surface = Color(0xFFFDF7FE),
                surfaceVariant = Color(0xFFF4E4F7),
                incomingBubble = Color(0xFFFFFFFF),
                outgoingBubble = Color(0xFFF3D0FA),
                accent = Color(0xFFC026D3),
                accentDeep = Color(0xFF86198F),
                onAccent = Color.White,
                accentSoftText = Color(0xFF701A75),
                readTick = Color(0xFF2563EB),
                codeBg = Color(0xFF1B1522),
                codeBorder = Color(0xFF47284E),
                wallpaperPattern = Color(0xFFD946EF).copy(alpha = 0.06f),
                divider = Color(0xFFEBD2EF)
            )
            AppAccentPalette.EMERALD_CLASSIC -> ObsidianPaletteTokens(
                canvas = Color(0xFFEFEAE2),
                bar = Color(0xFFFFFFFF),
                surface = Color(0xFFF7F8FA),
                surfaceVariant = Color(0xFFE9EDEF),
                incomingBubble = Color(0xFFFFFFFF),
                outgoingBubble = Color(0xFFD9FDD3),
                accent = Color(0xFF008069),
                accentDeep = Color(0xFF005C4B),
                onAccent = Color.White,
                accentSoftText = Color(0xFF00473A),
                readTick = Color(0xFF0284C7),
                codeBg = Color(0xFF111B21),
                codeBorder = Color(0xFF22333D),
                wallpaperPattern = Color(0xFF00A884).copy(alpha = 0.06f),
                divider = Color(0xFFD0DDD6)
            )
        }
    }

    return when (palette) {
        AppAccentPalette.OBSIDIAN_VIOLET -> ObsidianPaletteTokens(
            canvas = Color(0xFF0D0F14),
            bar = Color(0xFF171923),
            surface = Color(0xFF12141C),
            surfaceVariant = Color(0xFF202330),
            incomingBubble = Color(0xFF1E202B),
            outgoingBubble = Color(0xFF3B2667),
            accent = Color(0xFFA882FF),
            accentDeep = Color(0xFF4C2E83),
            onAccent = Color(0xFF140A29),
            accentSoftText = Color(0xFFE9DDFF),
            readTick = Color(0xFF38BDF8),
            codeBg = Color(0xFF090B10),
            codeBorder = Color(0xFF30294A),
            wallpaperPattern = Color(0xFFA882FF).copy(alpha = 0.045f),
            divider = Color(0xFF282B3A)
        )
        AppAccentPalette.MIDNIGHT_INDIGO -> ObsidianPaletteTokens(
            canvas = Color(0xFF0B0E17),
            bar = Color(0xFF141826),
            surface = Color(0xFF10131F),
            surfaceVariant = Color(0xFF1E2438),
            incomingBubble = Color(0xFF1B2032),
            outgoingBubble = Color(0xFF283166),
            accent = Color(0xFF818CF8),
            accentDeep = Color(0xFF3730A3),
            onAccent = Color(0xFF090D29),
            accentSoftText = Color(0xFFE0E7FF),
            readTick = Color(0xFF38BDF8),
            codeBg = Color(0xFF080A12),
            codeBorder = Color(0xFF293256),
            wallpaperPattern = Color(0xFF818CF8).copy(alpha = 0.045f),
            divider = Color(0xFF242B42)
        )
        AppAccentPalette.AMETHYST_ROSE -> ObsidianPaletteTokens(
            canvas = Color(0xFF110D15),
            bar = Color(0xFF1C1623),
            surface = Color(0xFF16111C),
            surfaceVariant = Color(0xFF282032),
            incomingBubble = Color(0xFF221B2B),
            outgoingBubble = Color(0xFF561D63),
            accent = Color(0xFFE879F9),
            accentDeep = Color(0xFF701A75),
            onAccent = Color(0xFF25062B),
            accentSoftText = Color(0xFFFAE8FF),
            readTick = Color(0xFF38BDF8),
            codeBg = Color(0xFF0A070D),
            codeBorder = Color(0xFF42264D),
            wallpaperPattern = Color(0xFFE879F9).copy(alpha = 0.045f),
            divider = Color(0xFF332640)
        )
        AppAccentPalette.EMERALD_CLASSIC -> ObsidianPaletteTokens(
            canvas = Color(0xFF0B141A),
            bar = Color(0xFF1F2C34),
            surface = Color(0xFF111B21),
            surfaceVariant = Color(0xFF202C33),
            incomingBubble = Color(0xFF202C33),
            outgoingBubble = Color(0xFF005C4B),
            accent = Color(0xFF00A884),
            accentDeep = Color(0xFF005C4B),
            onAccent = Color(0xFF04261E),
            accentSoftText = Color(0xFFD1F4EA),
            readTick = Color(0xFF53BDEB),
            codeBg = Color(0xFF080F14),
            codeBorder = Color(0xFF1D353C),
            wallpaperPattern = Color(0xFF00A884).copy(alpha = 0.045f),
            divider = Color(0xFF222E35)
        )
    }
}

// Default Obsidian Violet compatibility aliases
val ObsidianViolet = Color(0xFFA882FF)
val ObsidianVioletDeep = Color(0xFF3B2667)
val ObsidianCanvas = Color(0xFF0D0F14)
val ObsidianBar = Color(0xFF171923)
val ObsidianSurface = Color(0xFF12141C)
val ObsidianSurfaceVariant = Color(0xFF202330)

val WhatsAppGreen = ObsidianViolet
val WhatsAppGreenDark = Color(0xFF7C3AED)
val WhatsAppGreenDeep = ObsidianVioletDeep
val WhatsAppBlueTick = Color(0xFF38BDF8)
val WhatsAppDarkBar = ObsidianBar
val WhatsAppDarkCanvas = ObsidianCanvas
val WhatsAppDarkSurface = ObsidianSurface
val WhatsAppDarkSurfaceVariant = ObsidianSurfaceVariant
val WhatsAppDarkDivider = Color(0xFF282B3A)

val EmeraldPrimary = WhatsAppGreenDark
val EmeraldDarkPrimary = ObsidianViolet
val EmeraldDeep = Color(0xFF2A194D)
val EmeraldAccent = ObsidianViolet
val MintGlow = Color(0xFFC4B5FD)

val LightBackground = Color(0xFFF3EFFB)
val LightSurface = Color(0xFFFFFFFF)
val LightSurfaceVariant = Color(0xFFECE6F8)
val LightChatCanvas = Color(0xFFF3EFFB)
val LightOutgoingBubble = Color(0xFFE2D4FC)
val LightIncomingBubble = Color(0xFFFFFFFF)
val LightTextPrimary = Color(0xFF11131C)
val LightTextSecondary = Color(0xFF565A6E)

val DarkBackground = ObsidianCanvas
val DarkSurface = ObsidianSurface
val DarkSurfaceVariant = ObsidianSurfaceVariant
val DarkChatCanvas = ObsidianCanvas
val DarkOutgoingBubble = ObsidianVioletDeep
val DarkIncomingBubble = Color(0xFF1E202B)
val DarkTextPrimary = Color(0xFFEAEAF2)
val DarkTextSecondary = Color(0xFF9498AD)

val StatusSuccess = Color(0xFF10B981)
val StatusWarning = Color(0xFFF59E0B)
val StatusError = Color(0xFFEF4444)
val StatusInfo = Color(0xFF38BDF8)
