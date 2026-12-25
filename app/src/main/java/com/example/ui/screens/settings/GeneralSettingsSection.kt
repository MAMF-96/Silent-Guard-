package com.example.ui.screens.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.datastore.AppAccentTheme
import com.example.data.datastore.AppThemeMode
import com.example.ui.theme.LocalCustomTheme
import com.example.ui.theme.LocalGlass
import com.example.ui.theme.getAccentColors
import com.example.ui.viewmodel.SettingsViewModel

/** General & appearance: display mode, accent colour, haptics and notification disguise. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GeneralSettingsSection(viewModel: SettingsViewModel) {
    val settings by viewModel.userSettings.collectAsState()

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        SettingsGroupHeader(Icons.Filled.Palette, stringResource(R.string.settings_appearance_header))
        SettingsCard {
            SettingLabel(stringResource(R.string.settings_display_mode))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    AppThemeMode.SYSTEM to R.string.settings_mode_system,
                    AppThemeMode.DARK to R.string.settings_mode_dark,
                    AppThemeMode.LIGHT to R.string.settings_mode_light
                ).forEach { (mode, label) ->
                    ChoiceChip(
                        label = stringResource(label),
                        selected = settings.themeMode == mode,
                        onClick = { viewModel.updateThemeMode(mode) },
                        modifier = Modifier.weight(1f),
                        testTag = "theme_mode_${mode.name.lowercase()}"
                    )
                }
            }

            SettingLabel(stringResource(R.string.settings_accent_color))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                AppAccentTheme.entries.forEach { accent ->
                    AccentSwatch(
                        accent = accent,
                        selected = settings.accentTheme == accent,
                        onClick = { viewModel.updateAccentTheme(accent) }
                    )
                }
            }
        }

        SettingsGroupHeader(Icons.Filled.Vibration, stringResource(R.string.settings_feedback_header))
        SettingsCard {
            SettingSwitchRow(
                title = stringResource(R.string.settings_vibration_title),
                description = stringResource(R.string.settings_vibration_desc),
                checked = settings.discreetVibrationEnabled,
                onCheckedChange = { viewModel.updateDiscreetVibrationEnabled(it) },
                testTag = "discreet_vibration_switch"
            )
            SettingSwitchRow(
                title = stringResource(R.string.settings_stealth_notif_title),
                description = stringResource(R.string.settings_stealth_notif_desc),
                checked = settings.stealthNotificationMode,
                onCheckedChange = { viewModel.updateStealthNotificationMode(it) },
                testTag = "stealth_notification_switch"
            )
        }
    }
}

@Composable
private fun AccentSwatch(accent: AppAccentTheme, selected: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val color = getAccentColors(accent, LocalCustomTheme.current.isDark).first
    val glass = LocalGlass.current
    val shape = RoundedCornerShape(10.dp)
    Row(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clip(shape)
            .background(if (selected) color.copy(alpha = 0.18f) else glass.well)
            .border(if (selected) 2.dp else 1.dp, if (selected) color else scheme.outline, shape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .testTag("accent_color_${accent.name.lowercase()}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .size(18.dp)
                .clip(CircleShape)
                .background(Brush.linearGradient(listOf(color, color.copy(alpha = 0.6f))))
                .border(1.dp, glass.borderStrong, CircleShape)
        )
        Text(
            text = stringResource(accentLabel(accent)),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = scheme.onSurface
        )
        if (selected) {
            Icon(Icons.Filled.Check, contentDescription = null, tint = scheme.onSurface, modifier = Modifier.size(16.dp))
        }
    }
}

private fun accentLabel(accent: AppAccentTheme): Int = when (accent) {
    AppAccentTheme.CYAN -> R.string.settings_accent_cyan
    AppAccentTheme.EMERALD -> R.string.settings_accent_emerald
    AppAccentTheme.AMBER -> R.string.settings_accent_amber
    AppAccentTheme.VIOLET -> R.string.settings_accent_violet
    AppAccentTheme.CRIMSON -> R.string.settings_accent_crimson
    AppAccentTheme.SLATE -> R.string.settings_accent_slate
}
