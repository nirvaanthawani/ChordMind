package com.nirvaan.chordmind.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * The accent colours a user can pick. Each has a bright shade for the dark theme and a deeper one
 * for the light theme, so text in the accent colour stays readable on both backgrounds.
 */
enum class AccentColor(val label: String, val forDarkTheme: Color, val forLightTheme: Color) {
    AMBER("Amber", Color(0xFFF2A93B), Color(0xFF8A5100)),
    BLUE("Blue", Color(0xFF6CB4FF), Color(0xFF00579E)),
    GREEN("Green", Color(0xFF6FD08C), Color(0xFF1B6B36)),
    PINK("Pink", Color(0xFFFF8DC4), Color(0xFFA0306A)),
    PURPLE("Purple", Color(0xFFC3A3FF), Color(0xFF5E3AA8)),
    RED("Red", Color(0xFFFF8A80), Color(0xFFB0261C)),
    ;

    companion object {
        val DEFAULT = AMBER

        /** The accent saved last time, or the default if nothing (or something unknown) was saved. */
        fun fromSavedName(name: String?): AccentColor = entries.firstOrNull { it.name == name } ?: DEFAULT
    }
}
