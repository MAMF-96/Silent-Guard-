package com.example.ui.screens

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryStd
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.camera.PhotoCaptureState
import com.example.permissions.PermissionManager
import com.example.recording.RecordingErrorType
import com.example.recording.RecordingState
import com.example.security.AppSecurityManager
import com.example.service.HardwareTriggerService
import com.example.trigger.BackgroundTriggerSetup
import com.example.trigger.HardwareSequenceType
import com.example.trigger.ProtectionState
import com.example.ui.components.CyberCard
import com.example.ui.components.IconTile
import com.example.ui.components.rememberReducedMotion
import com.example.ui.screens.onboarding.OnboardingStep
import com.example.ui.theme.LocalGlass
import com.example.ui.theme.monoFont
import com.example.ui.theme.semantic
import com.example.ui.viewmodel.MainViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Date

private const val HOLD_TO_STOP_MS = 1000

@Composable
fun DashboardScreen(
    viewModel: MainViewModel,
    onNavigateToCamera: () -> Unit,
    onNavigateToVault: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    val recordingState by viewModel.recordingState.collectAsStateWithLifecycle()
    val storageStatus by viewModel.storageStatus.collectAsStateWithLifecycle()
    val batteryPct by viewModel.batteryPercentage.collectAsStateWithLifecycle()
    val settings by viewModel.userSettings.collectAsStateWithLifecycle()
    val protection by viewModel.protectionState.collectAsStateWithLifecycle()
    val onboardingDone by viewModel.onboardingDone.collectAsStateWithLifecycle()
    val isDecoyMode by AppSecurityManager.isDecoyMode.collectAsStateWithLifecycle()
    val photoState by viewModel.photoCaptureState.collectAsStateWithLifecycle()
    val photoServiceRunning by viewModel.isPhotoServiceRunning.collectAsStateWithLifecycle()
    val vaultPhotoCount by viewModel.vaultPhotoCount.collectAsStateWithLifecycle()
    val isAudioRecording by viewModel.isAudioRecording.collectAsStateWithLifecycle()
    val audioDuration by viewModel.audioDuration.collectAsStateWithLifecycle()
    val audioError by viewModel.audioError.collectAsStateWithLifecycle()
    val savedAudio by viewModel.lastSavedAudio.collectAsStateWithLifecycle()

    val activeState = recordingState as? RecordingState.Active
    val isRecording = activeState != null
    val isPhotoCapturing = photoServiceRunning || photoState is PhotoCaptureState.Capturing

    LifecycleResumeEffect(Unit) {
        viewModel.refreshProtectionStatus()
        viewModel.refreshStorage()
        onPauseOrDispose { }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        viewModel.refreshStorage()
        viewModel.refreshProtectionStatus()
        // A permanently denied permission shows no dialog: send the user to app settings instead.
        val activity = context.findActivity()
        if (activity != null && results.any { !it.value && !activity.shouldShowRequestPermissionRationale(it.key) }) {
            PermissionManager.openAppSettings(context)
        }
    }

    fun requestCapturePermissions() {
        permissionLauncher.launch(PermissionManager.getRequiredPermissions(settings.recordAudio).toTypedArray())
    }

    fun startVideo() {
        if (PermissionManager.hasCameraPermission(context)) viewModel.toggleRecording() else requestCapturePermissions()
    }

    val snackbar = remember { SnackbarHostState() }
    val videoSavedText = stringResource(R.string.dash_video_saved)
    val photoSavedText = stringResource(R.string.dash_photo_saved)
    val audioSavedText = stringResource(R.string.dash_audio_saved)

    LaunchedEffect(recordingState) {
        val done = recordingState as? RecordingState.Completed ?: return@LaunchedEffect
        if (viewModel.shouldAnnounce("video:${done.sessionId}")) {
            viewModel.refreshStorage()
            snackbar.showSnackbar(videoSavedText)
        }
    }
    LaunchedEffect(photoState) {
        val saved = photoState as? PhotoCaptureState.SingleShotSaved ?: return@LaunchedEffect
        if (viewModel.shouldAnnounce("photo:${saved.timestamp}")) snackbar.showSnackbar(photoSavedText)
    }
    LaunchedEffect(savedAudio) {
        val file = savedAudio ?: return@LaunchedEffect
        if (viewModel.shouldAnnounce("audio:${file.name}")) snackbar.showSnackbar(audioSavedText)
    }

    // Transparent: the navigation scaffold draws the ambient glass backdrop behind every tab.
    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .widthIn(max = 600.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                IconTile(icon = Icons.Filled.Shield, color = MaterialTheme.colorScheme.primary)
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.weight(1f).semantics { heading() }
                )
            }

            // S9/decoy: never reveal or offer to change the protection setup in a decoy session.
            if (!isDecoyMode) {
                if (!onboardingDone) {
                    SetupBanner(onContinue = { viewModel.showOnboardingStep(OnboardingStep.PERMISSIONS) })
                }
                ProtectionCard(
                    state = protection,
                    onFix = { problem ->
                        when (problem) {
                            Problem.TRIGGER_OFF, Problem.ACCESSIBILITY_OFF ->
                                viewModel.showOnboardingStep(OnboardingStep.TRIGGER)
                            Problem.ACCESSIBILITY_STOPPED -> BackgroundTriggerSetup.openAccessibilitySettings(context)
                            Problem.SHAKE_STOPPED -> {
                                HardwareTriggerService.start(context)
                                viewModel.refreshProtectionStatus()
                            }
                            Problem.CAMERA -> permissionLauncher.launch(arrayOf(Manifest.permission.CAMERA))
                            Problem.MICROPHONE -> permissionLauncher.launch(arrayOf(Manifest.permission.RECORD_AUDIO))
                            Problem.NOTIFICATIONS ->
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                    !PermissionManager.hasNotificationPermission(context)
                                ) {
                                    permissionLauncher.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
                                } else {
                                    PermissionManager.openAppSettings(context)
                                }
                            Problem.BATTERY -> BackgroundTriggerSetup.requestIgnoreBatteryOptimizations(context)
                        }
                    }
                )
            }

            val error = recordingState as? RecordingState.Error
            if (error != null) {
                FailureCard(
                    title = stringResource(errorTitle(error.errorType)),
                    detail = error.message,
                    onRetry = {
                        if (PermissionManager.hasCameraPermission(context)) viewModel.retryRecording()
                        else requestCapturePermissions()
                    },
                    onDismiss = viewModel::resetRecordingError
                )
            }

            if (activeState != null) {
                RecordingStatusChip(activeState)
            }

            val videoStartLabel = stringResource(R.string.dash_record_start)
            val videoStopLabel = stringResource(R.string.dash_record_stop)
            HoldToStopSurface(
                isActive = isRecording,
                startLabel = videoStartLabel,
                stopLabel = videoStopLabel,
                onStart = ::startVideo,
                onStop = viewModel::toggleRecording,
                modifier = Modifier.testTag("emergency_record_button")
            ) { progress ->
                RecordCircle(
                    isRecording = isRecording,
                    duration = activeState?.formattedDuration,
                    holdProgress = progress
                )
            }
            Text(
                text = if (isRecording) {
                    stringResource(R.string.dash_hold_hint)
                } else {
                    stringResource(R.string.dash_sequence_hint, stringResource(sequenceLabel(settings.hardwareSequenceType)))
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )

            if (settings.emergencyPhotosEnabled) {
                val photoError = photoState as? PhotoCaptureState.Error
                HoldToStopSurface(
                    isActive = false,
                    startLabel = stringResource(R.string.dash_photo_take),
                    stopLabel = "",
                    onStart = {
                        if (PermissionManager.hasCameraPermission(context)) viewModel.captureSinglePhoto()
                        else requestCapturePermissions()
                    },
                    onStop = {},
                    modifier = Modifier.fillMaxWidth().testTag("emergency_photo_button")
                ) {
                    CaptureRow(
                        icon = Icons.Filled.CameraAlt,
                        title = stringResource(
                            if (isPhotoCapturing) R.string.dash_photo_capturing else R.string.dash_photo_take
                        ),
                        subtitle = photoError?.message ?: stringResource(
                            R.string.dash_photo_subtitle,
                            stringResource(sequenceLabel(settings.photoSequenceType)),
                            if (isDecoyMode) 0 else vaultPhotoCount
                        ),
                        highlight = isPhotoCapturing,
                        isError = photoError != null
                    )
                }
            }

            if (settings.emergencyAudioEnabled) {
                HoldToStopSurface(
                    isActive = isAudioRecording,
                    startLabel = stringResource(R.string.dash_audio_start),
                    stopLabel = stringResource(R.string.dash_audio_stop),
                    onStart = {
                        if (PermissionManager.hasAudioPermission(context)) viewModel.toggleAudioRecording()
                        else permissionLauncher.launch(arrayOf(Manifest.permission.RECORD_AUDIO))
                    },
                    onStop = viewModel::toggleAudioRecording,
                    modifier = Modifier.fillMaxWidth().testTag("emergency_audio_button")
                ) {
                    val failure = audioError
                    CaptureRow(
                        icon = if (isAudioRecording) Icons.Filled.Stop else Icons.Filled.Mic,
                        title = if (isAudioRecording) {
                            stringResource(R.string.dash_audio_recording, audioDuration)
                        } else {
                            stringResource(R.string.dash_audio_start)
                        },
                        subtitle = when {
                            isAudioRecording -> stringResource(R.string.dash_hold_hint)
                            failure != null -> failure
                            else -> stringResource(
                                R.string.dash_sequence_hint,
                                stringResource(sequenceLabel(settings.audioSequenceType))
                            )
                        },
                        highlight = isAudioRecording,
                        isError = failure != null && !isAudioRecording
                    )
                }
            }

            // S9: in decoy mode never reveal real vault usage.
            val vaultPercent = if (isDecoyMode) 0 else {
                storageStatus?.let { (it.usedPercentageOfQuota * 100).toInt() } ?: 0
            }
            DeviceSummary(batteryPct = batteryPct, vaultPercent = vaultPercent, micEnabled = settings.recordAudio)

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                val glass = LocalGlass.current
                val navButtonColors = ButtonDefaults.outlinedButtonColors(
                    containerColor = glass.well,
                    contentColor = MaterialTheme.colorScheme.onSurface
                )
                OutlinedButton(
                    onClick = onNavigateToCamera,
                    shape = MaterialTheme.shapes.medium,
                    colors = navButtonColors,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.weight(1f).heightIn(min = 52.dp).testTag("dashboard_camera_preview_button")
                ) {
                    Icon(Icons.Filled.Videocam, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.dash_open_camera), textAlign = TextAlign.Center)
                }
                OutlinedButton(
                    onClick = onNavigateToVault,
                    shape = MaterialTheme.shapes.medium,
                    colors = navButtonColors,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.weight(1f).heightIn(min = 52.dp).testTag("dashboard_vault_button")
                ) {
                    Icon(Icons.Filled.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.dash_open_vault), textAlign = TextAlign.Center)
                }
            }
        }

        SnackbarHost(hostState = snackbar, modifier = Modifier.align(Alignment.BottomCenter))
    }
}

