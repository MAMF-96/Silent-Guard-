package com.example.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Slider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.camera.AudioBitrate
import com.example.camera.AudioFormat
import com.example.camera.PhotoQualityOption
import com.example.camera.VideoQualityOption
import com.example.ui.viewmodel.SettingsViewModel

/** Recording & capture: video, photo and audio quality, camera preference. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RecordingSettingsSection(viewModel: SettingsViewModel) {
    val settings by viewModel.userSettings.collectAsState()
    val readOnly by viewModel.protectedSettingsReadOnly.collectAsState()

    // WAV is not supported by storage: migrate any stale WAV choice to AAC.
    LaunchedEffect(settings.audioFormat) {
        if (settings.audioFormat != AudioFormat.AAC) viewModel.updateAudioFormat(AudioFormat.AAC)
    }

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        // --- Video ---
        SettingsGroupHeader(Icons.Filled.Videocam, stringResource(R.string.settings_video_header))
        SettingsCard {
            SettingLabel(stringResource(R.string.settings_segment_duration))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                listOf(0, 60, 300, 600, 900, 1800, 3600).forEach { sec ->
                    ChoiceChip(
                        label = if (sec == 0) {
                            stringResource(R.string.settings_segment_unlimited)
                        } else {
                            pluralStringResource(R.plurals.settings_minutes, sec / 60, sec / 60)
                        },
                        selected = settings.segmentDurationSec == sec,
                        onClick = { viewModel.updateSegmentDuration(sec) },
                        testTag = "segment_duration_$sec"
                    )
                }
            }
            HelpText(
                if (settings.segmentDurationSec == 0) {
                    stringResource(R.string.settings_segment_unlimited_help)
                } else {
                    stringResource(R.string.settings_segment_split_help, settings.segmentDurationSec / 60)
                }
            )

            SettingLabel(stringResource(R.string.settings_video_quality))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                VideoQualityOption.entries.forEach { option ->
                    ChoiceChip(
                        label = option.shortLabel,
                        selected = settings.videoQuality == option,
                        onClick = { viewModel.updateVideoQuality(option) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            SettingLabel(stringResource(R.string.settings_video_fps))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(30, 60).forEach { fps ->
                    ChoiceChip(
                        label = stringResource(R.string.settings_fps_value, fps),
                        selected = settings.videoFps == fps,
                        onClick = { viewModel.updateVideoFps(fps) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            SettingSwitchRow(
                title = stringResource(R.string.settings_record_audio_title),
                description = stringResource(R.string.settings_record_audio_desc),
                checked = settings.recordAudio,
                onCheckedChange = { viewModel.updateRecordAudio(it) },
                testTag = "setting_audio_switch"
            )

            SettingLabel(stringResource(R.string.settings_camera_preference))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ChoiceChip(
                    label = stringResource(R.string.settings_camera_rear),
                    selected = settings.preferredLens == "BACK",
                    onClick = { viewModel.updatePreferredLens("BACK") },
                    modifier = Modifier.weight(1f)
                )
                ChoiceChip(
                    label = stringResource(R.string.settings_camera_front),
                    selected = settings.preferredLens == "FRONT",
                    onClick = { viewModel.updatePreferredLens("FRONT") },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // --- Photo ---
        SettingsGroupHeader(Icons.Filled.CameraAlt, stringResource(R.string.settings_photo_header))
        SettingsCard {
            if (readOnly) ReadOnlyNote()
            SettingSwitchRow(
                title = stringResource(R.string.settings_emergency_photos_title),
                description = stringResource(R.string.settings_emergency_photos_desc),
                checked = settings.emergencyPhotosEnabled,
                onCheckedChange = { viewModel.updateEmergencyPhotosEnabled(it) },
                enabled = !readOnly,
                testTag = "emergency_photos_switch"
            )
            SettingLabel(stringResource(R.string.settings_photo_resolution))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PhotoQualityOption.entries.forEach { option ->
                    ChoiceChip(
                        label = if (option == PhotoQualityOption.MAX) stringResource(R.string.settings_photo_max) else option.label,
                        selected = settings.photoQuality == option,
                        onClick = { viewModel.updatePhotoQuality(option) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            JpegQualitySlider(current = settings.jpegQuality, onCommit = { viewModel.updateJpegQuality(it) })
        }

        // --- Audio ---
        SettingsGroupHeader(Icons.Filled.Mic, stringResource(R.string.settings_audio_header))
        SettingsCard {
            if (readOnly) ReadOnlyNote()
            SettingSwitchRow(
                title = stringResource(R.string.settings_emergency_audio_title),
                description = stringResource(R.string.settings_emergency_audio_desc),
                checked = settings.emergencyAudioEnabled,
                onCheckedChange = { viewModel.updateEmergencyAudioEnabled(it) },
                enabled = !readOnly,
                testTag = "emergency_audio_switch"
            )
            SettingLabel(stringResource(R.string.settings_audio_format))
            HelpText(stringResource(R.string.settings_audio_format_aac))
            SettingLabel(stringResource(R.string.settings_audio_bitrate))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AudioBitrate.entries.forEach { bitrate ->
                    ChoiceChip(
                        label = bitrate.label,
                        selected = settings.audioBitrate == bitrate,
                        onClick = { viewModel.updateAudioBitrate(bitrate) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

/** Slider that writes on release, not on every drag frame. */
@Composable
private fun JpegQualitySlider(current: Int, onCommit: (Int) -> Unit) {
    var value by remember(current) { mutableFloatStateOf(current.toFloat()) }
    val label = stringResource(R.string.settings_jpeg_quality, value.toInt())
    SettingLabel(label)
    Slider(
        value = value,
        onValueChange = { value = it },
        onValueChangeFinished = { onCommit(value.toInt()) },
        valueRange = 1f..100f,
        modifier = Modifier
            .fillMaxWidth()
            .semantics { contentDescription = label }
            .testTag("jpeg_quality_slider")
    )
}
