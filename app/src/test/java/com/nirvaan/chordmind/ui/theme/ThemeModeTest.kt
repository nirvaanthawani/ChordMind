package com.nirvaan.chordmind.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeModeTest {
    @Test
    fun matchPhoneFollowsThePhoneSetting() {
        assertTrue(ThemeMode.MATCH_PHONE.isDark(phoneIsDark = true))
        assertFalse(ThemeMode.MATCH_PHONE.isDark(phoneIsDark = false))
    }

    @Test
    fun lightAndDarkIgnoreThePhoneSetting() {
        assertFalse(ThemeMode.LIGHT.isDark(phoneIsDark = true))
        assertTrue(ThemeMode.DARK.isDark(phoneIsDark = false))
    }

    @Test
    fun matchPhoneIsTheDefaultAndUnknownSavedNamesFallBackToIt() {
        assertEquals(ThemeMode.MATCH_PHONE, ThemeMode.fromSavedName(null))
        assertEquals(ThemeMode.MATCH_PHONE, ThemeMode.fromSavedName("SEPIA"))
        assertEquals(ThemeMode.DARK, ThemeMode.fromSavedName("DARK"))
    }
}