/**
 * Tap starts; stopping needs a one second hold so a stray touch cannot end a recording (D12).
 * TalkBack's double-tap is already deliberate, so the accessibility click acts directly.
 */
@Composable
private fun HoldToStopSurface(
    isActive: Boolean,
    startLabel: String,
    stopLabel: String,
    onStart: () -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable (holdProgress: Float) -> Unit
) {
    val active by rememberUpdatedState(isActive)
    val start by rememberUpdatedState(onStart)
    val stop by rememberUpdatedState(onStop)
    var holding by remember { mutableStateOf(false) }
    // Captured at press time: the release after a completed hold must not start a new recording.
    var pressedWhileActive by remember { mutableStateOf(false) }
    var focused by remember { mutableStateOf(false) }
    val progress = remember { Animatable(0f) }

    LaunchedEffect(holding) {
        if (holding && pressedWhileActive) {
            val animation = launch { progress.animateTo(1f, tween(HOLD_TO_STOP_MS, easing = LinearEasing)) }
            // Timed with delay, not the animation, so "remove animations" doesn't make the stop instant.
            delay(HOLD_TO_STOP_MS.toLong())
            animation.cancel()
            progress.snapTo(0f)
            if (active) stop()
        } else {
            progress.snapTo(0f)
        }
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .onFocusChanged { focused = it.isFocused }
            .border(
                2.dp,
                if (focused) MaterialTheme.colorScheme.onBackground else Color.Transparent,
                MaterialTheme.shapes.medium
            )
            .onKeyEvent { event ->
                if (event.key != Key.Enter && event.key != Key.DirectionCenter && event.key != Key.Spacebar) {
                    false
                } else {
                    if (event.type == KeyEventType.KeyDown && !holding) {
                        pressedWhileActive = active
                        holding = true
                    } else if (event.type == KeyEventType.KeyUp) {
                        holding = false
                        if (!pressedWhileActive) start()
                    }
                    true
                }
            }
            .focusable()
            .semantics(mergeDescendants = true) {
                role = Role.Button
                onClick(label = if (isActive) stopLabel else startLabel) {
                    if (active) stop() else start()
                    true
                }
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        pressedWhileActive = active
                        holding = true
                        val released = tryAwaitRelease()
                        holding = false
                        if (released && !pressedWhileActive) start()
                    }
                )
            }
    ) {
        content(progress.value)
    }
}

