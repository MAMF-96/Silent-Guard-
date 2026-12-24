package com.example.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessibilityNew
import androidx.compose.material.icons.filled.BatteryAlert
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.ui.theme.semantic

/**
 * Prominent disclosure required before the user enables the accessibility service (Play policy).
 * Only [onAgree] may open system settings. Back / outside tap counts as decline.
 */
@Composable
internal fun AccessibilityConsentDialog(onAgree: () -> Unit, onDecline: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDecline,
        properties = DialogProperties(dismissOnClickOutside = false),
        icon = { Icon(Icons.Filled.AccessibilityNew, contentDescription = null) },
        title = {
            Text(
                stringResource(R.string.settings_a11y_consent_title),
                modifier = Modifier.semantics { heading() }
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(stringResource(R.string.settings_a11y_consent_intro), style = MaterialTheme.typography.bodyMedium)
                ConsentPoint(true, stringResource(R.string.settings_a11y_consent_does))
                ConsentPoint(false, stringResource(R.string.settings_a11y_consent_no_screen))
                ConsentPoint(false, stringResource(R.string.settings_a11y_consent_no_data))
                ConsentPoint(false, stringResource(R.string.settings_a11y_consent_no_keys_blocked))
                Text(
                    stringResource(R.string.settings_a11y_consent_revoke),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onAgree,
                modifier = Modifier.heightIn(min = 48.dp).testTag("a11y_consent_agree")
            ) { Text(stringResource(R.string.settings_a11y_consent_agree)) }
        },
        dismissButton = {
            TextButton(
                onClick = onDecline,
                modifier = Modifier.heightIn(min = 48.dp).testTag("a11y_consent_decline")
            ) { Text(stringResource(R.string.settings_a11y_consent_decline)) }
        }
    )
}

@Composable
private fun ConsentPoint(positive: Boolean, text: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
        Icon(
            if (positive) Icons.Filled.Check else Icons.Filled.Close,
            contentDescription = null,
            tint = if (positive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp)
        )
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}

/** Step-by-step guide shown after the user agreed and system settings were opened. */
@Composable
internal fun AccessibilityInstructionsCard(onOpenAgain: () -> Unit, onDismiss: () -> Unit) {
    SettingsCard(borderColor = MaterialTheme.semantic.warning) {
        Text(
            stringResource(R.string.settings_a11y_steps_title),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.semantics { heading() }
        )
        listOf(
            R.string.settings_a11y_step_1,
            R.string.settings_a11y_step_2,
            R.string.settings_a11y_step_3,
            R.string.settings_a11y_step_4
        ).forEachIndexed { index, res ->
            Text(
                stringResource(R.string.settings_numbered_step, index + 1, stringResource(res)),
                style = MaterialTheme.typography.bodyMedium
            )
        }
        HelpText(stringResource(R.string.settings_a11y_steps_note))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SettingsActionButton(
                text = stringResource(R.string.settings_a11y_open_again),
                onClick = onOpenAgain,
                testTag = "open_accessibility_settings_button"
            )
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.settings_hide))
            }
        }
    }
}

/** Explains why the battery exemption matters before showing the system prompt. */
@Composable
internal fun BatteryExplanationDialog(onAllow: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Filled.BatteryAlert, contentDescription = null) },
        title = { Text(stringResource(R.string.settings_battery_dialog_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.settings_battery_dialog_body), style = MaterialTheme.typography.bodyMedium)
                Text(
                    stringResource(R.string.settings_battery_dialog_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(onClick = onAllow, modifier = Modifier.heightIn(min = 48.dp).testTag("request_battery_exemption_button")) {
                Text(stringResource(R.string.settings_battery_allow))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.settings_not_now))
            }
        }
    )
}
