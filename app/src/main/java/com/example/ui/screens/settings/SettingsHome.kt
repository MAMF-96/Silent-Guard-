package com.example.ui.screens.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.components.HairlineDivider
import com.example.ui.components.IconTile
import com.example.ui.theme.AmberDeep
import com.example.ui.theme.AmberNeon
import com.example.ui.theme.CrimsonDeep
import com.example.ui.theme.CrimsonNeon
import com.example.ui.theme.EmeraldDeep
import com.example.ui.theme.EmeraldNeon
import com.example.ui.theme.LocalCustomTheme
import com.example.ui.theme.LocalGlass
import com.example.ui.theme.SlateDeep
import com.example.ui.theme.SlateNeon
import com.example.ui.theme.VioletDeep
import com.example.ui.theme.VioletNeon
import com.example.ui.theme.semantic

/** The settings home list → detail pages. */
internal enum class SettingsSection(
    @StringRes val titleRes: Int,
    @StringRes val summaryRes: Int,
    val icon: ImageVector,
    /** Hidden entirely in a decoy session. */
    val hiddenInDecoy: Boolean = false
) {
    GENERAL(R.string.settings_section_general, R.string.settings_section_general_summary, Icons.Filled.Palette),
    RECORDING(R.string.settings_section_recording, R.string.settings_section_recording_summary, Icons.Filled.Videocam),
    TRIGGERS(R.string.settings_section_triggers, R.string.settings_section_triggers_summary, Icons.Filled.FlashOn),
    STORAGE(R.string.settings_section_storage, R.string.settings_section_storage_summary, Icons.Filled.Storage),
    SECURITY(R.string.settings_section_security, R.string.settings_section_security_summary, Icons.Filled.Lock, hiddenInDecoy = true),
    DURESS(R.string.settings_section_duress, R.string.settings_section_duress_summary, Icons.Filled.Shield, hiddenInDecoy = true),
    DISGUISE(R.string.settings_section_disguise, R.string.settings_section_disguise_summary, Icons.Filled.Apps),
    ABOUT(R.string.settings_section_about, R.string.settings_section_about_summary, Icons.Filled.Info)
}

@Composable
internal fun SettingsHome(
    sections: List<SettingsSection>,
    triggerNeedsAttention: Boolean,
    onOpen: (SettingsSection) -> Unit
) {
    val glass = LocalGlass.current
    val panelShape = RoundedCornerShape(16.dp)
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = stringResource(R.string.settings_title),
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.semantics { heading() }
            )
            HelpText(stringResource(R.string.settings_subtitle))
        }
        // One glass panel, rows separated by hairlines (CamHub list treatment).
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(panelShape)
                .background(glass.fill)
                .border(1.dp, glass.border, panelShape)
        ) {
            sections.forEachIndexed { index, section ->
                if (index > 0) HairlineDivider(Modifier.padding(start = 70.dp))
                SettingsHomeRow(
                    section = section,
                    attention = section == SettingsSection.TRIGGERS && triggerNeedsAttention,
                    onClick = { onOpen(section) }
                )
            }
        }
    }
}

/** Decorative tile colour per section; deep variants on light surfaces keep >= 3:1 for the glyph. */
@Composable
private fun sectionTint(section: SettingsSection): Color {
    val dark = LocalCustomTheme.current.isDark
    return when (section) {
        SettingsSection.GENERAL, SettingsSection.DISGUISE -> if (dark) VioletNeon else VioletDeep
        SettingsSection.RECORDING, SettingsSection.DURESS -> if (dark) CrimsonNeon else CrimsonDeep
        SettingsSection.TRIGGERS -> if (dark) AmberNeon else AmberDeep
        SettingsSection.STORAGE -> if (dark) EmeraldNeon else EmeraldDeep
        SettingsSection.SECURITY -> MaterialTheme.colorScheme.primary
        SettingsSection.ABOUT -> if (dark) SlateNeon else SlateDeep
    }
}

@Composable
private fun SettingsHomeRow(section: SettingsSection, attention: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val warning = MaterialTheme.semantic.warning
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 68.dp)
            .then(if (attention) Modifier.background(warning.copy(alpha = 0.10f)) else Modifier)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) { }
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag("settings_section_${section.name.lowercase()}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        IconTile(
            icon = if (attention) Icons.Filled.Warning else section.icon,
            color = if (attention) warning else sectionTint(section)
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = stringResource(section.titleRes),
                style = MaterialTheme.typography.titleMedium,
                color = scheme.onSurface
            )
            HelpText(stringResource(section.summaryRes))
            if (attention) {
                Text(
                    text = stringResource(R.string.settings_triggers_attention),
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Bold,
                    color = scheme.onSurface
                )
            }
        }
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = scheme.onSurfaceVariant
        )
    }
}