@Composable
private fun RecordCircle(isRecording: Boolean, duration: String?, holdProgress: Float) {
    val accent = if (isRecording) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    val glass = LocalGlass.current
    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(8.dp)) {
        // Outer halo ring: a soft accent wash around the glass core.
        Box(
            modifier = Modifier
                .size(212.dp)
                .clip(CircleShape)
                .background(Brush.radialGradient(listOf(accent.copy(alpha = 0.18f), Color.Transparent)))
                .border(1.dp, accent.copy(alpha = 0.18f), CircleShape)
        )
        Column(
            modifier = Modifier
                .size(184.dp)
                .clip(CircleShape)
                .background(glass.fillStrong)
                .background(
                    Brush.verticalGradient(listOf(accent.copy(alpha = 0.22f), accent.copy(alpha = 0.06f)))
                )
                .border(2.dp, accent, CircleShape)
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = if (isRecording) Icons.Filled.Stop else Icons.Filled.FiberManualRecord,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(44.dp)
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = stringResource(if (isRecording) R.string.dash_record_stop_short else R.string.dash_record_short),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center
            )
            if (duration != null) {
                Text(
                    text = duration,
                    style = MaterialTheme.typography.titleLarge,
                    fontFamily = monoFont,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }
        }
        if (holdProgress > 0f) {
            CircularProgressIndicator(
                progress = { holdProgress },
                modifier = Modifier.size(200.dp),
                color = MaterialTheme.colorScheme.error,
                trackColor = MaterialTheme.colorScheme.error.copy(alpha = 0.15f),
                strokeWidth = 6.dp,
                strokeCap = StrokeCap.Round
            )
        }
    }
}

