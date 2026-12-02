package com.example.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessibilityNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddHome
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.BrightnessAuto
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Storage
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import com.example.security.AppSecurityManager
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VolumeDown
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.core.content.ContextCompat
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.datastore.AppAccentTheme
import com.example.data.datastore.AppThemeMode
import com.example.data.datastore.CleanupPolicy
import com.example.permissions.PermissionManager
import com.example.stealth.CustomColorTheme
import com.example.stealth.CustomIconGlyph
import com.example.stealth.CustomShortcutManager
import com.example.stealth.LauncherAlias
import com.example.ui.components.CyberCard
import com.example.ui.components.TechBadge
import com.example.ui.theme.LocalCustomTheme
import com.example.ui.theme.LocalAppDimensions
import com.example.ui.viewmodel.SettingsViewModel

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.TabRow
import com.example.trigger.HardwareSequenceType

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val settings by viewModel.userSettings.collectAsState()
    val statusMsg by viewModel.aliasSwitchMessage.collectAsState()
    val theme = LocalCustomTheme.current
    val dims = LocalAppDimensions.current

    var selectedSectionIndex by remember { mutableIntStateOf(0) }
    val scrollState = rememberScrollState()

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(theme.background)
            .verticalScroll(scrollState)
            .padding(dims.paddingMedium),
        verticalArrangement = Arrangement.spacedBy(dims.paddingMedium)
    ) {
        // Screen Header
        Column {
            Text(
                text = "CONFIG & SYSTEM CONTROLS",
                color = theme.textPrimary,
                fontSize = 18.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Black,
                letterSpacing = 1.5.sp
            )
            Text(
                text = "SYSTEM PREFERENCES & DISGUISE ALIASES",
                color = theme.textMuted,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace
            )
        }

        // Section Tabs: 6 categories as requested
        ScrollableTabRow(
            selectedTabIndex = selectedSectionIndex,
            containerColor = theme.surface,
            contentColor = theme.primary,
            edgePadding = 8.dp,
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .border(1.dp, theme.border, RoundedCornerShape(8.dp))
        ) {
            val tabs = listOf(
                "VIDEO" to Icons.Filled.Videocam,
                "PHOTO" to Icons.Filled.CameraAlt,
                "AUDIO" to Icons.Filled.Mic,
                "THEMES & DISGUISE" to Icons.Filled.Palette,
                "HARDWARE GUARDIAN" to Icons.Filled.FlashOn,
                "SECURITY & OPTIONS" to Icons.Filled.Security
            )
            tabs.forEachIndexed { index, (label, icon) ->
                Tab(
                    selected = selectedSectionIndex == index,
                    onClick = { selectedSectionIndex = index },
                    modifier = Modifier.testTag("config_tab_$index"),
                    text = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(icon, contentDescription = null, modifier = Modifier.size(13.dp))
                            Text(
                                label,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                )
            }
        }

        // Status Toast / Feedback Banner
        if (statusMsg != null) {
            CyberCard(
                borderColor = theme.primary,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = statusMsg!!,
                        color = theme.primary,
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "✕",
                        color = theme.textMuted,
                        fontSize = 14.sp,
                        modifier = Modifier
                            .clickable { viewModel.clearAliasMessage() }
                            .padding(start = 8.dp)
                    )
                }
            }
        }

        when (selectedSectionIndex) {
            0 -> VideoSettingsContent(viewModel = viewModel)
            1 -> PhotoSettingsContent(viewModel = viewModel)
            2 -> AudioSettingsContent(viewModel = viewModel)
            3 -> ThemesAndDisguiseContent(viewModel = viewModel)
            4 -> HardwareGuardianContent(viewModel = viewModel)
            5 -> SecurityAndOptionsContent(viewModel = viewModel)
        }

        Spacer(modifier = Modifier.height(16.dp))
    }
}

