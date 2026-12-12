package com.nirvaan.chordmind.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

/**
 * ChordMind's colours: the picked [accent] on charcoal (dark) or cream (light). Containers, like a
 * selected capo chip, are the accent blended toward the background so they stay subtle.
 */
fun chordMindColorScheme(accent: AccentColor, darkTheme: Boolean): ColorScheme = if (darkTheme) {
    val container = lerp(accent.forDarkTheme, Charcoal, 0.65f)
    val onContainer = lerp(accent.forDarkTheme, Color.White, 0.6f)
    darkColorScheme(
        primary = accent.forDarkTheme,
        onPrimary = Charcoal,
        primaryContainer = container,
        onPrimaryContainer = onContainer,
        secondaryContainer = container,
        onSecondaryContainer = onContainer,
        background = Charcoal,
        onBackground = WarmWhite,
        surface = CharcoalSurface,
        onSurface = WarmWhite,
        surfaceVariant = CharcoalCard,
        onSurfaceVariant = WarmGrey,
    )
} else {
    val container = lerp(accent.forLightTheme, Color.White, 0.75f)
    val onContainer = lerp(accent.forLightTheme, Color.Black, 0.5f)
    lightColorScheme(
        primary = accent.forLightTheme,
        onPrimary = Color.White,
        primaryContainer = container,
        onPrimaryContainer = onContainer,
        secondaryContainer = container,
        onSecondaryContainer = onContainer,
        background = Cream,
        onBackground = Ink,
        surface = Cream,
        onSurface = Ink,
        surfaceVariant = CreamCard,
        onSurfaceVariant = InkSoft,
    )
}

/** ChordMind's own look, in light or dark to match the phone's setting, with the user's accent colour. */
@Composable
fun ChordMindTheme(
    accent: AccentColor = AccentColor.DEFAULT,
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = chordMindColorScheme(accent, darkTheme),
        typography = Typography,
        content = content,
    )
}
