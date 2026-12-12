package com.nirvaan.chordmind.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class AccentColorTest {
    @Test
    fun pickedAccentBecomesThePrimaryColorInDarkAndLight() {
        for (accent in AccentColor.entries) {
            assertEquals(accent.forDarkTheme, chordMindColorScheme(accent, darkTheme = true).primary)
            assertEquals(accent.forLightTheme, chordMindColorScheme(accent, darkTheme = false).primary)
        }
    }

    @Test
    fun everyAccentLooksDifferent() {
        val primaries = AccentColor.entries.map { chordMindColorScheme(it, darkTheme = true).primary }
        assertEquals(primaries.size, primaries.toSet().size)
    }

    @Test
    fun amberIsTheDefaultAndUnknownSavedNamesFallBackToIt() {
        assertEquals(AccentColor.AMBER, AccentColor.fromSavedName(null))
        assertEquals(AccentColor.AMBER, AccentColor.fromSavedName("NOT_A_COLOR"))
        assertEquals(AccentColor.BLUE, AccentColor.fromSavedName("BLUE"))
    }

    @Test
    fun backgroundDoesNotChangeWithTheAccent() {
        assertEquals(
            chordMindColorScheme(AccentColor.AMBER, darkTheme = true).background,
            chordMindColorScheme(AccentColor.PINK, darkTheme = true).background,
        )
        assertNotEquals(
            chordMindColorScheme(AccentColor.AMBER, darkTheme = true).background,
            chordMindColorScheme(AccentColor.AMBER, darkTheme = false).background,
        )
    }
}
