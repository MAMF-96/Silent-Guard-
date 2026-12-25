package com.example.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import com.example.R
import com.example.trigger.BackgroundTriggerSetup
import com.example.trigger.HardwareKeyStep
import com.example.trigger.HardwareTriggerController
import com.example.trigger.ProtectionStatus
import com.example.ui.viewmodel.SettingsViewModel

/** Triggers & background protection. Protected controls are read-only outside a real-PIN session. */
@Composable
internal fun TriggerSettingsSection(viewModel: SettingsViewModel) {
    val context = LocalContext.current
    val settings by viewModel.userSettings.collectAsState()
    val readOnly by viewModel.protectedSettingsReadOnly.collectAsState()
    val protection by ProtectionStatus.state.collectAsState()

    var showConsent by remember { mutableStateOf(false) }
    var showBattery by remember { mutableStateOf(false) }
    var showInstructions by rememberSaveable { mutableStateOf(false) }

    LifecycleResumeEffect(Unit) {
        ProtectionStatus.refresh(context)
        onPauseOrDispose { }
    }
    LaunchedEffect(settings.hardwareTriggerServiceEnabled, settings.shakeTriggerEnabled) {
        ProtectionStatus.refresh(context)
    }
    // Hide the step-by-step guide once the service is on.
    LaunchedEffect(protection.accessibilityEnabled) {
        if (protection.accessibilityEnabled) showInstructions = false
    }

    if (showConsent) {
        AccessibilityConsentDialog(
            onAgree = {
                showConsent = false
                showInstructions = true
                BackgroundTriggerSetup.openAccessibilitySettings(context)
            },
            onDecline = { showConsent = false }
        )
    }
    if (showBattery) {
        BatteryExplanationDialog(
            onAllow = {
                showBattery = false
                BackgroundTriggerSetup.requestIgnoreBatteryOptimizations(context)
            },
            onDismiss = { showBattery = false }
        )
    }

    val videoLabel = stringResource(R.string.settings_trigger_video)
    val photoLabel = stringResource(R.string.settings_trigger_photo)
    val audioLabel = stringResource(R.string.settings_trigger_audio)

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        SettingsGroupHeader(Icons.Filled.Shield, stringResource(R.string.settings_protection_header))
        ProtectionStatusCard(
            state = protection,
            onRequestAccessibilityConsent = { showConsent = true },
            onRequestBatteryExplanation = { showBattery = true },
            onRestartService = { viewModel.restartBackgroundService(context) }
        )
        if (showInstructions && !protection.accessibilityEnabled) {
            AccessibilityInstructionsCard(
                onOpenAgain = { BackgroundTriggerSetup.openAccessibilitySettings(context) },
                onDismiss = { showInstructions = false }
            )
        }

        if (settings.hardwareTriggerServiceEnabled) {
            BankingAppsCard(
                serviceOn = protection.accessibilityEnabled,
                readOnly = readOnly,
                onRefresh = { ProtectionStatus.refresh(context) }
            )
        }

        SettingsGroupHeader(Icons.Filled.FlashOn, stringResource(R.string.settings_listener_header))
        SettingsCard {
            if (readOnly) ReadOnlyNote()
            SettingSwitchRow(
                title = stringResource(R.string.settings_listener_title),
                description = stringResource(R.string.settings_listener_desc),
                checked = settings.hardwareTriggerServiceEnabled,
                onCheckedChange = { enable ->
                    // Turning on without the accessibility service: ask for consent first.
                    if (enable && !protection.accessibilityEnabled) showConsent = true
                    viewModel.toggleHardwareTriggerService(context, enable)
                },
                enabled = !readOnly,
                testTag = "hardware_service_switch"
            )
            SettingSwitchRow(
                title = stringResource(R.string.settings_boot_title),
                description = stringResource(R.string.settings_boot_desc),
                checked = settings.startAtBootEnabled,
                onCheckedChange = { viewModel.updateStartAtBootEnabled(it) },
                enabled = !readOnly,
                testTag = "start_at_boot_switch"
            )
            TimeoutSlider(
                currentMs = settings.hardwareSequenceTimeoutMs,
                enabled = !readOnly,
                onCommit = { viewModel.updateHardwareSequenceTimeout(it) }
            )
        }

        SettingsGroupHeader(Icons.Filled.Videocam, stringResource(R.string.settings_sequence_video_header))
        SequencePicker(
            title = stringResource(R.string.settings_sequence_video_title),
            current = settings.hardwareSequenceType,
            conflicts = buildMap {
                if (settings.emergencyPhotosEnabled) put(settings.photoSequenceType, photoLabel)
                if (settings.emergencyAudioEnabled) put(settings.audioSequenceType, audioLabel)
            },
            enabled = !readOnly,
            onSelect = { viewModel.updateHardwareSequenceType(it) },
            testTagPrefix = "sequence_a"
        )

        SettingsGroupHeader(Icons.Filled.CameraAlt, stringResource(R.string.settings_sequence_photo_header))
        SequencePicker(
            title = stringResource(R.string.settings_sequence_photo_title),
            current = settings.photoSequenceType,
            conflicts = buildMap {
                if (settings.emergencyAudioEnabled) put(settings.audioSequenceType, audioLabel)
                put(settings.hardwareSequenceType, videoLabel)
            },
            enabled = !readOnly,
            onSelect = { viewModel.updatePhotoSequenceType(it) },
            testTagPrefix = "sequence_b"
        )

        SettingsGroupHeader(Icons.Filled.Mic, stringResource(R.string.settings_sequence_audio_header))
        SequencePicker(
            title = stringResource(R.string.settings_sequence_audio_title),
            current = settings.audioSequenceType,
            conflicts = buildMap {
                if (settings.emergencyPhotosEnabled) put(settings.photoSequenceType, photoLabel)
                put(settings.hardwareSequenceType, videoLabel)
            },
            enabled = !readOnly,
            onSelect = { viewModel.updateAudioSequenceType(it) },
            testTagPrefix = "sequence_c"
        )

        SettingsGroupHeader(Icons.Filled.PlayArrow, stringResource(R.string.settings_test_header))
        TestTriggerCard(
            onSimulate = { viewModel.simulateTriggerKey(context, it) },
            videoSequence = sequenceLabel(settings.hardwareSequenceType),
            timeoutMs = settings.hardwareSequenceTimeoutMs
        )
    }
}

