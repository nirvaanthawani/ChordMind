package com.nirvaan.chordmind.ui.theme

/** Whether the app is light or dark: following the phone, or always one or the other. */
enum class ThemeMode(val label: String) {
    MATCH_PHONE("Match phone"),
    LIGHT("Light"),
    DARK("Dark"),
    ;

    fun isDark(phoneIsDark: Boolean): Boolean = when (this) {
        MATCH_PHONE -> phoneIsDark
        LIGHT -> false
        DARK -> true
    }

    companion object {
        val DEFAULT = MATCH_PHONE

        /** The mode saved last time, or the default if nothing (or something unknown) was saved. */
        fun fromSavedName(name: String?): ThemeMode = entries.firstOrNull { it.name == name } ?: DEFAULT
    }
}
