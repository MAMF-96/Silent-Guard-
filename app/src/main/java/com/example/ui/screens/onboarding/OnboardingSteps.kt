package com.example.ui.screens.onboarding

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.permissions.PermissionManager
import com.example.recording.RecordingState
import com.example.security.AppSecurityManager
import com.example.trigger.BackgroundTriggerSetup
import com.example.ui.screens.onboarding.guide.GuideExpander
import com.example.ui.screens.onboarding.guide.GuideTopic
import com.example.ui.screens.errorTitle
import com.example.ui.screens.findActivity
import com.example.ui.screens.sequenceLabel
import com.example.ui.theme.LocalGlass
import com.example.ui.theme.semantic
import com.example.ui.viewmodel.MainViewModel
import com.example.ui.viewmodel.SettingsViewModel

@Composable
internal fun PermissionsStep(viewModel: MainViewModel) {
    val context = LocalContext.current
    val protection by viewModel.protectionState.collectAsStateWithLifecycle()
    RefreshProtectionOnResume(viewModel)

    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        viewModel.refreshProtectionStatus()
        val activity = context.findActivity()
        if (activity != null && results.any { !it.value && !activity.shouldShowRequestPermissionRationale(it.key) }) {
            PermissionManager.openAppSettings(context)
        }
    }

    Body(R.string.onboarding_permissions_intro)
    StatusLine(R.string.onboarding_permission_camera, protection.cameraPermission)
    StatusLine(R.string.onboarding_permission_mic, protection.micPermission)
    StatusLine(R.string.onboarding_permission_notifications, protection.notificationsEnabled)

    val allGranted = protection.cameraPermission && protection.micPermission && protection.notificationsEnabled
    if (!allGranted) {
        Button(
            onClick = {
                val wanted = buildList {
                    add(Manifest.permission.CAMERA)
                    add(Manifest.permission.RECORD_AUDIO)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        add(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }
                launcher.launch(wanted.toTypedArray())
            },
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
        ) {
            Text(stringResource(R.string.onboarding_permissions_allow))
        }
        TextButton(onClick = { PermissionManager.openAppSettings(context) }) {
            Text(stringResource(R.string.onboarding_app_settings))
        }
        GuideExpander(GuideTopic.CAPTURE)
    }
}

@Composable
internal fun PinStep(settingsViewModel: SettingsViewModel) {
    val hasPin by AppSecurityManager.pinConfiguredState.collectAsStateWithLifecycle()
    // Result text from the security layer (e.g. why the PIN was refused).
    val message by settingsViewModel.aliasSwitchMessage.collectAsStateWithLifecycle()
    var pin by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var mismatch by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { settingsViewModel.clearAliasMessage() }

    Body(R.string.onboarding_pin_intro)
    if (hasPin) {
        StatusLine(R.string.onboarding_pin_set, true)
        Body(R.string.onboarding_pin_change_hint)
        return
    }

    fun digits(input: String) = input.filter { it in '0'..'9' }.take(AppSecurityManager.MAX_PIN_LENGTH)

    PinField(pin, R.string.onboarding_pin_label, "onboarding_pin") {
        pin = digits(it)
        mismatch = false
    }
    PinField(confirm, R.string.onboarding_pin_confirm_label, "onboarding_pin_confirm") {
        confirm = digits(it)
        mismatch = false
    }
    val error = if (mismatch) stringResource(R.string.onboarding_pin_mismatch) else message
    if (error != null) {
        Text(
            text = error,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive }
        )
    }
    Button(
        onClick = {
            if (pin != confirm) {
                mismatch = true
            } else {
                settingsViewModel.setPinCode(pin)
            }
        },
        enabled = pin.length >= AppSecurityManager.MIN_PIN_LENGTH && confirm.isNotEmpty(),
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
    ) {
        Text(stringResource(R.string.onboarding_pin_save))
    }
}

@Composable
private fun PinField(value: String, label: Int, tag: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(stringResource(label)) },
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
        modifier = Modifier.fillMaxWidth().testTag(tag)
    )
}

/** Prominent disclosure with explicit consent (D8), shown before system accessibility settings. */
@Composable
internal fun TriggerStep(viewModel: MainViewModel, settingsViewModel: SettingsViewModel, onDecline: () -> Unit) {
    val context = LocalContext.current
    val protection by viewModel.protectionState.collectAsStateWithLifecycle()
    val message by settingsViewModel.aliasSwitchMessage.collectAsStateWithLifecycle()
    RefreshProtectionOnResume(viewModel)
    LaunchedEffect(Unit) { settingsViewModel.clearAliasMessage() }

    Body(R.string.onboarding_trigger_what)
    Body(R.string.onboarding_trigger_reads)
    Body(R.string.onboarding_trigger_privacy)
    Body(R.string.onboarding_trigger_how)

    StatusLine(R.string.onboarding_trigger_enabled, protection.triggerEnabled)
    StatusLine(R.string.onboarding_trigger_service, protection.accessibilityEnabled)
    message?.let {
        Text(
            text = it,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
        )
    }

    if (!protection.triggerEnabled || !protection.accessibilityEnabled) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(
                onClick = onDecline,
                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("onboarding_decline")
            ) {
                Text(stringResource(R.string.onboarding_trigger_decline))
            }
            Button(
                onClick = {
                    if (!protection.triggerEnabled) {
                        settingsViewModel.toggleHardwareTriggerService(context.applicationContext, true)
                    }
                    if (!protection.accessibilityEnabled) {
                        BackgroundTriggerSetup.openAccessibilitySettings(context)
                    }
                },
                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("onboarding_agree")
            ) {
                Text(stringResource(R.string.onboarding_trigger_agree))
            }
        }
        // Android 13+ blocks accessibility for sideloaded apps until the user allows it in App info.
        Body(R.string.onboarding_trigger_restricted)
        TextButton(onClick = { PermissionManager.openAppSettings(context) }) {
            Text(stringResource(R.string.onboarding_app_settings))
        }
        // Shown only after Agree, so the guide's own settings shortcut can't bypass Decline.
        if (protection.triggerEnabled) {
            GuideExpander(GuideTopic.ACCESSIBILITY)
            GuideExpander(GuideTopic.BANKING)
        }
    }
}