@Composable
private fun SequenceSelectorCard(
    title: String,
    currentSeq: HardwareSequenceType,
    conflictSeq1: HardwareSequenceType?,
    conflictLabel1: String,
    conflictSeq2: HardwareSequenceType?,
    conflictLabel2: String,
    onSelect: (HardwareSequenceType) -> Unit,
    testTagPrefix: String
) {
    val theme = LocalCustomTheme.current
    CyberCard(modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = title,
                color = theme.textSecondary,
                fontSize = 12.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold
            )

            HardwareSequenceType.entries.forEach { seqType ->
                val isSelected = currentSeq == seqType
                val isConflict1 = conflictSeq1 == seqType
                val isConflict2 = conflictSeq2 == seqType
                val isConflict = isConflict1 || isConflict2
                val conflictBadge = if (isConflict1) conflictLabel1 else if (isConflict2) conflictLabel2 else ""

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(
                            when {
                                isConflict -> theme.surfaceElevated.copy(alpha = 0.4f)
                                isSelected -> theme.primary.copy(alpha = 0.1f)
                                else -> theme.surfaceElevated
                            }
                        )
                        .border(
                            1.dp,
                            when {
                                isConflict -> theme.border.copy(alpha = 0.3f)
                                isSelected -> theme.primary
                                else -> theme.border
                            },
                            RoundedCornerShape(8.dp)
                        )
                        .then(
                            if (!isConflict) {
                                Modifier.clickable { onSelect(seqType) }
                            } else Modifier
                        )
                        .padding(12.dp)
                        .testTag("${testTagPrefix}_${seqType.name.lowercase()}")
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        RadioButton(
                            selected = isSelected,
                            onClick = if (!isConflict) { { onSelect(seqType) } } else null,
                            enabled = !isConflict,
                            colors = RadioButtonDefaults.colors(selectedColor = theme.primary)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = seqType.displayName,
                                    color = when {
                                        isConflict -> theme.textMuted.copy(alpha = 0.5f)
                                        isSelected -> theme.primary
                                        else -> theme.textPrimary
                                    },
                                    fontSize = 12.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold
                                )
                                if (isConflict) {
                                    TechBadge(text = "USED BY $conflictBadge", accentColor = theme.textMuted)
                                }
                            }
                            Text(
                                text = if (isConflict) "Pattern is assigned to $conflictBadge" else seqType.description,
                                color = theme.textMuted.copy(alpha = if (isConflict) 0.5f else 1f),
                                fontSize = 10.sp
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HardwareGuardianContent(viewModel: SettingsViewModel) {
    val context = LocalContext.current
    val settings by viewModel.userSettings.collectAsState()
    val theme = LocalCustomTheme.current
    val contacts = remember(settings.emergencyContactsJson) {
        com.example.emergency.EmergencyContact.decodeList(settings.emergencyContactsJson)
    }
    var newContactName by remember { mutableStateOf("") }
    var newContactPhone by remember { mutableStateOf("") }
    var sosMessageText by remember(settings.emergencySosMessage) { mutableStateOf(settings.emergencySosMessage) }

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        // 1. Background Listener Master Controls
        SettingsSectionHeader(icon = Icons.Filled.FlashOn, title = "HARDWARE BUTTON BACKGROUND SERVICE")

        CyberCard(modifier = Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "HARDWARE SEQUENCE LISTENER",
                            color = theme.textPrimary,
                            fontSize = 13.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Background service listens for rapid key taps to instantly trigger emergency actions",
                            color = theme.textMuted,
                            fontSize = 11.sp
                        )
                    }
                    Switch(
                        checked = settings.hardwareTriggerServiceEnabled,
                        onCheckedChange = { viewModel.toggleHardwareTriggerService(context, it) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = if (theme.isDark) Color(0xFF0A0E17) else Color.White,
                            checkedTrackColor = theme.primary
                        ),
                        modifier = Modifier.testTag("hardware_service_switch")
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "SERVICE STATUS",
                        color = theme.textMuted,
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace
                    )
                    TechBadge(
                        text = if (settings.hardwareTriggerServiceEnabled) "ARMED & RUNNING" else "LISTENER PAUSED",
                        accentColor = if (settings.hardwareTriggerServiceEnabled) com.example.ui.theme.GreenSuccess else theme.textMuted
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "START AT DEVICE BOOT",
                            color = theme.textPrimary,
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Automatically re-arm guardian service when phone boots up",
                            color = theme.textMuted,
                            fontSize = 10.sp
                        )
                    }
                    Switch(
                        checked = settings.startAtBootEnabled,
                        onCheckedChange = { viewModel.updateStartAtBootEnabled(it) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = if (theme.isDark) Color(0xFF0A0E17) else Color.White,
                            checkedTrackColor = theme.primary
                        ),
                        modifier = Modifier.testTag("start_at_boot_switch")
                    )
                }
            }
        }

        // 2. Play Protect & Banking Compliance
        SettingsSectionHeader(icon = Icons.Filled.Verified, title = "SECURITY & BANKING INTEGRITY COMPLIANCE")
        CyberCard(modifier = Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Clean, zero-risk architecture: Silent Guard runs without Accessibility Keyloggers or background SMS permissions. This guarantees 100% compliance with Google Play Protect (preventing installation & backup restore blocks) and ensures your banking and financial apps will never crash or refuse to open.",
                    color = theme.textSecondary,
                    fontSize = 11.sp,
                    lineHeight = 15.sp
                )
                Row(
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(imageVector = Icons.Filled.CheckCircle, contentDescription = null, tint = theme.primary, modifier = Modifier.size(16.dp))
                    Text(
                        text = "Clean Architecture: Safe for Banking Apps & Google Play Protect",
                        color = theme.primary,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }


        // 3. Click Detection Timeout Window Slider
        SettingsSectionHeader(icon = Icons.Filled.Tune, title = "CLICK DETECTION TIMEOUT WINDOW")
        CyberCard(modifier = Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "DETECTION TIMEOUT WINDOW",
                        color = theme.textSecondary,
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold
                    )
                    TechBadge(text = "${settings.hardwareSequenceTimeoutMs}ms", accentColor = theme.primary)
                }
                Text(
                    text = "Time interval permitted between consecutive hardware key taps to register the emergency sequence.",
                    color = theme.textMuted,
                    fontSize = 11.sp
                )
                Slider(
                    value = settings.hardwareSequenceTimeoutMs.toFloat(),
                    onValueChange = { viewModel.updateHardwareSequenceTimeout(it.toLong()) },
                    valueRange = 300f..2000f,
                    steps = 16,
                    colors = SliderDefaults.colors(
                        thumbColor = theme.primary,
                        activeTrackColor = theme.primary,
                        inactiveTrackColor = theme.border
                    ),
                    modifier = Modifier.fillMaxWidth().testTag("hardware_timeout_slider")
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("300ms (Fast)", color = theme.textMuted, fontSize = 10.sp, fontFamily = FontFamily.Monospace)
                    Text("2000ms (Slow)", color = theme.textMuted, fontSize = 10.sp, fontFamily = FontFamily.Monospace)
                }
            }
        }

        // 4. Sequence A: Video (Strict 6 tap combinations with mutual exclusion)
        SettingsSectionHeader(icon = Icons.Filled.Videocam, title = "SEQUENCE A: EMERGENCY VIDEO")
        SequenceSelectorCard(
            title = "SEQUENCE A PATTERN (VIDEO)",
            currentSeq = settings.hardwareSequenceType,
            conflictSeq1 = if (settings.emergencyPhotosEnabled) settings.photoSequenceType else null,
            conflictLabel1 = "PHOTO",
            conflictSeq2 = if (settings.emergencyAudioEnabled) settings.audioSequenceType else null,
            conflictLabel2 = "AUDIO",
            onSelect = { viewModel.updateHardwareSequenceType(it) },
            testTagPrefix = "sequence_a"
        )

        // 5. Sequence B: Photos (Strict 6 tap combinations with mutual exclusion)
        SettingsSectionHeader(icon = Icons.Filled.CameraAlt, title = "SEQUENCE B: EMERGENCY PHOTOS")
        SequenceSelectorCard(
            title = "SEQUENCE B PATTERN (PHOTO)",
            currentSeq = settings.photoSequenceType,
            conflictSeq1 = settings.hardwareSequenceType,
            conflictLabel1 = "VIDEO",
            conflictSeq2 = if (settings.emergencyAudioEnabled) settings.audioSequenceType else null,
            conflictLabel2 = "AUDIO",
            onSelect = { viewModel.updatePhotoSequenceType(it) },
            testTagPrefix = "sequence_b"
        )

        // 6. Sequence C: Audio (Strict 6 tap combinations with mutual exclusion)
        SettingsSectionHeader(icon = Icons.Filled.Mic, title = "SEQUENCE C: EMERGENCY AUDIO")
        SequenceSelectorCard(
            title = "SEQUENCE C PATTERN (AUDIO)",
            currentSeq = settings.audioSequenceType,
            conflictSeq1 = settings.hardwareSequenceType,
            conflictLabel1 = "VIDEO",
            conflictSeq2 = if (settings.emergencyPhotosEnabled) settings.photoSequenceType else null,
            conflictLabel2 = "PHOTO",
            onSelect = { viewModel.updateAudioSequenceType(it) },
            testTagPrefix = "sequence_c"
        )

        // 7. Interactive Trigger Tester
        SettingsSectionHeader(icon = Icons.Filled.PlayArrow, title = "INTERACTIVE TRIGGER TESTER")
        CyberCard(modifier = Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Tap virtual hardware keys below to test sequence detection and timeout window directly:",
                    color = theme.textMuted,
                    fontSize = 11.sp
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(
                        onClick = { com.example.trigger.HardwareTriggerController.onHardwareKeyPressed(context, com.example.trigger.HardwareKeyStep.UP) },
                        modifier = Modifier.weight(1f).testTag("test_key_up")
                    ) {
                        Text("VOL UP", fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                    }
                    FilledTonalButton(
                        onClick = { com.example.trigger.HardwareTriggerController.onHardwareKeyPressed(context, com.example.trigger.HardwareKeyStep.DOWN) },
                        modifier = Modifier.weight(1f).testTag("test_key_down")
                    ) {
                        Text("VOL DOWN", fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                    }
                }
                FilledTonalButton(
                    onClick = { com.example.trigger.HardwareTriggerController.resetProgress() },
                    modifier = Modifier.fillMaxWidth().testTag("test_key_reset")
                ) {
                    Text("RESET PROGRESS", fontFamily = FontFamily.Monospace, fontSize = 10.sp)
                }
            }
        }

        // 3. Target Emergency Action on Sequence Match
        SettingsSectionHeader(icon = Icons.Filled.Security, title = "TARGET ACTION ON TRIGGER")

        CyberCard(modifier = Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                com.example.trigger.EmergencyTriggerAction.entries.forEach { action ->
                    val isSelected = settings.emergencyTriggerAction == action
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (isSelected) theme.primary.copy(alpha = 0.1f) else theme.surfaceElevated)
                            .border(1.dp, if (isSelected) theme.primary else theme.border, RoundedCornerShape(8.dp))
                            .clickable { viewModel.updateEmergencyTriggerAction(action) }
                            .padding(10.dp)
                            .testTag("action_${action.name.lowercase()}")
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            RadioButton(
                                selected = isSelected,
                                onClick = { viewModel.updateEmergencyTriggerAction(action) },
                                colors = RadioButtonDefaults.colors(selectedColor = theme.primary)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = action.title,
                                    color = if (isSelected) theme.primary else theme.textPrimary,
                                    fontSize = 12.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = action.subtitle,
                                    color = theme.textMuted,
                                    fontSize = 10.sp
                                )
                            }
                        }
                    }
                }
            }
        }

        // 4. Tactile Feedback & Notification Disguise
        SettingsSectionHeader(icon = Icons.Filled.Vibration, title = "STEALTH & HAPTICS")

        CyberCard(modifier = Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                // Discreet Vibration Switch
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "DISCREET TACTILE VIBRATION",
                            color = theme.textPrimary,
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Silently buzzes device in your pocket when sequence is recognized",
                            color = theme.textMuted,
                            fontSize = 10.sp
                        )
                    }
                    Switch(
                        checked = settings.discreetVibrationEnabled,
                        onCheckedChange = { viewModel.updateDiscreetVibrationEnabled(it) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = if (theme.isDark) Color(0xFF0A0E17) else Color.White,
                            checkedTrackColor = theme.primary
                        ),
                        modifier = Modifier.testTag("discreet_vibration_switch")
                    )
                }

                // Stealth Notification Mode
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "DISGUISE LISTENER NOTIFICATION",
                            color = theme.textPrimary,
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Shows notification as 'System Audio Enhancer' instead of Silent Guard",
                            color = theme.textMuted,
                            fontSize = 10.sp
                        )
                    }
                    Switch(
                        checked = settings.stealthNotificationMode,
                        onCheckedChange = { viewModel.updateStealthNotificationMode(it) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = if (theme.isDark) Color(0xFF0A0E17) else Color.White,
                            checkedTrackColor = theme.primary
                        ),
                        modifier = Modifier.testTag("stealth_notification_switch")
                    )
                }
            }
        }



        // 6. Emergency Contacts & SOS Message Template
        SettingsSectionHeader(icon = Icons.Filled.Phone, title = "EMERGENCY CONTACTS & SOS DISPATCH")

        CyberCard(modifier = Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "ADD EMERGENCY CONTACT",
                    color = theme.textSecondary,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold
                )

                OutlinedTextField(
                    value = newContactName,
                    onValueChange = { newContactName = it },
                    label = { Text("Contact Name (e.g. Partner, Parent, Security)", fontSize = 11.sp) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = theme.primary,
                        unfocusedBorderColor = theme.border,
                        focusedTextColor = theme.textPrimary,
                        unfocusedTextColor = theme.textPrimary,
                        focusedContainerColor = theme.surfaceElevated,
                        unfocusedContainerColor = theme.surfaceElevated
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("contact_name_input")
                )

                OutlinedTextField(
                    value = newContactPhone,
                    onValueChange = { newContactPhone = it },
                    label = { Text("Phone Number (e.g. +1234567890)", fontSize = 11.sp) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = theme.primary,
                        unfocusedBorderColor = theme.border,
                        focusedTextColor = theme.textPrimary,
                        unfocusedTextColor = theme.textPrimary,
                        focusedContainerColor = theme.surfaceElevated,
                        unfocusedContainerColor = theme.surfaceElevated
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("contact_phone_input")
                )

                Button(
                    onClick = {
                        viewModel.addEmergencyContact(newContactName, newContactPhone)
                        newContactName = ""
                        newContactPhone = ""
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = theme.primary,
                        contentColor = if (theme.isDark) Color(0xFF0A0E17) else Color.White
                    ),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("add_contact_button")
                ) {
                    Icon(imageVector = Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "ADD CONTACT",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                // List of existing contacts
                if (contacts.isNotEmpty()) {
                    Text(
                        text = "CONFIGURED CONTACTS (${contacts.size})",
                        color = theme.textSecondary,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold
                    )

                    contacts.forEach { contact ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(theme.surfaceElevated)
                                .border(1.dp, theme.border, RoundedCornerShape(8.dp))
                                .padding(10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = contact.name,
                                    color = theme.textPrimary,
                                    fontSize = 12.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = contact.phoneNumber,
                                    color = theme.textMuted,
                                    fontSize = 11.sp
                                )
                            }
                            FilledTonalButton(
                                onClick = { viewModel.removeEmergencyContact(contact.id) },
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = com.example.ui.theme.RedEmergency.copy(alpha = 0.15f),
                                    contentColor = com.example.ui.theme.RedEmergency
                                ),
                                shape = RoundedCornerShape(6.dp),
                                modifier = Modifier
                                    .size(36.dp)
                                    .testTag("delete_contact_${contact.id}")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Delete,
                                    contentDescription = "Delete",
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                } else {
                    Text(
                        text = "No emergency contacts registered yet. Emergency alert will initiate local haptic & video recording without SMS dispatch.",
                        color = theme.textMuted,
                        fontSize = 10.sp
                    )
                }

                // SOS Message Template
                Text(
                    text = "EMERGENCY SOS MESSAGE TEMPLATE",
                    color = theme.textSecondary,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold
                )

                OutlinedTextField(
                    value = sosMessageText,
                    onValueChange = { sosMessageText = it },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = theme.primary,
                        unfocusedBorderColor = theme.border,
                        focusedTextColor = theme.textPrimary,
                        unfocusedTextColor = theme.textPrimary,
                        focusedContainerColor = theme.surfaceElevated,
                        unfocusedContainerColor = theme.surfaceElevated
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("sos_message_input")
                )

                Button(
                    onClick = {
                        viewModel.updateEmergencySosMessage(sosMessageText)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = theme.primary.copy(alpha = 0.2f),
                        contentColor = theme.primary
                    ),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("save_sos_message_button")
                ) {
                    Icon(imageVector = Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "SAVE SOS MESSAGE TEMPLATE",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun PhotoSettingsContent(viewModel: SettingsViewModel) {
    val settings by viewModel.userSettings.collectAsState()
    val theme = LocalCustomTheme.current

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        SettingsSectionHeader(icon = Icons.Filled.CameraAlt, title = "EMERGENCY PHOTO CAPTURE")

        CyberCard(modifier = Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "ENABLE EMERGENCY PHOTOS",
                            color = theme.textPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace
                        )
                        Text(
                            text = "Add emergency photo capture controls to Lens tab and Guard tab beside video",
                            color = theme.textMuted,
                            fontSize = 11.sp
                        )
                    }
                    Switch(
                        checked = settings.emergencyPhotosEnabled,
                        onCheckedChange = { viewModel.updateEmergencyPhotosEnabled(it) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = if (theme.isDark) Color(0xFF0A0E17) else Color.White,
                            checkedTrackColor = theme.primary
                        ),
                        modifier = Modifier.testTag("emergency_photos_switch")
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(text = "PHOTO CONTROLS STATUS", color = theme.textMuted, fontSize = 10.sp, fontFamily = FontFamily.Monospace)
                    TechBadge(
                        text = if (settings.emergencyPhotosEnabled) "SHUTTER & TRIGGER ACTIVE" else "DISABLED",
                        accentColor = if (settings.emergencyPhotosEnabled) com.example.ui.theme.GreenSuccess else theme.textMuted
                    )
                }

                // Photo Resolution
                Text(text = "PHOTO RESOLUTION", color = theme.textSecondary, fontSize = 12.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    com.example.camera.PhotoQualityOption.entries.forEach { option ->
                        val isSelected = settings.photoQuality == option
                        SegmentChoiceChip(label = option.label, isSelected = isSelected, onClick = { viewModel.updatePhotoQuality(option) }, modifier = Modifier.weight(1f))
                    }
                }
                // JPEG Quality
                Text(text = "JPEG QUALITY (${settings.jpegQuality})", color = theme.textSecondary, fontSize = 12.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                Slider(
                    value = settings.jpegQuality.toFloat(),
                    onValueChange = { viewModel.updateJpegQuality(it.toInt()) },
                    valueRange = 1f..100f,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun AudioSettingsContent(viewModel: SettingsViewModel) {
    val settings by viewModel.userSettings.collectAsState()
    val theme = LocalCustomTheme.current

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        SettingsSectionHeader(icon = Icons.Filled.Mic, title = "EMERGENCY AUDIO RECORDING")

        CyberCard(modifier = Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "ENABLE EMERGENCY AUDIO",
                            color = theme.textPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace
                        )
                        Text(
                            text = "Add background audio recording pipeline saving directly to Vault",
                            color = theme.textMuted,
                            fontSize = 11.sp
                        )
                    }
                    Switch(
                        checked = settings.emergencyAudioEnabled,
                        onCheckedChange = { viewModel.updateEmergencyAudioEnabled(it) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = if (theme.isDark) Color(0xFF0A0E17) else Color.White,
                            checkedTrackColor = theme.primary
                        ),
                        modifier = Modifier.testTag("emergency_audio_switch")
                    )
                }

                // Audio Format
                Text(text = "AUDIO FORMAT", color = theme.textSecondary, fontSize = 12.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    com.example.camera.AudioFormat.entries.forEach { format ->
                        val isSelected = settings.audioFormat == format
                        SegmentChoiceChip(label = format.label, isSelected = isSelected, onClick = { viewModel.updateAudioFormat(format) }, modifier = Modifier.weight(1f))
                    }
                }
                // Audio Bitrate
                Text(text = "AUDIO BITRATE", color = theme.textSecondary, fontSize = 12.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    com.example.camera.AudioBitrate.entries.forEach { bitrate ->
                        val isSelected = settings.audioBitrate == bitrate
                        SegmentChoiceChip(label = bitrate.label, isSelected = isSelected, onClick = { viewModel.updateAudioBitrate(bitrate) }, modifier = Modifier.weight(1f))
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(text = "AUDIO PIPELINE STATUS", color = theme.textMuted, fontSize = 10.sp, fontFamily = FontFamily.Monospace)
                    TechBadge(
                        text = if (settings.emergencyAudioEnabled) "MEDIARECORDER ARMED" else "DISABLED",
                        accentColor = if (settings.emergencyAudioEnabled) com.example.ui.theme.GreenSuccess else theme.textMuted
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(6.dp))
                        .background(theme.surfaceElevated)
                        .padding(10.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "• Audio button displayed on Guard tab beside Video/Photo buttons in same row",
                            color = theme.textSecondary,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace
                        )
                        Text(
                            text = "• Background foreground service records audio using MediaRecorder (.m4a)",
                            color = theme.textSecondary,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace
                        )
                        Text(
                            text = "• Hardware Sequence C (${settings.audioSequenceType.displayName}) triggers instant audio capture",
                            color = theme.textSecondary,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace
                        )
                        Text(
                            text = "• Vault supports in-app audio playback, batch deletion, and export to Music/SilentGuard",
                            color = theme.textSecondary,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ThemesAndDisguiseContent(viewModel: SettingsViewModel) {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        ThemeManagerSection(viewModel = viewModel)
        DisguiseAndAliasContent(viewModel = viewModel)
    }
}

@Composable
private fun ThemeManagerSection(viewModel: SettingsViewModel) {
    val settings by viewModel.userSettings.collectAsState()
    val theme = LocalCustomTheme.current

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        // Theme & Color Manager
        SettingsSectionHeader(icon = Icons.Filled.Palette, title = "THEME & COLOR MANAGER")

        CyberCard(modifier = Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                // Theme Mode (System, Dark, Light)
                Text(
                    text = "DISPLAY MODE",
                    color = theme.textSecondary,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        Triple(AppThemeMode.SYSTEM, "SYSTEM", Icons.Filled.BrightnessAuto),
                        Triple(AppThemeMode.DARK, "DARK", Icons.Filled.DarkMode),
                        Triple(AppThemeMode.LIGHT, "LIGHT", Icons.Filled.LightMode)
                    ).forEach { (mode, label, icon) ->
                        val isSelected = settings.themeMode == mode
                        FilledTonalButton(
                            onClick = { viewModel.updateThemeMode(mode) },
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = if (isSelected) theme.primary else theme.surfaceElevated,
                                contentColor = if (isSelected) (if (theme.isDark) Color(0xFF0A0E17) else Color.White) else theme.textSecondary
                            ),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("theme_mode_${label.lowercase()}")
                        ) {
                            Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.size(4.dp))
                            Text(
                                text = label,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                            )
                        }
                    }
                }

                // Accent Color Palette
                Text(
                    text = "ACCENT COLOR THEME",
                    color = theme.textSecondary,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold
                )

                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(AppAccentTheme.entries) { accent ->
                        val isSelected = settings.accentTheme == accent
                        val color = Color(accent.hexColor)
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (isSelected) color.copy(alpha = 0.2f) else theme.surfaceElevated)
                                .border(1.5.dp, if (isSelected) color else theme.border, RoundedCornerShape(10.dp))
                                .clickable { viewModel.updateAccentTheme(accent) }
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                                .testTag("accent_color_${accent.name.lowercase()}"),
                            contentAlignment = Alignment.Center
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(12.dp)
                                        .clip(CircleShape)
                                        .background(color)
                                )
                                Text(
                                    text = accent.displayName,
                                    color = if (isSelected) color else theme.textSecondary,
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                )
                                if (isSelected) {
                                    Icon(
                                        imageVector = Icons.Filled.Check,
                                        contentDescription = "Selected",
                                        tint = color,
                                        modifier = Modifier.size(12.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // Live Active Theme Badge
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "ACTIVE STYLING",
                        color = theme.textMuted,
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace
                    )
                    TechBadge(
                        text = "${settings.themeMode.displayName.uppercase()} • ${settings.accentTheme.displayName.uppercase()}",
                        accentColor = theme.primary
                    )
                }
            }
        }
    }
}

@Composable
private fun VideoSettingsContent(viewModel: SettingsViewModel) {
    val settings by viewModel.userSettings.collectAsState()
    val theme = LocalCustomTheme.current

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        // Recording Engine Section
        SettingsSectionHeader(icon = Icons.Filled.Videocam, title = "RECORDING ENGINE")

        CyberCard(modifier = Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(
                    text = "SEGMENT DURATION",
                    color = theme.textSecondary,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold
                )

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(0 to "Unlimited ∞", 60 to "1 min", 300 to "5 min").forEach { (sec, label) ->
                            val isSelected = settings.segmentDurationSec == sec
                            SegmentChoiceChip(
                                label = label,
                                isSelected = isSelected,
                                onClick = { viewModel.updateSegmentDuration(sec) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(600 to "10 min", 900 to "15 min", 1800 to "30 min", 3600 to "60 min").forEach { (sec, label) ->
                            val isSelected = settings.segmentDurationSec == sec
                            SegmentChoiceChip(
                                label = label,
                                isSelected = isSelected,
                                onClick = { viewModel.updateSegmentDuration(sec) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    Text(
                        text = if (settings.segmentDurationSec == 0) "Unlimited mode: records continuously without split limits." else "Splits recording into ${settings.segmentDurationSec / 60} min segments.",
                        color = theme.textMuted,
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }

                // Video Quality
                Text(text = "VIDEO QUALITY", color = theme.textSecondary, fontSize = 12.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    com.example.camera.VideoQualityOption.entries.forEach { option ->
                        val isSelected = settings.videoQuality == option
                        SegmentChoiceChip(label = option.shortLabel, isSelected = isSelected, onClick = { viewModel.updateVideoQuality(option) }, modifier = Modifier.weight(1f))
                    }
                }
                Text(text = "VIDEO FPS", color = theme.textSecondary, fontSize = 12.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(30, 60).forEach { fps ->
                        val isSelected = settings.videoFps == fps
                        SegmentChoiceChip(label = "${fps} FPS", isSelected = isSelected, onClick = { viewModel.updateVideoFps(fps) }, modifier = Modifier.weight(1f))
                    }
                }

                // Audio Toggle
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "RECORD AUDIO",
                            color = theme.textPrimary,
                            fontSize = 13.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Capture microphone audio alongside video",
                            color = theme.textMuted,
                            fontSize = 11.sp
                        )
                    }
                    Switch(
                        checked = settings.recordAudio,
                        onCheckedChange = { viewModel.updateRecordAudio(it) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = if (theme.isDark) Color(0xFF0A0E17) else Color.White,
                            checkedTrackColor = theme.primary
                        ),
                        modifier = Modifier.testTag("setting_audio_switch")
                    )
                }

            }
        }

        // Storage & Quota Section
        SettingsSectionHeader(icon = Icons.Filled.Storage, title = "STORAGE & QUOTA")

        CyberCard(modifier = Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(
                    text = "MAXIMUM VAULT QUOTA",
                    color = theme.textSecondary,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(
                        500L to "500MB",
                        1024L to "1GB",
                        2048L to "2GB",
                        5120L to "5GB",
                        -1L to "UNLIMITED"
                    ).forEach { (mb, label) ->
                        val isSelected = settings.storageLimitMb == mb
                        SegmentChoiceChip(
                            label = label,
                            isSelected = isSelected,
                            onClick = { viewModel.updateStorageLimitMb(mb) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                Text(
                    text = "CLEANUP POLICY",
                    color = theme.textSecondary,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { viewModel.updateCleanupPolicy(CleanupPolicy.AUTO_DELETE_OLDEST) }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(
                        selected = settings.cleanupPolicy == CleanupPolicy.AUTO_DELETE_OLDEST,
                        onClick = { viewModel.updateCleanupPolicy(CleanupPolicy.AUTO_DELETE_OLDEST) },
                        colors = RadioButtonDefaults.colors(selectedColor = theme.primary)
                    )
                    Column {
                        Text(
                            text = "Auto-delete oldest recordings",
                            color = theme.textPrimary,
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace
                        )
                        Text(
                            text = "Prunes old files to keep recording without interruption",
                            color = theme.textMuted,
                            fontSize = 10.sp
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { viewModel.updateCleanupPolicy(CleanupPolicy.STOP_RECORDING) }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(
                        selected = settings.cleanupPolicy == CleanupPolicy.STOP_RECORDING,
                        onClick = { viewModel.updateCleanupPolicy(CleanupPolicy.STOP_RECORDING) },
                        colors = RadioButtonDefaults.colors(selectedColor = theme.primary)
                    )
                    Column {
                        Text(
                            text = "Stop recording when limit reached",
                            color = theme.textPrimary,
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace
                        )
                        Text(
                            text = "Halts the session safely without deleting prior recordings",
                            color = theme.textMuted,
                            fontSize = 10.sp
                        )
                    }
                }
            }
        }

        // Camera Preference Section
        SettingsSectionHeader(icon = Icons.Filled.CameraAlt, title = "CAMERA PREFERENCE")

        CyberCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SegmentChoiceChip(
                    label = "REAR CAMERA",
                    isSelected = settings.preferredLens == "BACK",
                    onClick = { viewModel.updatePreferredLens("BACK") },
                    modifier = Modifier.weight(1f)
                )
                SegmentChoiceChip(
                    label = "FRONT CAMERA",
                    isSelected = settings.preferredLens == "FRONT",
                    onClick = { viewModel.updatePreferredLens("FRONT") },
                    modifier = Modifier.weight(1f)
                )
            }
        }

    }
}

@Composable
private fun SecurityAndOptionsContent(viewModel: SettingsViewModel) {
    val context = LocalContext.current
    val settings by viewModel.userSettings.collectAsState()
    val theme = LocalCustomTheme.current

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        // App Security & Biometric PIN Lock Section
        SettingsSectionHeader(icon = Icons.Filled.Lock, title = "APP SECURITY & BIOMETRIC PIN LOCK")

        var isEditingPin by remember { mutableStateOf(false) }
        var enteredNewPin by remember { mutableStateOf("") }
        var confirmNewPin by remember { mutableStateOf("") }
        var pinSetupError by remember { mutableStateOf<String?>(null) }
        val isBiometricAvailable by AppSecurityManager.isBiometricAvailable.collectAsState()
        val biometricStatusMessage by AppSecurityManager.biometricStatusMessage.collectAsState()
        val isDecoyMode by AppSecurityManager.isDecoyMode.collectAsState()
        var showDeactivatePinFallbackDialog by remember { mutableStateOf(false) }
        var deactivatePinInput by remember { mutableStateOf("") }
        var deactivatePinError by remember { mutableStateOf<String?>(null) }
        var deactivationFeedback by remember { mutableStateOf<String?>(null) }

        if (showDeactivatePinFallbackDialog) {
            Dialog(
                onDismissRequest = {
                    showDeactivatePinFallbackDialog = false
                    deactivatePinInput = ""
                    deactivatePinError = null
                }
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(theme.surfaceElevated)
                        .border(1.dp, theme.border, RoundedCornerShape(16.dp))
                        .padding(20.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Text(
                            text = "SECURITY CONFIRMATION",
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            color = theme.textPrimary
                        )
                        Text(
                            text = "No device lock detected or biometric prompt dismissed. Enter your 4-digit App Security PIN to deactivate App Lock.",
                            fontSize = 12.sp,
                            color = theme.textMuted
                        )
                        OutlinedTextField(
                            value = deactivatePinInput,
                            onValueChange = { if (it.length <= 4 && it.all { c -> c.isDigit() }) deactivatePinInput = it },
                            placeholder = { Text("4-digit PIN", color = theme.textMuted) },
                            singleLine = true,
                            visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                                keyboardType = androidx.compose.ui.text.input.KeyboardType.NumberPassword
                            ),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = theme.primary,
                                unfocusedBorderColor = theme.border,
                                focusedTextColor = theme.textPrimary,
                                unfocusedTextColor = theme.textPrimary
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("deactivate_app_pin_input")
                        )
                        if (deactivatePinError != null) {
                            Text(
                                text = deactivatePinError!!,
                                color = com.example.ui.theme.RedEmergency,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Button(
                                onClick = {
                                    showDeactivatePinFallbackDialog = false
                                    deactivatePinInput = ""
                                    deactivatePinError = null
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent, contentColor = theme.textMuted)
                            ) {
                                Text("CANCEL", fontFamily = FontFamily.Monospace)
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Button(
                                onClick = {
                                    val cachedHash = AppSecurityManager.getCachedPinHash(context)
                                    val effectiveHash = if (settings.pinCodeHash.isNotBlank()) settings.pinCodeHash else cachedHash
                                    if (effectiveHash.isBlank() || AppSecurityManager.verifyPin(deactivatePinInput, effectiveHash)) {
                                        viewModel.setAppLockEnabled(false)
                                        showDeactivatePinFallbackDialog = false
                                        deactivatePinInput = ""
                                        deactivatePinError = null
                                        deactivationFeedback = "App Security Lock deactivated and PIN reset successfully"
                                    } else {
                                        deactivatePinError = "Incorrect PIN. Cannot deactivate lock."
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = theme.primary),
                                modifier = Modifier.testTag("confirm_deactivate_pin_button")
                            ) {
                                Text("DEACTIVATE", fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }

        CyberCard(modifier = Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                // Master Lock Switch
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "APP SECURITY LOCK",
                            color = theme.textPrimary,
                            fontSize = 13.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Require PIN code or device biometrics to access app",
                            color = theme.textMuted,
                            fontSize = 11.sp
                        )
                    }
                    Switch(
                        checked = settings.appLockEnabled,
                        onCheckedChange = { turningOn ->
                            if (turningOn) {
                                viewModel.setAppLockEnabled(true)
                                deactivationFeedback = null
                            } else {
                                // Toggling OFF: Require phone PIN/password/biometric confirmation
                                val activity = (context as? android.app.Activity)
                                    ?: (context as? android.content.ContextWrapper)?.baseContext as? android.app.Activity
                                if (activity != null) {
                                    AppSecurityManager.authenticateToDisableAppLock(
                                        activity = activity,
                                        onSuccess = {
                                            viewModel.setAppLockEnabled(false)
                                            deactivationFeedback = "App Security Lock deactivated and PIN reset"
                                        },
                                        onFallbackToAppPin = {
                                            val hasPin = settings.pinCodeHash.isNotBlank() || AppSecurityManager.hasPinConfigured(context)
                                            if (hasPin) {
                                                showDeactivatePinFallbackDialog = true
                                            } else {
                                                // No device lock & no app PIN set -> allow disable directly
                                                viewModel.setAppLockEnabled(false)
                                            }
                                        },
                                        onError = { errorMsg ->
                                            deactivationFeedback = "Deactivation cancelled: $errorMsg"
                                        }
                                    )
                                } else {
                                    showDeactivatePinFallbackDialog = true
                                }
                            }
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = if (theme.isDark) Color(0xFF0A0E17) else Color.White,
                            checkedTrackColor = theme.primary
                        ),
                        modifier = Modifier.testTag("app_lock_switch")
                    )
                }

                if (deactivationFeedback != null) {
                    Text(
                        text = deactivationFeedback!!,
                        color = if (settings.appLockEnabled) com.example.ui.theme.AmberStatus else com.example.ui.theme.GreenSuccess,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }



                // PIN Code Configuration
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(theme.surfaceElevated)
                        .border(1.dp, theme.border, RoundedCornerShape(8.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    val hasActivePin = remember(settings.pinCodeHash, isEditingPin) {
                        settings.pinCodeHash.isNotBlank() || com.example.security.AppSecurityManager.hasPinConfigured(context)
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Lock,
                                contentDescription = null,
                                tint = if (hasActivePin) com.example.ui.theme.GreenSuccess else theme.textMuted,
                                modifier = Modifier.size(18.dp)
                            )
                            Column {
                                Text(
                                    text = if (hasActivePin) "PIN CODE ACTIVE (4 DIGITS)" else "NO PIN CODE SET",
                                    color = if (hasActivePin) com.example.ui.theme.GreenSuccess else theme.textSecondary,
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = if (hasActivePin) "Passcode protected with secure SHA-256 hash" else "Set a 4-digit code to protect app access",
                                    color = theme.textMuted,
                                    fontSize = 10.sp
                                )
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (hasActivePin) {
                                FilledTonalButton(
                                    onClick = {
                                        isEditingPin = true
                                        enteredNewPin = ""
                                        confirmNewPin = ""
                                        pinSetupError = null
                                    },
                                    colors = ButtonDefaults.filledTonalButtonColors(
                                        containerColor = theme.primary.copy(alpha = 0.15f),
                                        contentColor = theme.primary
                                    ),
                                    shape = RoundedCornerShape(6.dp),
                                    modifier = Modifier.testTag("change_pin_button")
                                ) {
                                    Text("CHANGE", fontSize = 10.sp, fontFamily = FontFamily.Monospace)
                                }
                                FilledTonalButton(
                                    onClick = { viewModel.removePinCode() },
                                    colors = ButtonDefaults.filledTonalButtonColors(
                                        containerColor = Color.Red.copy(alpha = 0.15f),
                                        contentColor = Color.Red
                                    ),
                                    shape = RoundedCornerShape(6.dp),
                                    modifier = Modifier.testTag("remove_pin_button")
                                ) {
                                    Text("REMOVE", fontSize = 10.sp, fontFamily = FontFamily.Monospace)
                                }
                            } else {
                                Button(
                                    onClick = {
                                        isEditingPin = true
                                        enteredNewPin = ""
                                        confirmNewPin = ""
                                        pinSetupError = null
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = theme.primary,
                                        contentColor = if (theme.isDark) Color(0xFF0A0E17) else Color.White
                                    ),
                                    shape = RoundedCornerShape(6.dp),
                                    modifier = Modifier.testTag("set_pin_button")
                                ) {
                                    Text("SET PIN", fontSize = 10.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }

                    // Inline PIN Setup Form
                    if (isEditingPin) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(6.dp))
                                .background(theme.background)
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "ENTER 4-DIGIT SECURITY PIN",
                                color = theme.primary,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold
                            )

                            OutlinedTextField(
                                value = enteredNewPin,
                                onValueChange = {
                                    if (it.length <= 4 && it.all { char -> char.isDigit() }) {
                                        enteredNewPin = it
                                    }
                                },
                                label = { Text("New 4-Digit PIN", fontSize = 11.sp) },
                                singleLine = true,
                                visualTransformation = PasswordVisualTransformation(),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = theme.primary,
                                    unfocusedBorderColor = theme.border,
                                    focusedTextColor = theme.textPrimary,
                                    unfocusedTextColor = theme.textPrimary
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("new_pin_input")
                            )

                            OutlinedTextField(
                                value = confirmNewPin,
                                onValueChange = {
                                    if (it.length <= 4 && it.all { char -> char.isDigit() }) {
                                        confirmNewPin = it
                                    }
                                },
                                label = { Text("Confirm 4-Digit PIN", fontSize = 11.sp) },
                                singleLine = true,
                                visualTransformation = PasswordVisualTransformation(),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = theme.primary,
                                    unfocusedBorderColor = theme.border,
                                    focusedTextColor = theme.textPrimary,
                                    unfocusedTextColor = theme.textPrimary
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("confirm_pin_input")
                            )

                            if (pinSetupError != null) {
                                Text(
                                    text = pinSetupError!!,
                                    color = Color.Red,
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                FilledTonalButton(
                                    onClick = { isEditingPin = false },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("CANCEL", fontSize = 10.sp, fontFamily = FontFamily.Monospace)
                                }
                                Button(
                                    onClick = {
                                        if (enteredNewPin.length != 4) {
                                            pinSetupError = "PIN must be exactly 4 digits"
                                        } else if (enteredNewPin != confirmNewPin) {
                                            pinSetupError = "PINs do not match"
                                        } else {
                                            viewModel.setPinCode(enteredNewPin)
                                            isEditingPin = false
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = theme.primary,
                                        contentColor = if (theme.isDark) Color(0xFF0A0E17) else Color.White
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("save_pin_button")
                                ) {
                                    Text("SAVE PIN", fontSize = 10.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }

                // Biometric Unlock Switch
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Fingerprint,
                            contentDescription = null,
                            tint = if (settings.biometricUnlockEnabled) theme.primary else theme.textMuted,
                            modifier = Modifier.size(20.dp)
                        )
                        Column {
                            Text(
                                text = "BIOMETRIC UNLOCK",
                                color = theme.textPrimary,
                                fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = biometricStatusMessage,
                                color = if (isBiometricAvailable) com.example.ui.theme.GreenSuccess else theme.textMuted,
                                fontSize = 10.sp
                            )
                            if (!isBiometricAvailable) {
                                Text(
                                    text = "ENROLL IN PHONE SETTINGS →",
                                    color = theme.primary,
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .clickable { AppSecurityManager.openBiometricEnrollment(context) }
                                        .padding(top = 2.dp)
                                        .testTag("enroll_biometrics_button")
                                )
                            }
                        }
                    }
                    Switch(
                        checked = settings.biometricUnlockEnabled,
                        onCheckedChange = { viewModel.setBiometricUnlockEnabled(it) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = if (theme.isDark) Color(0xFF0A0E17) else Color.White,
                            checkedTrackColor = theme.primary
                        ),
                        modifier = Modifier.testTag("biometric_switch")
                    )
                }

                // Lock Scope: Vault Only vs Entire App
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "LOCK VAULT ONLY",
                            color = theme.textPrimary,
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (settings.lockVaultOnly) "Camera & Dashboard open instantly; Vault requires PIN" else "Full lock: requires PIN/Biometrics upon opening app",
                            color = theme.textMuted,
                            fontSize = 10.sp
                        )
                    }
                    Switch(
                        checked = settings.lockVaultOnly,
                        onCheckedChange = { viewModel.setLockVaultOnly(it) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = if (theme.isDark) Color(0xFF0A0E17) else Color.White,
                            checkedTrackColor = theme.primary
                        ),
                        modifier = Modifier.testTag("lock_vault_only_switch")
                    )
                }
            }
        }

        if (!isDecoyMode) {
            // Panic Vault Wipe Card (Dedicated PIN Duress Shred)
            var isEditingPanicPin by remember { mutableStateOf(false) }
            var enteredPanicPin by remember { mutableStateOf("") }
            var panicPinError by remember { mutableStateOf<String?>(null) }
            val hasPanicPin = settings.panicPinCodeHash.isNotBlank()

            SettingsSectionHeader(icon = Icons.Filled.Delete, title = "PANIC VAULT WIPE (DURESS SHRED)")

        CyberCard(
            borderColor = if (hasPanicPin) com.example.ui.theme.RedEmergency else theme.border,
            modifier = Modifier.fillMaxWidth().testTag("panic_vault_wipe_card")
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "EMERGENCY PANIC PIN",
                            color = theme.textPrimary,
                            fontSize = 13.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Entering this PIN on the lock screen immediately wipes all vault media (videos, photos, audios) and opens a clean empty screen.",
                            color = theme.textMuted,
                            fontSize = 11.sp
                        )
                    }

                    TechBadge(
                        text = if (hasPanicPin) "ARMED" else "NOT SET",
                        accentColor = if (hasPanicPin) com.example.ui.theme.RedEmergency else theme.textMuted
                    )
                }

                if (!isEditingPanicPin) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilledTonalButton(
                            onClick = {
                                enteredPanicPin = ""
                                panicPinError = null
                                isEditingPanicPin = true
                            },
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = if (hasPanicPin) theme.surfaceElevated else theme.primary.copy(alpha = 0.15f),
                                contentColor = if (hasPanicPin) theme.textPrimary else theme.primary
                            ),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.weight(1f).testTag("setup_panic_pin_button")
                        ) {
                            Text(
                                text = if (hasPanicPin) "CHANGE PANIC PIN" else "SET UP PANIC PIN",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        if (hasPanicPin) {
                            FilledTonalButton(
                                onClick = { viewModel.clearPanicPin() },
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = com.example.ui.theme.RedEmergency.copy(alpha = 0.15f),
                                    contentColor = com.example.ui.theme.RedEmergency
                                ),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.testTag("clear_panic_pin_button")
                            ) {
                                Text("CLEAR", fontFamily = FontFamily.Monospace, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = enteredPanicPin,
                            onValueChange = {
                                if (it.length <= 4 && it.all { char -> char.isDigit() }) {
                                    enteredPanicPin = it
                                    panicPinError = null
                                }
                            },
                            label = { Text("Enter 4-Digit Panic PIN", fontSize = 11.sp, fontFamily = FontFamily.Monospace) },
                            placeholder = { Text("••••", fontFamily = FontFamily.Monospace) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            visualTransformation = PasswordVisualTransformation(),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = com.example.ui.theme.RedEmergency,
                                unfocusedBorderColor = theme.border,
                                focusedTextColor = theme.textPrimary,
                                unfocusedTextColor = theme.textPrimary
                            ),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.fillMaxWidth().testTag("panic_pin_input")
                        )

                        if (panicPinError != null) {
                            Text(
                                text = panicPinError!!,
                                color = com.example.ui.theme.RedEmergency,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilledTonalButton(
                                onClick = { isEditingPanicPin = false },
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = theme.surfaceElevated,
                                    contentColor = theme.textSecondary
                                ),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("CANCEL", fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                            }

                            Button(
                                onClick = {
                                    if (enteredPanicPin.length != 4) {
                                        panicPinError = "PIN must be exactly 4 digits."
                                    } else {
                                        viewModel.updatePanicPin(enteredPanicPin)
                                        isEditingPanicPin = false
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = com.example.ui.theme.RedEmergency,
                                    contentColor = Color.White
                                ),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.weight(1f).testTag("save_panic_pin_button")
                            ) {
                                Text("SAVE WIPE PIN", fontFamily = FontFamily.Monospace, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }

        // Decoy Duress PIN Card (Plausible Deniability)
        var isEditingDecoyPin by remember { mutableStateOf(false) }
        var enteredDecoyPin by remember { mutableStateOf("") }
        var decoyPinError by remember { mutableStateOf<String?>(null) }
        val hasDecoyPin = settings.decoyPinCodeHash.isNotBlank()

        SettingsSectionHeader(icon = Icons.Filled.Shield, title = "DECOY DURESS PIN (EMPTY VAULT)")

        CyberCard(
            borderColor = if (hasDecoyPin) com.example.ui.theme.AmberStatus else theme.border,
            modifier = Modifier.fillMaxWidth().testTag("decoy_pin_card")
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "DECOY PIN (NO DELETION)",
                            color = theme.textPrimary,
                            fontSize = 13.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Entering this PIN unlocks an empty facade vault without deleting real files, providing plausible deniability.",
                            color = theme.textMuted,
                            fontSize = 11.sp
                        )
                    }

                    TechBadge(
                        text = if (hasDecoyPin) "ACTIVE" else "NOT SET",
                        accentColor = if (hasDecoyPin) com.example.ui.theme.AmberStatus else theme.textMuted
                    )
                }

                if (!isEditingDecoyPin) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilledTonalButton(
                            onClick = {
                                enteredDecoyPin = ""
                                decoyPinError = null
                                isEditingDecoyPin = true
                            },
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = if (hasDecoyPin) theme.surfaceElevated else theme.primary.copy(alpha = 0.15f),
                                contentColor = if (hasDecoyPin) theme.textPrimary else theme.primary
                            ),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.weight(1f).testTag("setup_decoy_pin_button")
                        ) {
                            Text(
                                text = if (hasDecoyPin) "CHANGE DECOY PIN" else "SET UP DECOY PIN",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        if (hasDecoyPin) {
                            FilledTonalButton(
                                onClick = { viewModel.clearDecoyPin() },
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = com.example.ui.theme.AmberStatus.copy(alpha = 0.15f),
                                    contentColor = com.example.ui.theme.AmberStatus
                                ),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.testTag("clear_decoy_pin_button")
                            ) {
                                Text("CLEAR", fontFamily = FontFamily.Monospace, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = enteredDecoyPin,
                            onValueChange = {
                                if (it.length <= 4 && it.all { char -> char.isDigit() }) {
                                enteredDecoyPin = it
                                decoyPinError = null
                            }
                            },
                            label = { Text("Enter 4-Digit Decoy PIN", fontSize = 11.sp, fontFamily = FontFamily.Monospace) },
                            placeholder = { Text("••••", fontFamily = FontFamily.Monospace) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            visualTransformation = PasswordVisualTransformation(),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = com.example.ui.theme.AmberStatus,
                                unfocusedBorderColor = theme.border,
                                focusedTextColor = theme.textPrimary,
                                unfocusedTextColor = theme.textPrimary
                            ),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.fillMaxWidth().testTag("decoy_pin_input")
                        )

                        if (decoyPinError != null) {
                            Text(
                                text = decoyPinError!!,
                                color = com.example.ui.theme.RedEmergency,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilledTonalButton(
                                onClick = { isEditingDecoyPin = false },
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = theme.surfaceElevated,
                                    contentColor = theme.textSecondary
                                ),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("CANCEL", fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                            }

                            Button(
                                onClick = {
                                    if (enteredDecoyPin.length != 4) {
                                        decoyPinError = "PIN must be exactly 4 digits."
                                    } else {
                                        viewModel.updateDecoyPin(enteredDecoyPin)
                                        isEditingDecoyPin = false
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = com.example.ui.theme.AmberStatus,
                                    contentColor = Color.Black
                                ),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.weight(1f).testTag("save_decoy_pin_button")
                            ) {
                                Text("SAVE DECOY PIN", fontFamily = FontFamily.Monospace, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
        }

        // Permissions Section
        SettingsSectionHeader(icon = Icons.Filled.Security, title = "PERMISSIONS & SYSTEM")

        CyberCard(modifier = Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Manage camera, microphone, and notification permissions directly in Android Settings.",
                    color = theme.textSecondary,
                    fontSize = 11.sp
                )

                FilledTonalButton(
                    onClick = { PermissionManager.openAppSettings(context) },
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = theme.primary.copy(alpha = 0.15f),
                        contentColor = theme.primary
                    ),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.testTag("open_system_settings_button")
                ) {
                    Text("Open Android App Settings", fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                }
            }
        }

        // About / Info Section: Developed By MAMF
        SettingsSectionHeader(icon = Icons.Filled.Info, title = "ABOUT & APPLICATION INFO")

        CyberCard(
            borderColor = theme.primary,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("about_info_section")
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "SILENT GUARD SUITE",
                            color = theme.textPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Black,
                            fontFamily = FontFamily.Monospace,
                            letterSpacing = 1.sp
                        )
                        Text(
                            text = "Discreet Security & Emergency Guardian",
                            color = theme.textMuted,
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }

                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(theme.primary.copy(alpha = 0.15f))
                            .border(1.dp, theme.primary, RoundedCornerShape(6.dp))
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = "v2.5.0-PRO",
                            color = theme.primary,
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(theme.border)
                )

                // Builder Credit Banner
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(theme.primary.copy(alpha = 0.08f))
                        .border(1.dp, theme.primary.copy(alpha = 0.4f), RoundedCornerShape(8.dp))
                        .padding(14.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "SYSTEM ARCHITECTURE & BUILD",
                            color = theme.textMuted,
                            fontSize = 9.sp,
                            fontFamily = FontFamily.Monospace,
                            letterSpacing = 1.5.sp
                        )
                        Text(
                            text = "Developed By MAMF",
                            color = theme.primary,
                            fontSize = 18.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Black,
                            letterSpacing = 2.sp,
                            modifier = Modifier.testTag("developed_by_mamf")
                        )
                    }
                }

                Text(
                    text = "Zero-Knowledge Local Persistence • Background Hardware Key Trigger • Dynamic Stealth System Disguise Profiles",
                    color = theme.textSecondary,
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                    lineHeight = 14.sp
                )
            }
        }
    }
}

data class InstalledAppItem(
    val name: String,
    val packageName: String,
    val icon: Drawable
)

fun loadInstalledApps(context: Context): List<InstalledAppItem> {
    return try {
        val pm = context.packageManager ?: return emptyList()
        val intent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val activities = runCatching { pm.queryIntentActivities(intent, 0) }.getOrNull() ?: emptyList()
        activities.mapNotNull { ri ->
            try {
                val pkg = ri.activityInfo?.packageName ?: return@mapNotNull null
                val label = runCatching { ri.loadLabel(pm)?.toString() }.getOrNull() ?: ""
                val icon = runCatching { ri.loadIcon(pm) }.getOrNull()
                if (pkg != context.packageName && label.isNotBlank() && icon != null) {
                    InstalledAppItem(label, pkg, icon)
                } else null
            } catch (_: Throwable) {
                null
            }
        }.distinctBy { it.packageName }.sortedBy { it.name.lowercase() }
    } catch (_: Throwable) {
        emptyList()
    }
}

fun drawableToBitmap(drawable: Drawable?): Bitmap {
    if (drawable == null) {
        return Bitmap.createBitmap(160, 160, Bitmap.Config.ARGB_8888)
    }
    return try {
        if (drawable is BitmapDrawable && drawable.bitmap != null && !drawable.bitmap.isRecycled) {
            drawable.bitmap
        } else {
            val width = drawable.intrinsicWidth.takeIf { it > 0 } ?: 160
            val height = drawable.intrinsicHeight.takeIf { it > 0 } ?: 160
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            drawable.setBounds(0, 0, canvas.width, canvas.height)
            drawable.draw(canvas)
            bitmap
        }
    } catch (_: Throwable) {
        Bitmap.createBitmap(160, 160, Bitmap.Config.ARGB_8888)
    }
}

@Composable
private fun InstalledAppsPickerModal(
    apps: List<InstalledAppItem>,
    onDismiss: () -> Unit,
    onAppSelected: (InstalledAppItem) -> Unit
) {
    val theme = LocalCustomTheme.current
    var searchQuery by remember { mutableStateOf("") }
    val filteredApps = remember(searchQuery, apps) {
        if (searchQuery.isBlank()) apps else apps.filter {
            it.name.contains(searchQuery, ignoreCase = true) ||
            it.packageName.contains(searchQuery, ignoreCase = true)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.75f))
                .padding(16.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 560.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(theme.surfaceElevated)
                    .border(1.dp, theme.primary, RoundedCornerShape(16.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Filled.Apps, contentDescription = null, tint = theme.primary, modifier = Modifier.size(20.dp))
                        Text(
                            text = "INSTALLED APPS (${filteredApps.size})",
                            color = theme.textPrimary,
                            fontSize = 13.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(theme.surface)
                            .clickable { onDismiss() },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Filled.Close, contentDescription = "Close", tint = theme.textMuted, modifier = Modifier.size(16.dp))
                    }
                }

                Text(
                    text = "Select any installed app to use its real icon and name for your disguise profile.",
                    color = theme.textMuted,
                    fontSize = 11.sp
                )

                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search installed apps...", fontSize = 12.sp, color = theme.textMuted) },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = theme.textMuted, modifier = Modifier.size(18.dp)) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = theme.primary,
                        unfocusedBorderColor = theme.border,
                        focusedTextColor = theme.textPrimary,
                        unfocusedTextColor = theme.textPrimary
                    ),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth().testTag("installed_apps_search_input")
                )

                if (filteredApps.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (apps.isEmpty()) "Loading installed applications..." else "No matching apps found",
                            color = theme.textMuted,
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(filteredApps, key = { it.packageName }) { appItem ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(theme.surface)
                                    .border(0.5.dp, theme.border, RoundedCornerShape(8.dp))
                                    .clickable { onAppSelected(appItem) }
                                    .padding(10.dp)
                                    .testTag("app_item_${appItem.packageName}"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                val bitmap = remember(appItem.packageName) {
                                    drawableToBitmap(appItem.icon)
                                }
                                Image(
                                    bitmap = bitmap.asImageBitmap(),
                                    contentDescription = appItem.name,
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                )

                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = appItem.name,
                                        color = theme.textPrimary,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        fontFamily = FontFamily.Monospace
                                    )
                                    Text(
                                        text = appItem.packageName,
                                        color = theme.textMuted,
                                        fontSize = 10.sp,
                                        maxLines = 1
                                    )
                                }

                                Text(
                                    text = "SELECT",
                                    color = theme.primary,
                                    fontSize = 10.sp,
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

@Composable
private fun DisguiseAndAliasContent(viewModel: SettingsViewModel) {
    val context = LocalContext.current
    val settings by viewModel.userSettings.collectAsState()
    val theme = LocalCustomTheme.current
    val currentAlias = LauncherAlias.fromKey(settings.activeLauncherAlias)

    var customName by remember(settings.customMaskName) {
        mutableStateOf(settings.customMaskName.ifBlank { "" })
    }
    var selectedBaseAlias by remember(settings.activeLauncherAlias) {
        mutableStateOf(currentAlias)
    }
    var customImageBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var showInstalledAppsDialog by remember { mutableStateOf(false) }
    var installedAppsList by remember { mutableStateOf<List<InstalledAppItem>>(emptyList()) }

    LaunchedEffect(settings.customIconPath) {
        if (settings.customIconPath.isNotBlank()) {
            val loaded = CustomShortcutManager.loadCustomIconFromDisk(settings.customIconPath)
            if (loaded != null) {
                customImageBitmap = loaded
            }
        } else {
            customImageBitmap = null
        }
    }

    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            val decoded = CustomShortcutManager.decodeUriToBitmap(context, uri, 512)
            if (decoded != null) {
                customImageBitmap = decoded
                viewModel.setCustomIconBitmap(context, decoded)
            }
        }
    }

    if (showInstalledAppsDialog) {
        InstalledAppsPickerModal(
            apps = installedAppsList,
            onDismiss = { showInstalledAppsDialog = false },
            onAppSelected = { app ->
                customName = app.name
                val bmp = drawableToBitmap(app.icon)
                customImageBitmap = bmp
                val resolved = viewModel.resolveAliasForName(app.name)
                selectedBaseAlias = resolved
                viewModel.setCustomIconBitmap(context, bmp)
                viewModel.applyCustomProfile(app.name, resolved)
                showInstalledAppsDialog = false
            }
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        // Calculator Disguise Launch Toggle
        val hasSecurityPin = settings.pinCodeHash.isNotBlank() || com.example.security.AppSecurityManager.hasPinConfigured(context)
        val isDisguiseActive = settings.calculatorDisguiseEnabled && hasSecurityPin

        CyberCard(
            borderColor = if (isDisguiseActive) theme.primary else theme.border,
            modifier = Modifier.fillMaxWidth().testTag("calculator_disguise_card")
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Apps,
                            contentDescription = null,
                            tint = if (isDisguiseActive) theme.primary else theme.textMuted,
                            modifier = Modifier.size(24.dp)
                        )
                        Column {
                            Text(
                                text = "CALCULATOR DISGUISE LAUNCH",
                                color = theme.textPrimary,
                                fontSize = 13.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = if (!hasSecurityPin) {
                                    "⚠️ Security PIN required! Set up a PIN code in 'SECURITY & OPTIONS' tab first."
                                } else {
                                    "Opens working calculator facade on launch. Type your PIN and tap = to unlock."
                                },
                                color = if (!hasSecurityPin) com.example.ui.theme.AmberStatus else theme.textMuted,
                                fontSize = 11.sp
                            )
                        }
                    }
                    Switch(
                        checked = isDisguiseActive,
                        enabled = hasSecurityPin,
                        onCheckedChange = { viewModel.toggleCalculatorDisguise(it) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = if (theme.isDark) Color(0xFF0A0E17) else Color.White,
                            checkedTrackColor = theme.primary,
                            disabledCheckedTrackColor = theme.border,
                            disabledUncheckedTrackColor = theme.surfaceElevated
                        ),
                        modifier = Modifier.testTag("calculator_disguise_launch_switch")
                    )
                }

                if (!hasSecurityPin) {
                    Text(
                        text = "UNAVAILABLE • NO SECURITY PIN SET",
                        color = com.example.ui.theme.AmberStatus,
                        fontSize = 9.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // Section: Active Disguise Header
        SettingsSectionHeader(icon = Icons.Filled.Widgets, title = "ACTIVE SYSTEM DISGUISE")

        // Active Profile Status Card
        CyberCard(
            borderColor = theme.primary,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(theme.surfaceElevated)
                        .border(1.dp, theme.border, RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    if (customImageBitmap != null && !customImageBitmap!!.isRecycled) {
                        Image(
                            bitmap = customImageBitmap!!.asImageBitmap(),
                            contentDescription = "Active Custom Icon",
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        SafeAliasIcon(
                            alias = currentAlias,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    val displayName = if (settings.customMaskName.isNotBlank()) {
                        settings.customMaskName
                    } else {
                        runCatching { stringResource(id = currentAlias.labelRes) }.getOrDefault(currentAlias.aliasName)
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = displayName,
                            color = theme.textPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace
                        )
                        Icon(
                            imageVector = Icons.Filled.CheckCircle,
                            contentDescription = "Active",
                            tint = theme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Text(
                        text = if (settings.customIconPath.isNotBlank()) "Custom Icon & Name camouflage active" else currentAlias.description,
                        color = theme.textMuted,
                        fontSize = 11.sp
                    )
                }

                TechBadge(text = "ACTIVE", accentColor = theme.primary)
            }
        }

        // Section: System Profile Customization Options
        SettingsSectionHeader(icon = Icons.Filled.Tune, title = "CUSTOMIZE PROFILE NAME & ICON")

        CyberCard(modifier = Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "CUSTOM PROFILE NAME",
                    color = theme.textSecondary,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = customName,
                        onValueChange = { customName = it },
                        placeholder = { Text("e.g. Calculator, Notes, Audio Memo", fontSize = 12.sp, color = theme.textMuted) },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = theme.primary,
                            unfocusedBorderColor = theme.border,
                            focusedTextColor = theme.textPrimary,
                            unfocusedTextColor = theme.textPrimary
                        ),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("custom_profile_name_input")
                    )

                    Button(
                        onClick = {
                            val nameToApply = customName.trim().ifBlank {
                                runCatching { context.getString(selectedBaseAlias.labelRes) }.getOrDefault(selectedBaseAlias.aliasName)
                            }
                            viewModel.applyCustomProfile(nameToApply, selectedBaseAlias)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = theme.primary),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.testTag("save_profile_name_button")
                    ) {
                        Text("APPLY", fontSize = 11.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                    }
                }

                // Quick Name Presets
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(listOf("Calculator", "Notes", "Health Monitor", "Voice Memo", "Files", "Weather", "Clock")) { preset ->
                        SegmentChoiceChip(
                            label = preset,
                            isSelected = customName == preset,
                            onClick = {
                                customName = preset
                                val resolved = viewModel.resolveAliasForName(preset)
                                selectedBaseAlias = resolved
                                viewModel.applyCustomProfile(preset, resolved)
                            }
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(0.5.dp)
                        .background(theme.border)
                )

                // App Drawer Launcher Identity (Activity-Alias)
                Text(
                    text = "APP DRAWER LAUNCHER IDENTITY (ACTIVITY-ALIAS)",
                    color = theme.textSecondary,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold
                )

                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(LauncherAlias.entries.filter { it != LauncherAlias.DEFAULT }) { alias ->
                        val isAliasSelected = selectedBaseAlias == alias
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (isAliasSelected) theme.primary.copy(alpha = 0.15f) else theme.surfaceElevated)
                                .border(
                                    1.dp,
                                    if (isAliasSelected) theme.primary else theme.border,
                                    RoundedCornerShape(8.dp)
                                )
                                .clickable {
                                    selectedBaseAlias = alias
                                    if (customName.isBlank()) {
                                        customName = runCatching { context.getString(alias.labelRes) }.getOrDefault(alias.aliasName)
                                    }
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                                .testTag("select_base_alias_${alias.aliasName.lowercase()}")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                SafeAliasIcon(alias = alias, modifier = Modifier.size(22.dp))
                                val label = runCatching { stringResource(id = alias.labelRes) }.getOrDefault(alias.aliasName)
                                Text(
                                    text = label,
                                    fontSize = 11.sp,
                                    color = if (isAliasSelected) theme.primary else theme.textPrimary,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = if (isAliasSelected) FontWeight.Bold else FontWeight.Normal
                                )
                            }
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(0.5.dp)
                        .background(theme.border)
                )

                // Icon Selection
                Text(
                    text = "CUSTOM ICON OVERLAY (OPTIONAL)",
                    color = theme.textSecondary,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Pick from installed apps
                    Button(
                        onClick = {
                            installedAppsList = loadInstalledApps(context)
                            showInstalledAppsDialog = true
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = theme.surfaceElevated,
                            contentColor = theme.primary
                        ),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .weight(1f)
                            .border(1.dp, theme.primary, RoundedCornerShape(8.dp))
                            .testTag("pick_from_installed_apps_button")
                    ) {
                        Icon(Icons.Filled.Apps, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("INSTALLED APPS", fontSize = 11.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                    }

                    // Pick from file manager
                    Button(
                        onClick = {
                            imagePickerLauncher.launch("image/*")
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = theme.surfaceElevated,
                            contentColor = theme.textPrimary
                        ),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .weight(1f)
                            .border(1.dp, theme.border, RoundedCornerShape(8.dp))
                            .testTag("pick_from_file_manager_button")
                    ) {
                        Icon(Icons.Filled.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("FILE MANAGER", fontSize = 11.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                    }
                }

                if (customImageBitmap != null || settings.customIconPath.isNotBlank()) {
                    FilledTonalButton(
                        onClick = {
                            customImageBitmap = null
                            viewModel.clearCustomIcon()
                        },
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = Color.Red.copy(alpha = 0.12f),
                            contentColor = Color.Red
                        ),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("reset_custom_icon_button")
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("RESET TO DEFAULT PROFILE ICON", fontSize = 10.sp, fontFamily = FontFamily.Monospace)
                    }
                }

                // Apply to App Drawer Action Button
                Button(
                    onClick = {
                        val nameToApply = customName.trim().ifBlank { context.getString(selectedBaseAlias.labelRes) }
                        viewModel.applyCustomProfile(nameToApply, selectedBaseAlias)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = theme.primary),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .testTag("apply_custom_profile_btn")
                ) {
                    Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "APPLY CUSTOM PROFILE TO APP DRAWER",
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // Section: Built-in System Profiles
        SettingsSectionHeader(icon = Icons.Filled.Widgets, title = "PRE-CONFIGURED SYSTEM PROFILES")

        // Active Profile Card
        CyberCard(
            borderColor = theme.primary,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                SafeAliasIcon(
                    alias = currentAlias,
                    modifier = Modifier.size(52.dp)
                )

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val activeLabel = runCatching { stringResource(id = currentAlias.labelRes) }.getOrDefault(currentAlias.aliasName)
                        Text(
                            text = activeLabel,
                            color = theme.textPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace
                        )
                        Icon(
                            imageVector = Icons.Filled.CheckCircle,
                            contentDescription = "Active",
                            tint = theme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Text(
                        text = currentAlias.description,
                        color = theme.textMuted,
                        fontSize = 11.sp
                    )
                }

                TechBadge(text = "ACTIVE", accentColor = theme.primary)
            }
        }

        // All Profiles
        LauncherAlias.entries.forEach { alias ->
            val isSelected = alias == currentAlias
            AliasProfileCard(
                alias = alias,
                isActive = isSelected,
                onSelect = { viewModel.switchLauncherAlias(alias) }
            )
        }
    }
}

@Composable
private fun rememberSafeDrawablePainter(iconRes: Int): Painter? {
    if (iconRes == 0) return null
    val context = LocalContext.current

    return remember(iconRes) {
        runCatching {
            val bitmap = CustomShortcutManager.getCachedDrawableBitmap(context, iconRes, 192) ?: return@runCatching null
            BitmapPainter(bitmap.asImageBitmap())
        }.getOrNull()
    }
}

@Composable
private fun SafeDrawableIcon(
    iconRes: Int,
    modifier: Modifier = Modifier
) {
    val theme = LocalCustomTheme.current
    val painter = rememberSafeDrawablePainter(iconRes)
    if (painter != null) {
        Image(painter = painter, contentDescription = null, modifier = modifier)
    } else {
        Icon(Icons.Filled.Shield, contentDescription = null, tint = theme.primary, modifier = modifier)
    }
}

@Composable
private fun SafeAliasIcon(
    alias: LauncherAlias?,
    modifier: Modifier = Modifier
) {
    val theme = LocalCustomTheme.current
    val iconRes = alias?.iconRes ?: 0
    val painterResult = rememberSafeDrawablePainter(iconRes)

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(theme.surfaceElevated)
            .border(1.dp, theme.border, RoundedCornerShape(12.dp)),
        contentAlignment = Alignment.Center
    ) {
        if (painterResult != null) {
            Image(
                painter = painterResult,
                contentDescription = alias?.aliasName ?: "Disguise Profile Icon",
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Icon(
                imageVector = Icons.Filled.Shield,
                contentDescription = alias?.aliasName ?: "Disguise Profile Icon",
                tint = theme.primary,
                modifier = Modifier.size(24.dp)
            )
        }
    }
}

@Composable
private fun AliasProfileCard(
    alias: LauncherAlias,
    isActive: Boolean,
    onSelect: () -> Unit
) {
    val theme = LocalCustomTheme.current
    val borderColor = if (isActive) theme.primary else theme.border
    val bg = if (isActive) theme.primary.copy(alpha = 0.08f) else theme.surfaceElevated

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .border(1.dp, borderColor, RoundedCornerShape(12.dp))
            .clickable { onSelect() }
            .padding(14.dp)
            .testTag("launcher_alias_${alias.aliasName.lowercase()}")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            SafeAliasIcon(
                alias = alias,
                modifier = Modifier.size(46.dp)
            )

            Column(modifier = Modifier.weight(1f)) {
                val label = runCatching { stringResource(id = alias.labelRes) }.getOrDefault(alias.aliasName)
                Text(
                    text = label,
                    color = theme.textPrimary,
                    fontSize = 14.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = alias.description.orEmpty(),
                    color = theme.textMuted,
                    fontSize = 11.sp
                )
            }

            if (isActive) {
                TechBadge(text = "CURRENT", accentColor = theme.primary)
            } else {
                Button(
                    onClick = onSelect,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = theme.primary.copy(alpha = 0.15f),
                        contentColor = theme.primary
                    ),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.testTag("apply_alias_${alias.aliasName.lowercase()}")
                ) {
                    Text("Apply", fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                }
            }
        }
    }
}

@Composable
private fun SettingsSectionHeader(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String) {
    val theme = LocalCustomTheme.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.padding(top = 8.dp)
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = theme.primary, modifier = Modifier.size(18.dp))
        Text(
            text = title,
            color = theme.primary,
            fontSize = 12.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.sp
        )
    }
}

@Composable
private fun SegmentChoiceChip(
    label: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val theme = LocalCustomTheme.current
    FilledTonalButton(
        onClick = onClick,
        colors = ButtonDefaults.filledTonalButtonColors(
            containerColor = if (isSelected) theme.primary else theme.surfaceElevated,
            contentColor = if (isSelected) (if (theme.isDark) Color(0xFF0A0E17) else Color.White) else theme.textSecondary
        ),
        shape = RoundedCornerShape(8.dp),
        modifier = modifier
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
        )
    }
}
