package com.example.ui.screens

import android.Manifest
import android.os.Build
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.camera.lifecycle.awaitInstance
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import android.content.Intent
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.foundation.clickable
import com.example.camera.CameraFacing
import com.example.camera.LensInfo
import com.example.camera.LensType
import com.example.permissions.PermissionManager
import com.example.recording.RecordingState
import com.example.camera.PhotoCaptureState
import com.example.ui.components.CyberCard
import com.example.ui.components.EmergencyPhotoButton
import com.example.ui.components.LensSelector
import com.example.ui.components.TechBadge
import com.example.ui.theme.AmberStatus
import com.example.ui.theme.LocalCustomTheme
import com.example.ui.theme.RedEmergency
import com.example.ui.viewmodel.CameraViewModel
import com.example.security.AppSecurityManager
import kotlinx.coroutines.CancellationException

@Composable
fun CameraScreen(
    viewModel: CameraViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val theme = LocalCustomTheme.current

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
                cameraStatusNotice = "Sensor not available on this device"
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Error binding camera preview", e)
            cameraStatusNotice = "Camera in use or unavailable: ${e.localizedMessage}"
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

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(theme.background)
    ) {
        // Mode 1: Active Background Recording Session is Running
        if (isRecording) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                CyberCard(
                    borderColor = RedEmergency,
                    isAlert = true,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "● BACKGROUND RECORDING ACTIVE",
                            color = RedEmergency,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace
                        )

                        Text(
                            text = activeState?.formattedDuration ?: "00:00",
                            color = theme.textPrimary,
                            fontSize = 40.sp,
                            fontWeight = FontWeight.Black,
                            fontFamily = FontFamily.Monospace,
                            letterSpacing = 2.sp
                        )

                        Text(
                            text = "Foreground service recording is active. Screen preview is paused to save battery.",
                            color = theme.textMuted,
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                            lineHeight = 16.sp
                        )

                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            TechBadge(
                                text = "SEGMENT #${activeState?.segmentIndex ?: 1}",
                                accentColor = theme.primary
                            )
                            TechBadge(
                                text = if (activeState?.audioEnabled == true) "AUDIO ON" else "AUDIO MUTED",
                                accentColor = if (activeState?.audioEnabled == true) theme.primary else theme.textMuted
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilledTonalButton(
                                onClick = { isStealthBlackScreen = true },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("stealth_black_screen_button")
                            ) {
                                Icon(Icons.Filled.VisibilityOff, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("STEALTH SCREEN", fontSize = 10.sp, fontFamily = FontFamily.Monospace)
                            }

                            FilledTonalButton(
                                onClick = {
                                    val homeIntent = Intent(Intent.ACTION_MAIN).apply {
                                        addCategory(Intent.CATEGORY_HOME)
                                        flags = Intent.FLAG_ACTIVITY_NEW_TASK
                                    }
                                    context.startActivity(homeIntent)
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("minimize_to_background_button")
                            ) {
                                Icon(Icons.Filled.Home, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("MINIMIZE APP", fontSize = 10.sp, fontFamily = FontFamily.Monospace)
                            }
                        }

                        if (emergencyPhotosEnabled) {
                            Button(
                                onClick = { viewModel.capturePhoto() },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = AmberStatus,
                                    contentColor = Color.Black
                                ),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(44.dp)
                                    .testTag("lens_snap_photo_during_recording_button")
                            ) {
                                Icon(Icons.Filled.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = if (isPhotoCapturing) "SNAPPING STILL PHOTO..." else "SNAP CONCURRENT PHOTO ($vaultPhotoCount)",
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp
                                )
                            }
                        }

                        Button(
                            onClick = { viewModel.stopRecording() },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = RedEmergency,
                                contentColor = Color.White
                            ),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("camera_screen_stop_button")
                        ) {
                            Icon(Icons.Filled.Stop, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "STOP RECORDING SESSION",
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold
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
                        .clickable { isStealthBlackScreen = false },
                    contentAlignment = Alignment.BottomCenter
                ) {
                    Text(
                        text = "Stealth Mode Active • Tap anywhere to wake",
                        color = Color.DarkGray,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.padding(bottom = 32.dp)
                    )
                }
            }
        } else if (!hasCameraPermission) {
            // Mode 2: Permission Required
            Column(
                modifier = Modifier
                    .fillMaxSize()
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
                        Icon(
                            imageVector = Icons.Filled.Security,
                            contentDescription = null,
                            tint = theme.primary,
                            modifier = Modifier.size(48.dp)
                        )

                        Text(
                            text = "CAMERA PERMISSION REQUIRED",
                            color = theme.textPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace
                        )

                        Text(
                            text = "Camera access is needed to preview lenses and capture safety video sessions.",
                            color = theme.textMuted,
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace
                        )

                        Button(
                            onClick = {
                                val perms = mutableListOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    perms.add(Manifest.permission.POST_NOTIFICATIONS)
                                }
                                multiplePermissionLauncher.launch(perms.toTypedArray())
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = theme.primary,
                                contentColor = if (theme.isDark) Color(0xFF0A0E17) else Color.White
                            ),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.fillMaxWidth().testTag("grant_permissions_button")
                        ) {
                            Text(
                                text = "GRANT CAMERA & MIC ACCESS",
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        Button(
                            onClick = { PermissionManager.openAppSettings(context) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = theme.surfaceElevated,
                                contentColor = theme.textPrimary
                            ),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.fillMaxWidth().testTag("open_settings_permissions_button")
                        ) {
                            Text(
                                text = "OPEN PHONE SETTINGS",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp
                            )
                        }
                    }
                }
            }
        } else {
            // Mode 3: Normal Preview & Controls
            val isUltraWide = selectedLens?.lensType == LensType.ULTRA_WIDE
            val previewScale by animateFloatAsState(
                targetValue = if (isUltraWide) 0.82f else 1.0f,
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
                            text = "0.5x ULTRA-WIDE FOV",
                            color = theme.primary,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier.padding(bottom = 6.dp)
                        )
                    }
                }
            }

            // Status message toast banner if front camera hardware not found
            if (cameraStatusNotice != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 80.dp, start = 20.dp, end = 20.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CyberCard(borderColor = RedEmergency) {
                        Text(
                            text = cameraStatusNotice!!,
                            color = RedEmergency,
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
            }

            // Top Bar & Bottom Panel
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                // Top Bar: Lens chips (0.5x, 1x, 3x, Front) + Switch Facing button
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(theme.surface.copy(alpha = 0.90f))
                        .border(1.dp, theme.border, RoundedCornerShape(12.dp))
                        .padding(horizontal = 10.dp, vertical = 8.dp),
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
                        modifier = Modifier.testTag("camera_switch_facing_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Cameraswitch,
                            contentDescription = "Switch Camera Facing",
                            tint = theme.primary
                        )
                    }
                }

                // Bottom Panel: Zoom Slider, Quality Selector, Mic Button, Start Session Button
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(theme.surface.copy(alpha = 0.92f))
                        .border(1.dp, theme.primary.copy(alpha = 0.3f), RoundedCornerShape(16.dp))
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

                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(theme.surfaceElevated.copy(alpha = 0.7f))
                                .border(1.dp, theme.border, RoundedCornerShape(8.dp))
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "ZOOM ${String.format(java.util.Locale.US, "%.1fx", clampedZoom)}",
                                color = theme.textMuted,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold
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
                                    .testTag("zoom_slider")
                            )
                        }

                        // Quality Box relocated right beside Zoom Box!
                        Box {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = theme.surfaceElevated.copy(alpha = 0.85f),
                                border = BorderStroke(1.dp, theme.primary.copy(alpha = 0.6f)),
                                modifier = Modifier
                                    .clickable { showQualityMenu = true }
                                    .testTag("quality_selector_box")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.HighQuality,
                                        contentDescription = "Video Quality",
                                        tint = theme.primary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = currentQuality.shortLabel,
                                        color = theme.primary,
                                        fontSize = 11.sp,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }

                            DropdownMenu(
                                expanded = showQualityMenu,
                                onDismissRequest = { showQualityMenu = false },
                                modifier = Modifier.background(theme.surfaceElevated)
                            ) {
                                com.example.camera.VideoQualityOption.entries.forEach { q ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = "${q.shortLabel} • ${q.displayName}",
                                                color = if (q == currentQuality) theme.primary else theme.textPrimary,
                                                fontWeight = if (q == currentQuality) FontWeight.Bold else FontWeight.Normal,
                                                fontFamily = FontFamily.Monospace,
                                                fontSize = 11.sp
                                            )
                                        },
                                        onClick = {
                                            viewModel.updateVideoQuality(q)
                                            showQualityMenu = false
                                        }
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
                            borderColor = AmberStatus,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("lens_photo_saved_feedback_card")
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.CameraAlt,
                                    contentDescription = null,
                                    tint = AmberStatus,
                                    modifier = Modifier.size(20.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (isPhotoCapturing) "SNAPPING INSTANT PHOTO..." else "PHOTO SAVED TO SECURE VAULT",
                                        color = AmberStatus,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = FontFamily.Monospace
                                    )
                                    Text(
                                        text = "Vault photo count: $vaultPhotoCount",
                                        color = theme.textMuted,
                                        fontSize = 10.sp,
                                        fontFamily = FontFamily.Monospace
                                    )
                                }
                            }
                        }
                    }

                    if (emergencyPhotosEnabled) {
                        // Dual Controls Bar: Mic, Prominent Photo Shutter Button, and Video Record Button
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // Mic Toggle Button
                            Button(
                                onClick = { viewModel.toggleAudio() },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (audioEnabled) theme.primary.copy(alpha = 0.2f) else theme.surfaceElevated,
                                    contentColor = if (audioEnabled) theme.primary else theme.textMuted
                                ),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.testTag("mic_toggle_button")
                            ) {
                                Icon(
                                    imageVector = if (audioEnabled) Icons.Filled.Mic else Icons.Filled.MicOff,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = if (audioEnabled) "MIC" else "MUTED",
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            // Prominent Photo Shutter Button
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
                                    text = "PHOTO SHUTTER",
                                    color = if (isPhotoCapturing) AmberStatus else theme.textSecondary,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace
                                )
                            }

                            // Start Video Session Button
                            Button(
                                onClick = { viewModel.startBackgroundRecording() },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = RedEmergency,
                                    contentColor = Color.White
                                ),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.testTag("camera_start_record_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.FiberManualRecord,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "RECORD",
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    } else {
                        // Bottom Row: Audio Toggle & Record Button
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // Mic Button
                            Button(
                                onClick = { viewModel.toggleAudio() },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (audioEnabled) theme.primary.copy(alpha = 0.2f) else theme.surfaceElevated,
                                    contentColor = if (audioEnabled) theme.primary else theme.textMuted
                                ),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.testTag("mic_toggle_button")
                            ) {
                                Icon(
                                    imageVector = if (audioEnabled) Icons.Filled.Mic else Icons.Filled.MicOff,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (audioEnabled) "MIC ON" else "MIC OFF",
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            // Record Action Button
                            Button(
                                onClick = { viewModel.startBackgroundRecording() },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = RedEmergency,
                                    contentColor = Color.White
                                ),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.testTag("camera_start_record_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.FiberManualRecord,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "START BACKGROUND SESSION",
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private const val TAG = "CameraScreen"
