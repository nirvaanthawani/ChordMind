package com.nirvaan.chordmind.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nirvaan.chordmind.ui.theme.AccentColor
import com.nirvaan.chordmind.ui.theme.ThemeMode

/** How the app looks: the user's accent colour and light/dark choice, both saved between launches. */
data class AppearanceSettings(val accent: AccentColor, val themeMode: ThemeMode)

/** The ☰ button in the top left, opening a menu for accent colour and light/dark mode. */
@Composable
fun AppearanceMenu(appearance: AppearanceSettings, onChange: (AppearanceSettings) -> Unit, isDark: Boolean) {
    var expanded by remember { mutableStateOf(false) }

    Box {
        IconButton(
            onClick = { expanded = true },
            modifier = Modifier.semantics { contentDescription = "Menu" },
        ) {
            Text("☰", fontSize = 24.sp, color = MaterialTheme.colorScheme.onBackground)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            MenuHeading("Accent colour")
            Row(modifier = Modifier.padding(horizontal = 8.dp)) {
                for (accent in AccentColor.entries) {
                    AccentDot(accent, isSelected = accent == appearance.accent, isDark = isDark) {
                        onChange(appearance.copy(accent = accent))
                    }
                }
            }
            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
            MenuHeading("Theme")
            for (mode in ThemeMode.entries) {
                DropdownMenuItem(
                    text = { Text(mode.label) },
                    leadingIcon = { RadioButton(selected = mode == appearance.themeMode, onClick = null) },
                    onClick = { onChange(appearance.copy(themeMode = mode)) },
                )
            }
        }
    }
}

@Composable
private fun MenuHeading(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
    )
}

/** One tappable colour circle; the selected one is bigger with a ring. */
@Composable
private fun AccentDot(accent: AccentColor, isSelected: Boolean, isDark: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(48.dp)
            .clickable(onClickLabel = "Use ${accent.label} accent", onClick = onClick)
            .semantics { contentDescription = "${accent.label} accent" + if (isSelected) ", selected" else "" },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(if (isSelected) 30.dp else 24.dp)
                .clip(CircleShape)
                .background(if (isDark) accent.forDarkTheme else accent.forLightTheme)
                .border(
                    width = if (isSelected) 3.dp else 0.dp,
                    color = MaterialTheme.colorScheme.onSurface,
                    shape = CircleShape,
                ),
        )
    }
}