@Composable
private fun RecordingStatusChip(state: RecordingState.Active) {
    val context = LocalContext.current
    val startedAt = remember(state.sessionId) {
        DateFormat.getTimeFormat(context).format(Date(System.currentTimeMillis() - state.totalDurationMs))
    }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier
            .clip(MaterialTheme.shapes.large)
            .background(LocalGlass.current.fill)
            .background(MaterialTheme.colorScheme.error.copy(alpha = 0.12f))
            .border(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.45f), MaterialTheme.shapes.large)
            .padding(horizontal = 20.dp, vertical = 12.dp)
    ) {
        Text(
            text = stringResource(R.string.dash_recording_since, startedAt),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
        )
        Text(
            text = stringResource(
                if (state.audioEnabled) R.string.dash_segment_audio_on else R.string.dash_segment_audio_off,
                state.segmentIndex
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = stringResource(R.string.background_safety_desc),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun CaptureRow(icon: ImageVector, title: String, subtitle: String, highlight: Boolean, isError: Boolean) {
    val accent = if (highlight) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    val glass = LocalGlass.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 72.dp)
            .clip(MaterialTheme.shapes.large)
            .background(glass.fill)
            .then(if (highlight) Modifier.background(accent.copy(alpha = 0.10f)) else Modifier)
            .border(1.dp, if (highlight) accent else glass.border, MaterialTheme.shapes.large)
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        IconTile(icon = icon, color = accent)
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun SetupBanner(onContinue: () -> Unit) {
    CyberCard(modifier = Modifier.fillMaxWidth().testTag("setup_incomplete_banner")) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            IconTile(icon = Icons.Filled.Info, color = MaterialTheme.colorScheme.primary)
            Text(
                text = stringResource(R.string.dash_setup_incomplete),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            Button(onClick = onContinue, shape = MaterialTheme.shapes.medium) { Text(stringResource(R.string.dash_setup_continue)) }
        }
    }
}

@Composable
private fun FailureCard(title: String, detail: String, onRetry: () -> Unit, onDismiss: () -> Unit) {
    CyberCard(borderColor = MaterialTheme.colorScheme.error, modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(modifier = Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Assertive }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                    Spacer(Modifier.width(8.dp))
                    Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                }
                Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onRetry, shape = MaterialTheme.shapes.medium) { Text(stringResource(R.string.dash_retry)) }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.dash_dismiss)) }
            }
        }
    }
}

private enum class Problem(@StringRes val message: Int, @StringRes val action: Int) {
    TRIGGER_OFF(R.string.dash_problem_trigger_off, R.string.dash_fix_turn_on),
    ACCESSIBILITY_OFF(R.string.dash_problem_accessibility_off, R.string.dash_fix_set_up),
    ACCESSIBILITY_STOPPED(R.string.dash_problem_accessibility_stopped, R.string.dash_fix_open_settings),
    SHAKE_STOPPED(R.string.dash_problem_shake, R.string.dash_fix_restart),
    CAMERA(R.string.dash_problem_camera, R.string.dash_fix_allow),
    MICROPHONE(R.string.dash_problem_microphone, R.string.dash_fix_allow),
    NOTIFICATIONS(R.string.dash_problem_notifications, R.string.dash_fix_allow),
    BATTERY(R.string.dash_problem_battery, R.string.dash_fix_allow)
}

