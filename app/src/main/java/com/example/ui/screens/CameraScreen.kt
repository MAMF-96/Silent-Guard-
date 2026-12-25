package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.hardware.display.DisplayManager
import android.os.Build
import android.text.format.DateFormat
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.lifecycle.awaitInstance
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import com.example.ui.theme.monoFont
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.example.R
import com.example.camera.LensType
import com.example.camera.PhotoCaptureState
import com.example.camera.VideoQualityOption
import com.example.permissions.PermissionManager
import com.example.recording.RecordingErrorType
import com.example.recording.RecordingState
import com.example.security.AppSecurityManager
import com.example.ui.components.CyberCard
import com.example.ui.components.IconTile
import com.example.ui.components.EmergencyPhotoButton
import com.example.ui.components.LensSelector
import com.example.ui.components.TechBadge
import com.example.ui.components.rememberReducedMotion
import com.example.ui.theme.LocalCustomTheme
import com.example.ui.theme.LocalGlass
import com.example.ui.theme.semantic
import com.example.ui.viewmodel.CameraViewModel
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CancellationException

@Composable
fun CameraScreen(
    viewModel: CameraViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val theme = LocalCustomTheme.current
    val danger = MaterialTheme.semantic.danger
    val onDanger = MaterialTheme.semantic.onDanger
    val warning = MaterialTheme.semantic.warning
    val onWarning = MaterialTheme.semantic.onWarning
    val reducedMotion = rememberReducedMotion()

    val availableLenses by viewModel.availableLenses.collectAsState()
    val selectedLens by viewModel.selectedLens.collectAsState()
    val zoomRatio by viewModel.zoomRatio.collectAsState()
    val audioEnabled by viewModel.audioEnabled.collectAsState()
    val recordingState by viewModel.recordingState.collectAsState()

    val userSettings by viewModel.userSettings.collectAsState()
    val emergencyPhotosEnabled = userSettings.emergencyPhotosEnabled
    val photoCaptureState by viewModel.photoCaptureState.collectAsState()
    val isPhotoServiceRunning by viewModel.isPhotoServiceRunning.collectAsState()
    val realPhotoCount by viewModel.vaultPhotoCount.collectAsState()
    // Decoy mode must not reveal the real vault contents.
    val isDecoyMode by AppSecurityManager.isDecoyMode.collectAsState()
    val vaultPhotoCount = if (isDecoyMode) 0 else realPhotoCount
    val isRecordingServiceRunning by viewModel.isRecordingServiceRunning.collectAsState()
    val isPhotoCapturing = isPhotoServiceRunning || photoCaptureState is PhotoCaptureState.Capturing

    val isRecording = recordingState is RecordingState.Active
    val activeState = recordingState as? RecordingState.Active
    // The recording service owns the camera from start-up until it has stopped.
    val isCameraReserved = isRecording || isRecordingServiceRunning || recordingState is RecordingState.Starting

    var hasCameraPermission by remember {
        mutableStateOf(PermissionManager.hasCameraPermission(context))
    }
    var hasAudioPermission by remember {
        mutableStateOf(PermissionManager.hasAudioPermission(context))
    }

    val multiplePermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        hasCameraPermission = results[Manifest.permission.CAMERA] ?: PermissionManager.hasCameraPermission(context)
        hasAudioPermission = results[Manifest.permission.RECORD_AUDIO] ?: PermissionManager.hasAudioPermission(context)
        if (hasCameraPermission) {
            viewModel.detectHardware()
        }
    }

    var boundCamera by remember { mutableStateOf<Camera?>(null) }
    var cameraProviderRef by remember { mutableStateOf<ProcessCameraProvider?>(null) }
    var currentPreviewUseCase by remember { mutableStateOf<Preview?>(null) }
    var cameraStatusNotice by remember { mutableStateOf<String?>(null) }
    var isStealthBlackScreen by remember { mutableStateOf(false) }
    var showStopConfirm by remember { mutableStateOf(false) }
    var dismissedError by remember { mutableStateOf<RecordingState.Error?>(null) }

    val previewView = remember {
        PreviewView(context).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }

    // Reactive camera binding triggered whenever selected lens, permission, or recording state changes
    LaunchedEffect(selectedLens?.id, hasCameraPermission, isCameraReserved) {
        if (!hasCameraPermission || isCameraReserved || selectedLens == null) {
            try {
                currentPreviewUseCase?.let { preview ->
                    cameraProviderRef?.unbind(preview)
                }
                boundCamera = null
                currentPreviewUseCase = null
            } catch (_: Exception) {}
            return@LaunchedEffect
        }

        try {
            val provider = ProcessCameraProvider.awaitInstance(context)
            cameraProviderRef = provider

            val currentLens = selectedLens!!
            val selector = currentLens.facing.toSelector()

            if (provider.hasCamera(selector)) {
                cameraStatusNotice = null

                // Unbind only the preview use case to avoid disconnecting background recording service!
                try {
                    currentPreviewUseCase?.let { provider.unbind(it) }
                } catch (_: Exception) {}

                val preview = Preview.Builder().build().also {
                    it.surfaceProvider = previewView.surfaceProvider
                }
                currentPreviewUseCase = preview

                val camera = provider.bindToLifecycle(
                    lifecycleOwner,
                    selector,
                    preview
                )
                boundCamera = camera

                // Set initial zoom dynamically according to camera capabilities
                try {
                    val zoomState = camera.cameraInfo.zoomState.value
                    val minRatio = zoomState?.minZoomRatio ?: 0.5f
                    val maxRatio = zoomState?.maxZoomRatio ?: 8.0f
                    val targetZoom = if (currentLens.lensType == LensType.ULTRA_WIDE) {
                        minRatio
                    } else {
                        currentLens.defaultZoom.coerceIn(minRatio, maxRatio)
                    }
                    camera.cameraControl.setZoomRatio(targetZoom)
                    viewModel.setZoom(targetZoom)
                } catch (_: Exception) {}
            } else {
                Log.w(TAG, "Camera selector not supported by hardware: ${currentLens.displayName}")
                cameraStatusNotice = context.getString(R.string.camera_sensor_unavailable)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Error binding camera preview", e)
            cameraStatusNotice = context.getString(R.string.camera_in_use)
        }
    }

    // Reactive zoom ratio adjuster that dynamically tracks zoomState
    LaunchedEffect(zoomRatio, boundCamera) {
        val camera = boundCamera ?: return@LaunchedEffect
        val zoomState = camera.cameraInfo.zoomState.value
        val minRatio = zoomState?.minZoomRatio ?: 0.5f
        val maxRatio = zoomState?.maxZoomRatio ?: 8.0f
        val target = zoomRatio.coerceIn(minRatio, maxRatio)
        try {
            camera.cameraControl.setZoomRatio(target)
        } catch (_: Exception) {}
    }

    LaunchedEffect(isRecording) {
        if (!isRecording) {
            showStopConfirm = false
            isStealthBlackScreen = false
        }
    }

    // The activity is not recreated on rotation, so keep the preview's target rotation current.
    // A display listener also catches 180-degree turns, which change no Configuration field.
    DisposableEffect(currentPreviewUseCase) {
        val displayManager = context.getSystemService(DisplayManager::class.java)
        fun applyRotation() {
            val rotation = previewView.display?.rotation ?: return
            currentPreviewUseCase?.targetRotation = rotation
        }
        val listener = object : DisplayManager.DisplayListener {
            override fun onDisplayAdded(displayId: Int) = Unit
            override fun onDisplayRemoved(displayId: Int) = Unit
            override fun onDisplayChanged(displayId: Int) = applyRotation()
        }
        displayManager.registerDisplayListener(listener, null)
        applyRotation()
        onDispose { displayManager.unregisterDisplayListener(listener) }
    }

    // Refresh permissions on resume and cleanup ONLY preview use case on disposal
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasCameraPermission = PermissionManager.hasCameraPermission(context)
                hasAudioPermission = PermissionManager.hasAudioPermission(context)
                if (hasCameraPermission) {
                    viewModel.detectHardware()
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            try {
                // DO NOT call unbindAll()! That would cancel the background RecordingService.
                currentPreviewUseCase?.let { preview ->
                    cameraProviderRef?.unbind(preview)
                }
                boundCamera = null
                currentPreviewUseCase = null
            } catch (_: Exception) {}
        }
    }

    // Transparent: the navigation scaffold draws the ambient glass backdrop.
    Box(
        modifier = modifier
            .fillMaxSize()
    ) {
        // Mode 1: Active Background Recording Session is Running
        if (isRecording) {
            val sessionStartedAt = remember(activeState?.sessionId) {
                System.currentTimeMillis() - (activeState?.totalDurationMs ?: 0L)
            }
            val startedText = remember(sessionStartedAt) {
                DateFormat.getTimeFormat(context).format(Date(sessionStartedAt))
            }
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    // The black overlay covers these controls, so hide them from screen readers too.
                    .then(if (isStealthBlackScreen) Modifier.clearAndSetSemantics {} else Modifier)
                    .verticalScroll(rememberScrollState())
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                CyberCard(
                    borderColor = danger,
                    isAlert = true,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        // Status chip
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = danger,
                            contentColor = onDanger,
                            modifier = Modifier.semantics(mergeDescendants = true) {
                                liveRegion = LiveRegionMode.Polite
                            }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Filled.FiberManualRecord, contentDescription = null, modifier = Modifier.size(14.dp))
                                Text(
                                    text = stringResource(R.string.camera_recording_since, startedText),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        Text(
                            text = activeState?.formattedDuration ?: "00:00",
                            color = theme.textPrimary,
                            style = MaterialTheme.typography.displayMedium,
                            fontWeight = FontWeight.Black,
                            fontFamily = monoFont
                        )

                        Text(
                            text = stringResource(R.string.camera_recording_note),
                            color = theme.textSecondary,
                            style = MaterialTheme.typography.bodyMedium,
                            textAlign = TextAlign.Center
                        )

                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            TechBadge(
                                text = stringResource(R.string.camera_segment, activeState?.segmentIndex ?: 1),
                                accentColor = theme.primary
                            )
                            TechBadge(
                                text = stringResource(
                                    if (activeState?.audioEnabled == true) R.string.camera_audio_on else R.string.camera_audio_muted
                                ),
                                accentColor = if (activeState?.audioEnabled == true) theme.primary else theme.textSecondary
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilledTonalButton(
                                onClick = { isStealthBlackScreen = true },
                                contentPadding = PaddingValues(8.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("stealth_black_screen_button")
                            ) {
                                Icon(Icons.Filled.VisibilityOff, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(stringResource(R.string.camera_black_screen), textAlign = TextAlign.Center)
                            }

                            FilledTonalButton(
                                onClick = {
                                    val homeIntent = Intent(Intent.ACTION_MAIN).apply {
                                        addCategory(Intent.CATEGORY_HOME)
                                        flags = Intent.FLAG_ACTIVITY_NEW_TASK
                                    }
                                    context.startActivity(homeIntent)
                                },
                                contentPadding = PaddingValues(8.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("minimize_to_background_button")
                            ) {
                                Icon(Icons.Filled.Home, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(stringResource(R.string.camera_minimize), textAlign = TextAlign.Center)
                            }
                        }

                        if (emergencyPhotosEnabled) {
                            Button(
                                onClick = { viewModel.capturePhoto() },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = warning,
                                    contentColor = onWarning
                                ),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("lens_snap_photo_during_recording_button")
                            ) {
                                Icon(Icons.Filled.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = if (isPhotoCapturing) {
                                        stringResource(R.string.camera_taking_photo)
                                    } else {
                                        stringResource(R.string.camera_take_photo_count, vaultPhotoCount)
                                    },
                                    fontWeight = FontWeight.Bold,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                                )
                            }
                        }

                        // Stopping asks for confirmation so one stray tap cannot end a recording.
                        Button(
                            onClick = { showStopConfirm = true },
                            colors = ButtonDefaults.buttonColors(containerColor = danger, contentColor = onDanger),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 56.dp)
                                .testTag("camera_screen_stop_button")
                        ) {
                            Icon(Icons.Filled.Stop, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.camera_stop),
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            }

            // Pure Black AMOLED Stealth Overlay
            if (isStealthBlackScreen) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black)
                        .clickable(role = Role.Button) { isStealthBlackScreen = false },
                    contentAlignment = Alignment.BottomCenter
                ) {
                    Text(
                        text = stringResource(R.string.camera_black_screen_wake),
                        color = Color.Gray,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(bottom = 32.dp)
                    )
                }
            }
        } else if (!hasCameraPermission) {
            // Mode 2: Permission Required
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                CyberCard(
                    borderColor = theme.primary,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        IconTile(
                            icon = Icons.Filled.Security,
                            color = theme.primary,
                            size = 72.dp,
                            iconSize = 34.dp,
                            radius = 22.dp
                        )

                        Text(
                            text = stringResource(R.string.camera_permission_title),
                            color = theme.textPrimary,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.semantics { heading() }
                        )

                        Text(
                            text = stringResource(R.string.camera_permission_body),
                            color = theme.textSecondary,
                            style = MaterialTheme.typography.bodyMedium,
                            textAlign = TextAlign.Center
                        )

                        Button(
                            onClick = {
                                val perms = mutableListOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    perms.add(Manifest.permission.POST_NOTIFICATIONS)
                                }
                                multiplePermissionLauncher.launch(perms.toTypedArray())
                            },
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("grant_permissions_button")
                        ) {
                            Text(
                                text = stringResource(R.string.camera_permission_grant),
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center
                            )
                        }

                        Button(
                            onClick = { PermissionManager.openAppSettings(context) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = theme.surfaceElevated,
                                contentColor = theme.textPrimary
                            ),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("open_settings_permissions_button")
                        ) {
                            Text(text = stringResource(R.string.camera_open_settings), textAlign = TextAlign.Center)
                        }
                    }
                }
            }
        } else {
            // Mode 3: Normal Preview & Controls
            val isUltraWide = selectedLens?.lensType == LensType.ULTRA_WIDE
            val previewScale by animateFloatAsState(
                targetValue = if (isUltraWide) 0.82f else 1.0f,
                animationSpec = if (reducedMotion) snap() else spring(),
                label = "preview_scale"
            )

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black),
                contentAlignment = Alignment.Center
            ) {
                AndroidView(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = previewScale
                            scaleY = previewScale
                        }
                        .testTag("camera_preview_surface"),
                    factory = { previewView }
                )

                // Wide-angle guide border if Ultra-Wide is active
                if (isUltraWide) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(20.dp)
                            .border(1.5.dp, theme.primary.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
                    )
                }

                // Reticle Viewfinder overlay
                Box(
                    modifier = Modifier
                        .size(if (isUltraWide) 220.dp else 160.dp)
                        .border(1.dp, theme.primary.copy(alpha = 0.45f), RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.BottomCenter
                ) {
                    if (isUltraWide) {
                        Text(
                            text = stringResource(R.string.camera_ultra_wide),
                            color = Color.White,
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier
                                .padding(bottom = 6.dp)
                                .background(Color.Black.copy(alpha = 0.6f))
                                .padding(horizontal = 6.dp)
                        )
                    }
                }
            }

            // Top Bar & Bottom Panel
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Top Bar: Lens chips (0.5x, 1x, 3x, Front) + Switch Facing button
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(LocalGlass.current.fillStrong)
                        .border(1.dp, LocalGlass.current.borderStrong, RoundedCornerShape(16.dp))
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LensSelector(
                        availableLenses = availableLenses,
                        selectedLens = selectedLens,
                        onLensSelected = { lens ->
                            viewModel.selectLens(lens)
                        }
                    )

                    IconButton(
                        onClick = { viewModel.toggleCameraFacing() },
                        modifier = Modifier.size(48.dp).testTag("camera_switch_facing_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Cameraswitch,
                            contentDescription = stringResource(R.string.camera_switch),
                            tint = theme.primary
                        )
                    }
                }

                // Camera problem notice
                cameraStatusNotice?.let { notice ->
                    CyberCard(borderColor = danger, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = notice,
                            color = theme.textPrimary,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive }
                        )
                    }
                }

                // Recording failure with retry
                val error = recordingState as? RecordingState.Error
                if (error != null && error != dismissedError) {
                    CyberCard(borderColor = danger, isAlert = true, modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.semantics(mergeDescendants = true) {
                                    liveRegion = LiveRegionMode.Assertive
                                }
                            ) {
                                Icon(Icons.Filled.Error, contentDescription = null, tint = danger)
                                Column {
                                    Text(
                                        text = stringResource(R.string.camera_failed_title),
                                        color = theme.textPrimary,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = stringResource(errorMessageRes(error.errorType)),
                                        color = theme.textSecondary,
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                }
                            }
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                TextButton(
                                    onClick = { dismissedError = error },
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Text(stringResource(R.string.camera_dismiss), color = theme.textPrimary)
                                }
                                TextButton(
                                    onClick = { viewModel.startBackgroundRecording() },
                                    modifier = Modifier.heightIn(min = 48.dp).testTag("camera_retry_record_button")
                                ) {
                                    Text(stringResource(R.string.camera_retry), fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }

                // Transitional status
                val transition = when (recordingState) {
                    is RecordingState.Preparing, is RecordingState.Starting -> R.string.camera_starting
                    is RecordingState.Stopping, is RecordingState.Saving -> R.string.camera_saving
                    else -> null
                }
                if (transition != null) {
                    TechBadge(
                        text = stringResource(transition),
                        accentColor = theme.primary,
                        backgroundColor = theme.surface,
                        modifier = Modifier.semantics(mergeDescendants = true) {
                            liveRegion = LiveRegionMode.Polite
                        }
                    )
                }

                // Bottom Panel: Zoom Slider, Quality Selector, Mic Button, Start Session Button
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.BottomCenter
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .background(LocalGlass.current.fillStrong)
                            .border(1.dp, LocalGlass.current.borderStrong, RoundedCornerShape(20.dp))
                            .verticalScroll(rememberScrollState())
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        val currentQuality by viewModel.videoQuality.collectAsState()
                        var showQualityMenu by remember { mutableStateOf(false) }

                        // Row with Zoom Slider Box and Quality Box right beside it!
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            // Zoom Slider Box
                            val activeZoomState = boundCamera?.cameraInfo?.zoomState?.value
                            val sliderMin = activeZoomState?.minZoomRatio ?: selectedLens?.minZoom ?: 0.5f
                            val sliderMax = activeZoomState?.maxZoomRatio ?: selectedLens?.maxZoom ?: 8.0f
                            val effectiveMin = minOf(sliderMin, 0.5f)
                            val effectiveMax = maxOf(sliderMax, effectiveMin + 0.1f)
                            val clampedZoom = zoomRatio.coerceIn(effectiveMin, effectiveMax)
                            val zoomText = String.format(Locale.US, "%.1fx", clampedZoom)
                            val zoomLabel = stringResource(R.string.camera_zoom_label)

                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(LocalGlass.current.well)
                                    .border(1.dp, theme.border, RoundedCornerShape(12.dp))
                                    .padding(horizontal = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = zoomText,
                                    color = theme.textPrimary,
                                    style = MaterialTheme.typography.labelLarge,
                                    modifier = Modifier.clearAndSetSemantics {}
                                )
                                Slider(
                                    value = clampedZoom,
                                    onValueChange = { newZoom ->
                                        viewModel.setZoom(newZoom)
                                        try {
                                            boundCamera?.cameraControl?.setZoomRatio(newZoom)
                                        } catch (_: Exception) {}
                                    },
                                    valueRange = effectiveMin..effectiveMax,
                                    colors = SliderDefaults.colors(
                                        thumbColor = theme.primary,
                                        activeTrackColor = theme.primary,
                                        inactiveTrackColor = theme.surfaceElevated
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .semantics {
                                            contentDescription = zoomLabel
                                            stateDescription = zoomText
                                        }
                                        .testTag("zoom_slider")
                                )
                            }

                            // Quality Box relocated right beside Zoom Box!
                            Box {
                                val qualityDescription = stringResource(
                                    R.string.camera_quality_label,
                                    qualityShortLabel(currentQuality)
                                )
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = theme.surfaceElevated.copy(alpha = 0.85f),
                                    border = BorderStroke(1.dp, theme.primary.copy(alpha = 0.6f)),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .clickable(role = Role.DropdownList) { showQualityMenu = true }
                                        .semantics { contentDescription = qualityDescription }
                                        .testTag("quality_selector_box")
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .padding(horizontal = 10.dp)
                                            .clearAndSetSemantics {},
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.HighQuality,
                                            contentDescription = null,
                                            tint = theme.primary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = qualityShortLabel(currentQuality),
                                            color = theme.textPrimary,
                                            style = MaterialTheme.typography.labelLarge
                                        )
                                    }
                                }

                                DropdownMenu(
                                    expanded = showQualityMenu,
                                    onDismissRequest = { showQualityMenu = false },
                                    modifier = Modifier.background(theme.surfaceElevated)
                                ) {
                                    VideoQualityOption.entries.forEach { q ->
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = if (q == VideoQualityOption.LOWEST) {
                                                        stringResource(R.string.camera_quality_data_saver)
                                                    } else {
                                                        "${q.shortLabel} • ${q.displayName}"
                                                    },
                                                    color = if (q == currentQuality) theme.primary else theme.textPrimary,
                                                    fontWeight = if (q == currentQuality) FontWeight.Bold else FontWeight.Normal
                                                )
                                            },
                                            onClick = {
                                                viewModel.updateVideoQuality(q)
                                                showQualityMenu = false
                                            },
                                            modifier = Modifier.semantics { selected = q == currentQuality }
                                        )
                                    }
                                }
                            }
                        }

                        // Photo capture feedback animation/card if photo just snapped
                        AnimatedVisibility(
                            visible = photoCaptureState is PhotoCaptureState.SingleShotSaved || isPhotoCapturing,
                            enter = fadeIn() + expandVertically(),
                            exit = fadeOut() + shrinkVertically()
                        ) {
                            CyberCard(
                                borderColor = warning,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("lens_photo_saved_feedback_card")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.CameraAlt,
                                        contentDescription = null,
                                        tint = warning,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = stringResource(
                                                if (isPhotoCapturing) R.string.camera_taking_photo else R.string.camera_photo_saved
                                            ),
                                            color = theme.textPrimary,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = stringResource(R.string.camera_photo_count, vaultPhotoCount),
                                            color = theme.textSecondary,
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                    }
                                }
                            }
                        }

                        // Mic, optional photo shutter, and video record
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Button(
                                onClick = { viewModel.toggleAudio() },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (audioEnabled) theme.primary.copy(alpha = 0.2f) else theme.surfaceElevated,
                                    contentColor = theme.textPrimary
                                ),
                                shape = RoundedCornerShape(8.dp),
                                contentPadding = PaddingValues(8.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("mic_toggle_button")
                            ) {
                                Icon(
                                    imageVector = if (audioEnabled) Icons.Filled.Mic else Icons.Filled.MicOff,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = stringResource(if (audioEnabled) R.string.camera_mic_on else R.string.camera_mic_off),
                                    fontWeight = FontWeight.Bold,
                                    textAlign = TextAlign.Center
                                )
                            }

                            if (emergencyPhotosEnabled) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier.testTag("lens_photo_shutter_column")
                                ) {
                                    EmergencyPhotoButton(
                                        isCapturing = isPhotoCapturing,
                                        photoCount = vaultPhotoCount,
                                        buttonSize = 78.dp,
                                        onClick = { viewModel.capturePhoto() },
                                        modifier = Modifier.testTag("lens_photo_shutter_button")
                                    )
                                    Spacer(modifier = Modifier.height(3.dp))
                                    Text(
                                        text = stringResource(R.string.camera_photo_shutter),
                                        color = theme.textSecondary,
                                        style = MaterialTheme.typography.labelMedium,
                                        modifier = Modifier.clearAndSetSemantics {}
                                    )
                                }
                            }

                            Button(
                                onClick = { viewModel.startBackgroundRecording() },
                                enabled = transition == null,
                                colors = ButtonDefaults.buttonColors(containerColor = danger, contentColor = onDanger),
                                shape = RoundedCornerShape(8.dp),
                                contentPadding = PaddingValues(8.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("camera_start_record_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.FiberManualRecord,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = stringResource(R.string.camera_record),
                                    fontWeight = FontWeight.Bold,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showStopConfirm && isRecording) {
        AlertDialog(
            onDismissRequest = { showStopConfirm = false },
            title = { Text(stringResource(R.string.camera_stop_confirm_title)) },
            text = { Text(stringResource(R.string.camera_stop_confirm_body), color = theme.textSecondary) },
            confirmButton = {
                Button(
                    onClick = {
                        showStopConfirm = false
                        viewModel.stopRecording()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = danger, contentColor = onDanger),
                    modifier = Modifier.heightIn(min = 48.dp).testTag("camera_confirm_stop_button")
                ) {
                    Text(stringResource(R.string.camera_stop))
                }
            },
            dismissButton = {
                TextButton(onClick = { showStopConfirm = false }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.camera_keep_recording), color = theme.textPrimary)
                }
            },
            containerColor = theme.surfaceElevated
        )
    }
}

@Composable
private fun qualityShortLabel(quality: VideoQualityOption): String =
    if (quality == VideoQualityOption.LOWEST) stringResource(R.string.camera_quality_low) else quality.shortLabel

private fun errorMessageRes(type: RecordingErrorType): Int = when (type) {
    RecordingErrorType.PERMISSION_DENIED -> R.string.camera_error_permission
    RecordingErrorType.CAMERA_UNAVAILABLE -> R.string.camera_error_camera
    RecordingErrorType.STORAGE_FULL -> R.string.camera_error_storage
    RecordingErrorType.SERVICE_RESTRICTED -> R.string.camera_error_restricted
    RecordingErrorType.INITIALIZATION_FAILED,
    RecordingErrorType.UNKNOWN -> R.string.camera_error_unknown
}

private const val TAG = "CameraScreen"
