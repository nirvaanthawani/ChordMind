package com.nirvaan.chordmind

import android.content.Context
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.edit
import com.nirvaan.chordmind.ui.AppearanceSettings
import com.nirvaan.chordmind.ui.ChordAnalysisScreen
import com.nirvaan.chordmind.ui.ChordAnalysisViewModel
import com.nirvaan.chordmind.ui.theme.AccentColor
import com.nirvaan.chordmind.ui.theme.ChordMindTheme
import com.nirvaan.chordmind.ui.theme.ThemeMode

class MainActivity : ComponentActivity() {
    private val chordAnalysisViewModel: ChordAnalysisViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val settings = getSharedPreferences(SETTINGS_FILE, Context.MODE_PRIVATE)
        setContent {
            var appearance by remember {
                mutableStateOf(
                    AppearanceSettings(
                        accent = AccentColor.fromSavedName(settings.getString(ACCENT_KEY, null)),
                        themeMode = ThemeMode.fromSavedName(settings.getString(THEME_MODE_KEY, null)),
                    ),
                )
            }
            val darkTheme = appearance.themeMode.isDark(isSystemInDarkTheme())
            // The status bar icons follow the phone's setting unless told otherwise, so match them to the app's
            // theme; without this they're white-on-cream when the app is Light but the phone is dark.
            DisposableEffect(darkTheme) {
                enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { darkTheme },
                    navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { darkTheme },
                )
                onDispose {}
            }
            ChordMindTheme(accent = appearance.accent, darkTheme = darkTheme) {
                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    ChordAnalysisScreen(
                        appearance = appearance,
                        onAppearanceChange = { changed ->
                            appearance = changed
                            settings.edit {
                                putString(ACCENT_KEY, changed.accent.name)
                                putString(THEME_MODE_KEY, changed.themeMode.name)
                            }
                        },
                        modifier = Modifier.padding(innerPadding),
                        viewModel = chordAnalysisViewModel,
                    )
                }
            }
        }
    }

    /** Pause the song when the app leaves the screen (home button, screen off, another app). */
    override fun onStop() {
        super.onStop()
        chordAnalysisViewModel.pausePlayback()
    }

    private companion object {
        const val SETTINGS_FILE = "settings"
        const val ACCENT_KEY = "accent_color"
        const val THEME_MODE_KEY = "theme_mode"
    }
}
