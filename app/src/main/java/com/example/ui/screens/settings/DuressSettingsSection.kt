package com.example.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.security.AppSecurityManager
import com.example.security.VerifiedPin
import com.example.ui.theme.semantic
import com.example.ui.viewmodel.SettingsViewModel

/**
 * Advanced / Duress: decoy PIN and panic-wipe PIN, explained in plain language.
 * Never composed in a decoy session. Changes need the real PIN; read-only otherwise.
 */
@Composable
internal fun DuressSettingsSection(viewModel: SettingsViewModel) {
    val context = LocalContext.current
    val settings by viewModel.userSettings.collectAsState()
    val readOnly by viewModel.protectedSettingsReadOnly.collectAsState()
    val pinConfigured by AppSecurityManager.pinConfiguredState.collectAsState()
    val hasRealPin = settings.pinCodeHash.isNotBlank() || pinConfigured || AppSecurityManager.hasPinConfigured(context)
    val gate = rememberPinGate(hasRealPin)

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        NoticeBox(
            title = stringResource(R.string.settings_duress_intro_title),
            text = stringResource(R.string.settings_duress_intro),
            accent = MaterialTheme.colorScheme.primary,
            icon = Icons.Filled.Info
        )
        if (readOnly) ReadOnlyNote()
        if (!hasRealPin) {
            NoticeBox(text = stringResource(R.string.settings_duress_need_pin), accent = MaterialTheme.semantic.warning)
        }

        SettingsGroupHeader(Icons.Filled.Shield, stringResource(R.string.settings_decoy_header))
        DuressPinCard(
            isSet = settings.decoyPinCodeHash.isNotBlank(),
            accent = MaterialTheme.semantic.warning,
            enabled = hasRealPin && !readOnly,
            title = stringResource(R.string.settings_decoy_title),
            explanation = stringResource(R.string.settings_decoy_help),
            setLabel = stringResource(R.string.settings_decoy_set),
            changeLabel = stringResource(R.string.settings_decoy_change),
            saveLabel = stringResource(R.string.settings_decoy_save),
            gate = gate,
            gateTitle = stringResource(R.string.settings_gate_decoy_title),
            gateDesc = stringResource(R.string.settings_gate_decoy_desc),
            onSave = { pin, verified -> viewModel.updateDecoyPin(pin, verified) },
            onClear = { verified -> viewModel.clearDecoyPin(verified) },
            testTagPrefix = "decoy_pin"
        )

        SettingsGroupHeader(Icons.Filled.Delete, stringResource(R.string.settings_panic_header))
        DuressPinCard(
            isSet = settings.panicPinCodeHash.isNotBlank(),
            accent = MaterialTheme.semantic.danger,
            enabled = hasRealPin && !readOnly,
            title = stringResource(R.string.settings_panic_title),
            explanation = stringResource(R.string.settings_panic_help),
            setLabel = stringResource(R.string.settings_panic_set),
            changeLabel = stringResource(R.string.settings_panic_change),
            saveLabel = stringResource(R.string.settings_panic_save),
            gate = gate,
            gateTitle = stringResource(R.string.settings_gate_panic_title),
            gateDesc = stringResource(R.string.settings_gate_panic_desc),
            onSave = { pin, verified -> viewModel.updatePanicPin(pin, verified) },
            onClear = { verified -> viewModel.clearPanicPin(verified) },
            testTagPrefix = "panic_pin",
            warning = stringResource(R.string.settings_panic_warning)
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DuressPinCard(
    isSet: Boolean,
    accent: Color,
    enabled: Boolean,
    title: String,
    explanation: String,
    setLabel: String,
    changeLabel: String,
    saveLabel: String,
    gate: PinGate,
    gateTitle: String,
    gateDesc: String,
    onSave: (String, VerifiedPin) -> Unit,
    onClear: (VerifiedPin) -> Unit,
    testTagPrefix: String,
    warning: String? = null
) {
    var editing by remember { mutableStateOf(false) }
    var verified by remember { mutableStateOf(VerifiedPin.NotRequired) }

    SettingsCard(borderColor = if (isSet) accent else null, modifier = Modifier.testTag("${testTagPrefix}_card")) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            StatusPill(
                text = stringResource(if (isSet) R.string.settings_status_on else R.string.settings_status_not_set),
                accent = if (isSet) accent else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Text(explanation, style = MaterialTheme.typography.bodyMedium)
        if (warning != null) NoticeBox(text = warning, accent = accent)

        if (!editing) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SettingsActionButton(
                    text = if (isSet) changeLabel else setLabel,
                    enabled = enabled,
                    testTag = "setup_${testTagPrefix}_button",
                    onClick = {
                        gate.require(gateTitle, gateDesc) { pin ->
                            verified = pin
                            editing = true
                        }
                    }
                )
                if (isSet) {
                    SettingsActionButton(
                        text = stringResource(R.string.settings_turn_off),
                        enabled = enabled,
                        testTag = "clear_${testTagPrefix}_button",
                        onClick = { gate.require(gateTitle, gateDesc) { pin -> onClear(pin) } }
                    )
                }
            }
        } else {
            PinEntryForm(
                title = setLabel,
                requireConfirm = true,
                saveLabel = saveLabel,
                accent = accent,
                onCancel = {
                    editing = false
                    verified = VerifiedPin.NotRequired
                },
                onSave = { pin ->
                    onSave(pin, verified)
                    verified = VerifiedPin.NotRequired
                    editing = false
                },
                testTagPrefix = testTagPrefix
            )
        }
    }
}
