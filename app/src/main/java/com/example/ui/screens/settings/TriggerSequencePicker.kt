package com.example.ui.screens.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.trigger.HardwareKeyStep
import com.example.trigger.HardwareSequenceType

/** Localised "Up · Down · Up" label built from the sequence steps. */
@Composable
internal fun sequenceLabel(type: HardwareSequenceType): String {
    val up = stringResource(R.string.settings_key_up)
    val down = stringResource(R.string.settings_key_down)
    val separator = stringResource(R.string.settings_sequence_separator)
    return type.steps.joinToString(separator) { if (it == HardwareKeyStep.UP) up else down }
}

/**
 * Radio list of the four sequences for one trigger. Sequences used by another trigger are shown
 * disabled with the name of the trigger that uses them.
 */
@Composable
internal fun SequencePicker(
    title: String,
    current: HardwareSequenceType,
    conflicts: Map<HardwareSequenceType, String>,
    enabled: Boolean,
    onSelect: (HardwareSequenceType) -> Unit,
    testTagPrefix: String
) {
    SettingsCard {
        SettingLabel(title)
        Column(modifier = Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            HardwareSequenceType.entries.forEach { type ->
                val usedBy = conflicts[type]
                SequenceOption(
                    label = sequenceLabel(type),
                    description = if (usedBy != null) {
                        stringResource(R.string.settings_sequence_used_by, usedBy)
                    } else {
                        stringResource(R.string.settings_sequence_desc, sequenceLabel(type))
                    },
                    selected = current == type,
                    enabled = enabled && usedBy == null,
                    onClick = { onSelect(type) },
                    testTag = "${testTagPrefix}_${type.name.lowercase()}"
                )
            }
        }
    }
}

@Composable
private fun SequenceOption(
    label: String,
    description: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(8.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(shape)
            .background(if (selected) scheme.primary.copy(alpha = 0.10f) else scheme.surfaceVariant)
            .border(1.dp, if (selected) scheme.primary else scheme.outline, shape)
            .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 8.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        RadioButton(selected = selected, onClick = null, enabled = enabled)
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                color = scheme.onSurface.copy(alpha = if (enabled || selected) 1f else 0.6f)
            )
            HelpText(description)
        }
    }
}