/** Timeout between key presses; writes on release. */
@Composable
private fun TimeoutSlider(currentMs: Long, enabled: Boolean, onCommit: (Long) -> Unit) {
    var value by remember(currentMs) { mutableFloatStateOf(currentMs.toFloat()) }
    val label = stringResource(R.string.settings_timeout_label, value.toLong())
    SettingLabel(label)
    HelpText(stringResource(R.string.settings_timeout_help))
    Slider(
        value = value,
        onValueChange = { value = it },
        onValueChangeFinished = { onCommit(value.toLong()) },
        valueRange = 300f..2000f,
        steps = 16,
        enabled = enabled,
        modifier = Modifier
            .fillMaxWidth()
            .semantics { contentDescription = label }
            .testTag("hardware_timeout_slider")
    )
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        HelpText(stringResource(R.string.settings_timeout_fast))
        HelpText(stringResource(R.string.settings_timeout_slow))
    }
}

/** "Test my trigger": how to verify the real background trigger, plus an in-app simulator. */
@Composable
private fun TestTriggerCard(onSimulate: (HardwareKeyStep) -> Unit, videoSequence: String, timeoutMs: Long) {
    SettingsCard {
        listOf(
            stringResource(R.string.settings_test_step_1),
            stringResource(R.string.settings_test_step_2),
            stringResource(R.string.settings_test_step_3, videoSequence, timeoutMs),
            stringResource(R.string.settings_test_step_4)
        ).forEachIndexed { index, step ->
            Text(
                stringResource(R.string.settings_numbered_step, index + 1, step),
                style = MaterialTheme.typography.bodyMedium
            )
        }
        HelpText(stringResource(R.string.settings_test_note))

        SettingLabel(stringResource(R.string.settings_simulator_title))
        HelpText(stringResource(R.string.settings_simulator_desc))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SettingsActionButton(
                text = stringResource(R.string.settings_simulator_up),
                onClick = { onSimulate(HardwareKeyStep.UP) },
                modifier = Modifier.weight(1f),
                testTag = "test_key_up"
            )
            SettingsActionButton(
                text = stringResource(R.string.settings_simulator_down),
                onClick = { onSimulate(HardwareKeyStep.DOWN) },
                modifier = Modifier.weight(1f),
                testTag = "test_key_down"
            )
        }
        SettingsActionButton(
            text = stringResource(R.string.settings_simulator_reset),
            onClick = { HardwareTriggerController.resetProgress() },
            modifier = Modifier.fillMaxWidth(),
            testTag = "test_key_reset"
        )
    }
}

/** Turn the volume-key accessibility service off before banking apps, and back on after. */
@Composable
private fun BankingAppsCard(serviceOn: Boolean, readOnly: Boolean, onRefresh: () -> Unit) {
    val context = LocalContext.current
    var justTurnedOff by rememberSaveable { mutableStateOf(false) }
    SettingsGroupHeader(Icons.Filled.AccountBalance, stringResource(R.string.settings_banking_header))
    SettingsCard(modifier = Modifier.testTag("banking_apps_card")) {
        HelpText(stringResource(R.string.settings_banking_desc))
        if (serviceOn) {
            SettingsActionButton(
                text = stringResource(R.string.settings_banking_off),
                icon = Icons.Filled.PowerSettingsNew,
                onClick = {
                    if (com.example.service.VolumeKeyAccessibilityService.pause()) {
                        justTurnedOff = true
                        onRefresh()
                    } else {
                        BackgroundTriggerSetup.openTriggerServiceToggle(context)
                    }
                },
                enabled = !readOnly,
                modifier = Modifier.fillMaxWidth(),
                testTag = "banking_turn_off_button"
            )
        } else {
            if (justTurnedOff) {
                Text(
                    text = stringResource(R.string.settings_banking_off_done),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                )
            }
            SettingsActionButton(
                text = stringResource(R.string.settings_banking_on),
                icon = Icons.Filled.PowerSettingsNew,
                onClick = {
                    justTurnedOff = false
                    BackgroundTriggerSetup.openTriggerServiceToggle(context)
                },
                modifier = Modifier.fillMaxWidth(),
                testTag = "banking_turn_on_button"
            )
        }
        HelpText(stringResource(R.string.settings_banking_tile_tip))
    }
}