@Composable
internal fun BatteryStep(viewModel: MainViewModel) {
    val context = LocalContext.current
    val protection by viewModel.protectionState.collectAsStateWithLifecycle()
    RefreshProtectionOnResume(viewModel)

    Body(R.string.onboarding_battery_intro)
    StatusLine(R.string.onboarding_battery_status, protection.batteryOptimizationIgnored)
    if (!protection.batteryOptimizationIgnored) {
        Button(
            onClick = { BackgroundTriggerSetup.requestIgnoreBatteryOptimizations(context) },
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
        ) {
            Text(stringResource(R.string.onboarding_battery_allow))
        }
        GuideExpander(GuideTopic.BATTERY)
    }
}

@Composable
internal fun TestStep(viewModel: MainViewModel) {
    val settings by viewModel.userSettings.collectAsStateWithLifecycle()
    val protection by viewModel.protectionState.collectAsStateWithLifecycle()
    val state by viewModel.recordingState.collectAsStateWithLifecycle()
    RefreshProtectionOnResume(viewModel)
    // Don't show a failure left over from before the test.
    LaunchedEffect(Unit) {
        if (viewModel.recordingState.value is RecordingState.Error) viewModel.resetRecordingError()
    }

    if (!protection.triggerEnabled) {
        Body(R.string.onboarding_test_disabled)
        return
    }
    Text(
        text = stringResource(
            R.string.onboarding_test_press,
            stringResource(sequenceLabel(settings.hardwareSequenceType))
        ),
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onBackground
    )
    Body(R.string.onboarding_test_note)
    // Volume keys also work while this screen is open, so success here alone doesn't prove the service runs.
    if (!protection.accessibilityBound) {
        Text(
            text = stringResource(R.string.onboarding_test_foreground_only),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.semantic.warning
        )
    }

    val current = state
    val result = when (current) {
        is RecordingState.Active -> stringResource(R.string.onboarding_test_success, current.formattedDuration)
        is RecordingState.Error -> stringResource(errorTitle(current.errorType))
        RecordingState.Preparing, RecordingState.Starting -> stringResource(R.string.onboarding_test_starting)
        is RecordingState.Completed -> stringResource(R.string.onboarding_test_saved)
        is RecordingState.Stopping, RecordingState.Saving -> stringResource(R.string.onboarding_test_saving)
        RecordingState.Idle -> stringResource(R.string.onboarding_test_waiting)
    }
    Text(
        text = result,
        style = MaterialTheme.typography.titleLarge,
        color = if (current is RecordingState.Error) {
            MaterialTheme.colorScheme.error
        } else {
            MaterialTheme.colorScheme.primary
        },
        // The running timer would be re-announced every second, so only other states are live.
        modifier = if (current is RecordingState.Active) {
            Modifier
        } else {
            Modifier.semantics { liveRegion = LiveRegionMode.Polite }
        }
    )
    if (current is RecordingState.Active) {
        Button(
            onClick = { viewModel.stopRecording("Setup trigger test finished") },
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
        ) {
            Text(stringResource(R.string.onboarding_test_stop))
        }
    }
}

@Composable
private fun RefreshProtectionOnResume(viewModel: MainViewModel) {
    LifecycleResumeEffect(Unit) {
        viewModel.refreshProtectionStatus()
        onPauseOrDispose { }
    }
}

@Composable
private fun Body(text: Int) {
    Text(
        text = stringResource(text),
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun StatusLine(label: Int, done: Boolean) {
    val state = stringResource(if (done) R.string.onboarding_status_done else R.string.onboarding_status_todo)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(LocalGlass.current.fill)
            .border(
                1.dp,
                if (done) MaterialTheme.semantic.success.copy(alpha = 0.45f) else LocalGlass.current.border,
                RoundedCornerShape(12.dp)
            )
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .semantics(mergeDescendants = true) { stateDescription = state }
    ) {
        Icon(
            imageVector = if (done) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked,
            contentDescription = null,
            tint = if (done) MaterialTheme.semantic.success else MaterialTheme.colorScheme.onSurfaceVariant
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(label),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onBackground
            )
        }
    }
}