/** Localized mirror of [ProtectionState.problems] and its battery warning, with a fix per entry. */
private fun problemsOf(state: ProtectionState): List<Problem> = buildList {
    if (!state.triggerEnabled) {
        add(Problem.TRIGGER_OFF)
        return@buildList
    }
    if (!state.accessibilityEnabled) add(Problem.ACCESSIBILITY_OFF)
    else if (!state.accessibilityBound) add(Problem.ACCESSIBILITY_STOPPED)
    if (state.shakeEnabled && !state.shakeServiceRunning) add(Problem.SHAKE_STOPPED)
    if (!state.cameraPermission) add(Problem.CAMERA)
    if (!state.micPermission) add(Problem.MICROPHONE)
    if (!state.notificationsEnabled) add(Problem.NOTIFICATIONS)
    if (!state.batteryOptimizationIgnored) add(Problem.BATTERY)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProtectionCard(state: ProtectionState, onFix: (Problem) -> Unit) {
    val armed = state.isFullyArmed
    val accent = if (armed) MaterialTheme.semantic.success else MaterialTheme.semantic.warning
    CyberCard(
        borderColor = accent,
        modifier = Modifier
            .fillMaxWidth()
            .then(if (rememberReducedMotion()) Modifier else Modifier.animateContentSize())
            .testTag("protection_status_card")
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.semantics(mergeDescendants = true) {
                    heading()
                    liveRegion = LiveRegionMode.Polite
                }
            ) {
                IconTile(
                    icon = if (armed) Icons.Filled.VerifiedUser else Icons.Filled.Warning,
                    color = accent,
                    size = 36.dp,
                    iconSize = 18.dp
                )
                Text(
                    text = stringResource(if (armed) R.string.dash_armed else R.string.dash_not_armed),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            problemsOf(state).forEach { problem ->
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = stringResource(problem.message),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(vertical = 12.dp)
                    )
                    TextButton(
                        onClick = { onFix(problem) },
                        modifier = if (problem == Problem.CAMERA) {
                            Modifier.testTag("grant_permissions_button")
                        } else {
                            Modifier
                        }
                    ) {
                        Text(stringResource(problem.action))
                    }
                }
            }
            state.lastFailure?.let {
                Text(
                    text = stringResource(R.string.dash_last_failure, it),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DeviceSummary(batteryPct: Int, vaultPercent: Int, micEnabled: Boolean) {
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        val glass = LocalGlass.current
        listOf(
            Icons.Filled.BatteryStd to stringResource(R.string.dash_battery, batteryPct),
            Icons.Filled.Storage to stringResource(R.string.dash_vault_used, vaultPercent),
            (if (micEnabled) Icons.Filled.Mic else Icons.Filled.MicOff) to
                stringResource(if (micEnabled) R.string.dash_mic_on else R.string.dash_mic_off)
        ).forEach { (icon, label) ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .clip(MaterialTheme.shapes.medium)
                    .background(glass.well)
                    .border(1.dp, glass.border, MaterialTheme.shapes.medium)
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
                Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@StringRes
internal fun sequenceLabel(type: HardwareSequenceType): Int = when (type) {
    HardwareSequenceType.DOWN_UP_DOWN -> R.string.dash_seq_down_up_down
    HardwareSequenceType.UP_DOWN_UP -> R.string.dash_seq_up_down_up
    HardwareSequenceType.UP_UP_DOWN -> R.string.dash_seq_up_up_down
    HardwareSequenceType.DOWN_DOWN_UP -> R.string.dash_seq_down_down_up
}

@StringRes
internal fun errorTitle(type: RecordingErrorType): Int = when (type) {
    RecordingErrorType.PERMISSION_DENIED -> R.string.dash_error_permission
    RecordingErrorType.CAMERA_UNAVAILABLE -> R.string.dash_error_camera
    RecordingErrorType.STORAGE_FULL -> R.string.dash_error_storage
    RecordingErrorType.SERVICE_RESTRICTED -> R.string.dash_error_restricted
    RecordingErrorType.INITIALIZATION_FAILED, RecordingErrorType.UNKNOWN -> R.string.dash_error_generic
}

internal tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
