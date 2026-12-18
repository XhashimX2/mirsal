package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

enum class ThemeMode {
    SYSTEM, LIGHT, DARK
}

val LocalObsidianPalette = staticCompositionLocalOf {
    obsidianPaletteFor(AppAccentPalette.OBSIDIAN_VIOLET, darkTheme = true)
}

@Composable
fun MirsalTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    accentPalette: AppAccentPalette = AppAccentPalette.OBSIDIAN_VIOLET,
    content: @Composable () -> Unit
) {
    val darkTheme = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    val tokens = obsidianPaletteFor(accentPalette, darkTheme)

    val colorScheme = if (darkTheme) {
        darkColorScheme(
            primary = tokens.accent,
            onPrimary = tokens.onAccent,
            primaryContainer = tokens.accentDeep,
            onPrimaryContainer = tokens.accentSoftText,
            secondary = tokens.accent,
            onSecondary = tokens.onAccent,
            secondaryContainer = tokens.surfaceVariant,
            onSecondaryContainer = DarkTextPrimary,
            tertiary = tokens.readTick,
            background = tokens.canvas,
            onBackground = DarkTextPrimary,
            surface = tokens.surface,
            onSurface = DarkTextPrimary,
            surfaceVariant = tokens.surfaceVariant,
            onSurfaceVariant = DarkTextSecondary,
            surfaceContainer = tokens.bar,
            outline = tokens.divider,
            error = StatusError
        )
    } else {
        lightColorScheme(
            primary = tokens.accent,
            onPrimary = tokens.onAccent,
            primaryContainer = tokens.outgoingBubble,
            onPrimaryContainer = tokens.accentSoftText,
            secondary = tokens.accent,
            onSecondary = tokens.onAccent,
            secondaryContainer = tokens.surfaceVariant,
            onSecondaryContainer = LightTextPrimary,
            tertiary = tokens.readTick,
            background = tokens.surface,
            onBackground = LightTextPrimary,
            surface = tokens.bar,
            onSurface = LightTextPrimary,
            surfaceVariant = tokens.surfaceVariant,
            onSurfaceVariant = LightTextSecondary,
            surfaceContainer = tokens.bar,
            outline = tokens.divider,
            error = StatusError
        )
    }

    CompositionLocalProvider(LocalObsidianPalette provides tokens) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AppTypography,
            content = content
        )
    }
}
