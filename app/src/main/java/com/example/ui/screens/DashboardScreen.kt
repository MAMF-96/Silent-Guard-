package com.example.ui.screens

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Warning
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.permissions.PermissionManager
import com.example.recording.RecordingState
import com.example.ui.components.CyberCard
import com.example.ui.components.EmergencyAudioButton
import com.example.ui.components.EmergencyPhotoButton
import com.example.ui.components.RecordingButton
import com.example.ui.components.StatusCard
import com.example.ui.components.TechBadge
import com.example.ui.theme.AmberStatus
import com.example.ui.theme.GreenSuccess
import com.example.ui.theme.LocalCustomTheme
import com.example.ui.theme.RedEmergency
import com.example.ui.viewmodel.MainViewModel

@Composable
fun DashboardScreen(
    viewModel: MainViewModel,
    onNavigateToCamera: () -> Unit,
    onNavigateToVault: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val theme = LocalCustomTheme.current

    val recordingState by viewModel.recordingState.collectAsState()
    val storageStatus by viewModel.storageStatus.collectAsState()
    val batteryPct by viewModel.batteryPercentage.collectAsState()
    val settings by viewModel.userSettings.collectAsState()

    val isRecording = recordingState is RecordingState.Active
    val activeState = recordingState as? RecordingState.Active

    val photoCaptureState by viewModel.photoCaptureState.collectAsState()
    val isPhotoCapturing by viewModel.isPhotoServiceRunning.collectAsState()
    val sequenceResultB by viewModel.sequenceResultB.collectAsState()

    val isAudioRecording by viewModel.isAudioRecording.collectAsState()
    val audioDuration by viewModel.audioDuration.collectAsState()

    val cameraPermissionGranted = PermissionManager.hasCameraPermission(context)
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.refreshStorage()
    }

    val scrollState = rememberScrollState()

    // Guard tab branding remains strictly static (real internal name & icon)
    val appDisplayTitle = "SILENT GUARD"

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(theme.background)
            .verticalScroll(scrollState)
            .padding(horizontal = 20.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        // App Header (Static internal identity for Guard tab)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Filled.Shield,
                    contentDescription = "Silent Guard Shield",
                    tint = if (isRecording) RedEmergency else theme.primary,
                    modifier = Modifier.size(28.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = appDisplayTitle,
                        color = theme.textPrimary,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Black,
                        fontFamily = FontFamily.Monospace,
                        letterSpacing = 2.sp
                    )
                    Text(
                        text = "SAFETY RECORDING SYSTEM",
                        color = theme.textMuted,
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        letterSpacing = 1.sp
                    )
                }
            }

            TechBadge(
                text = if (isRecording) "RECORDING" else "SECURE",
                accentColor = if (isRecording) RedEmergency else theme.primary
            )
        }

        // Permission Alert if camera not granted
        if (!cameraPermissionGranted) {
            CyberCard(
                borderColor = AmberStatus,
                isAlert = true,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Filled.Warning,
                            contentDescription = null,
                            tint = AmberStatus,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "PERMISSIONS REQUIRED",
                            color = AmberStatus,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                    Text(
                        text = "Camera access is needed to capture safety recordings. Tap to configure.",
                        color = theme.textSecondary,
                        fontSize = 12.sp
                    )
                    FilledTonalButton(
                        onClick = {
                            permissionLauncher.launch(
                                PermissionManager.getRequiredPermissions(settings.recordAudio).toTypedArray()
                            )
                        },
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = AmberStatus.copy(alpha = 0.2f),
                            contentColor = AmberStatus
                        ),
                        modifier = Modifier.testTag("grant_permissions_button")
                    ) {
                        Text("Grant Camera & Audio Access", fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                    }
                }
            }
        }

        // System Telemetry Card
        val vaultPercent = storageStatus?.let { (it.usedPercentageOfQuota * 100).toInt() } ?: 0
        StatusCard(
            isRecording = isRecording,
            batteryPercentage = batteryPct,
            storageUsedPercent = vaultPercent,
            micEnabled = settings.recordAudio,
            cameraReady = cameraPermissionGranted
        )


        // Emergency Photos state (Sequence B)
        val photoCaptureState by viewModel.photoCaptureState.collectAsState()
        val isPhotoServiceRunning by viewModel.isPhotoServiceRunning.collectAsState()
        val isPhotoCapturing = isPhotoServiceRunning || photoCaptureState is com.example.camera.PhotoCaptureState.Capturing

        // Live Vault photo count observed directly from repository so badge decrements/clears when deleted
        val liveVaultPhotoCount by viewModel.vaultPhotoCount.collectAsState()
        val capturedPhotoCount = liveVaultPhotoCount

        // Dismissible Error message if present
        if (recordingState is RecordingState.Error) {
            val error = recordingState as RecordingState.Error
            CyberCard(
                borderColor = RedEmergency,
                isAlert = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { viewModel.resetRecordingError() }
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Warning,
                            contentDescription = null,
                            tint = RedEmergency,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = error.message,
                            color = RedEmergency,
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                    Text(
                        text = "DISMISS",
                        color = RedEmergency,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }
        }

        // Active Session Card
        AnimatedVisibility(
            visible = isRecording,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            CyberCard(
                borderColor = RedEmergency,
                isAlert = true,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = stringResource(R.string.background_safety_mode),
                        color = RedEmergency,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                    )

                    Text(
                        text = activeState?.formattedDuration ?: "00:00",
                        color = theme.textPrimary,
                        fontSize = 32.sp,
                        fontWeight = FontWeight.Black,
                        fontFamily = FontFamily.Monospace,
                        letterSpacing = 2.sp
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        TechBadge(
                            text = "SEGMENT #${activeState?.segmentIndex ?: 1}",
                            accentColor = AmberStatus
                        )
                        TechBadge(
                            text = if (activeState?.audioEnabled == true) "AUDIO ACTIVE" else "AUDIO MUTED",
                            accentColor = if (activeState?.audioEnabled == true) theme.primary else theme.textMuted
                        )
                    }

                    Text(
                        text = stringResource(R.string.background_safety_desc),
                        color = theme.textMuted,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
            }
        }

        // Active Photo Session Card (Sequence B)
        AnimatedVisibility(
            visible = isPhotoCapturing || photoCaptureState is com.example.camera.PhotoCaptureState.SingleShotSaved,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            CyberCard(
                borderColor = AmberStatus,
                isAlert = isPhotoCapturing,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("active_photo_session_card")
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = if (isPhotoCapturing) "CAPTURING SINGLE-SHOT PHOTO..." else "EMERGENCY PHOTO SAVED TO VAULT",
                        color = AmberStatus,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                    )

                    Text(
                        text = "$capturedPhotoCount PHOTOS SECURED",
                        color = theme.textPrimary,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Black,
                        fontFamily = FontFamily.Monospace,
                        letterSpacing = 1.sp
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        TechBadge(
                            text = "SEQUENCE B TRIGGER",
                            accentColor = AmberStatus
                        )
                        TechBadge(
                            text = "SINGLE-SHOT",
                            accentColor = theme.primary
                        )
                    }

                    Text(
                        text = "Instant high-resolution photo captured covertly to secure vault storage.",
                        color = theme.textMuted,
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        val showPhoto = settings.emergencyPhotosEnabled
        val showAudio = settings.emergencyAudioEnabled

        if (showPhoto || showAudio) {
            // Guard Tab Layout: Emergency Video, Photo, and Audio buttons in horizontal row
            val btnSize = if (showPhoto && showAudio) 102.dp else 144.dp

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // 1. Primary Emergency Video Button
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.testTag("emergency_video_control_column")
                ) {
                    RecordingButton(
                        isRecording = isRecording,
                        timerText = activeState?.formattedDuration ?: "",
                        buttonSize = btnSize,
                        onClick = {
                            if (!cameraPermissionGranted) {
                                permissionLauncher.launch(
                                    PermissionManager.getRequiredPermissions(settings.recordAudio).toTypedArray()
                                )
                            } else {
                                viewModel.toggleRecording()
                            }
                        },
                        modifier = Modifier.testTag("emergency_record_button")
                    )

                    Spacer(modifier = Modifier.height(6.dp))

                    Text(
                        text = "SEQ A: VIDEO",
                        color = if (isRecording) RedEmergency else theme.textSecondary,
                        fontSize = if (showPhoto && showAudio) 9.sp else 10.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                    )
                    Text(
                        text = settings.hardwareSequenceType.displayName,
                        color = theme.textMuted,
                        fontSize = if (showPhoto && showAudio) 8.sp else 9.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }

                // 2. Emergency Photo Button (if enabled)
                if (showPhoto) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.testTag("emergency_photo_control_column")
                    ) {
                        EmergencyPhotoButton(
                            isCapturing = isPhotoCapturing,
                            photoCount = capturedPhotoCount,
                            buttonSize = btnSize,
                            onClick = {
                                if (!cameraPermissionGranted) {
                                    permissionLauncher.launch(
                                        PermissionManager.getRequiredPermissions(settings.recordAudio).toTypedArray()
                                    )
                                } else {
                                    viewModel.captureSinglePhoto()
                                }
                            },
                            modifier = Modifier.testTag("emergency_photo_button")
                        )

                        Spacer(modifier = Modifier.height(6.dp))

                        Text(
                            text = "SEQ B: PHOTO",
                            color = if (isPhotoCapturing) AmberStatus else theme.textSecondary,
                            fontSize = if (showAudio) 9.sp else 10.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace
                        )
                        Text(
                            text = settings.photoSequenceType.displayName,
                            color = theme.textMuted,
                            fontSize = if (showAudio) 8.sp else 9.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }

                // 3. Emergency Audio Button (if enabled)
                if (showAudio) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.testTag("emergency_audio_control_column")
                    ) {
                        EmergencyAudioButton(
                            isRecording = isAudioRecording,
                            durationText = audioDuration,
                            buttonSize = btnSize,
                            onClick = {
                                if (!PermissionManager.hasAudioPermission(context)) {
                                    permissionLauncher.launch(
                                        arrayOf(android.Manifest.permission.RECORD_AUDIO)
                                    )
                                } else {
                                    viewModel.toggleAudioRecording()
                                }
                            },
                            modifier = Modifier.testTag("emergency_audio_button")
                        )

                        Spacer(modifier = Modifier.height(6.dp))

                        Text(
                            text = "SEQ C: AUDIO",
                            color = if (isAudioRecording) Color(0xFFA855F7) else theme.textSecondary,
                            fontSize = if (showPhoto) 9.sp else 10.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace
                        )
                        Text(
                            text = settings.audioSequenceType.displayName,
                            color = theme.textMuted,
                            fontSize = if (showPhoto) 8.sp else 9.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
            }
        } else {
            // Centered Emergency Video Button when Photo and Audio modes are disabled
            RecordingButton(
                isRecording = isRecording,
                timerText = activeState?.formattedDuration ?: "",
                buttonSize = 200.dp,
                onClick = {
                    if (!cameraPermissionGranted) {
                        permissionLauncher.launch(
                            PermissionManager.getRequiredPermissions(settings.recordAudio).toTypedArray()
                        )
                    } else {
                        viewModel.toggleRecording()
                    }
                },
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .testTag("emergency_record_button")
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Quick Action Tiles
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            FilledTonalButton(
                onClick = onNavigateToCamera,
                modifier = Modifier
                    .weight(1f)
                    .testTag("dashboard_camera_preview_button"),
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = theme.primary.copy(alpha = 0.15f),
                    contentColor = theme.primary
                ),
                shape = RoundedCornerShape(10.dp)
            ) {
                Text(
                    text = "LENS PREVIEW",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            FilledTonalButton(
                onClick = onNavigateToVault,
                modifier = Modifier
                    .weight(1f)
                    .testTag("dashboard_vault_button"),
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = GreenSuccess.copy(alpha = 0.15f),
                    contentColor = GreenSuccess
                ),
                shape = RoundedCornerShape(10.dp)
            ) {
                Text(
                    text = "VAULT",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            FilledTonalButton(
                onClick = { viewModel.triggerEmergencySOS() },
                modifier = Modifier
                    .weight(1f)
                    .testTag("dashboard_sos_button"),
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = RedEmergency.copy(alpha = 0.15f),
                    contentColor = RedEmergency
                ),
                shape = RoundedCornerShape(10.dp)
            ) {
                Text(
                    text = "SILENT SOS",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}
