package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.theme.AudioViolet
import com.example.ui.theme.AudioVioletDeep
import com.example.ui.theme.AudioVioletNight
import com.example.ui.theme.AudioVioletStrong
import com.example.ui.theme.semantic

/**
 * Emergency Audio Capture Button mirroring Emergency Video and Photo button styling.
 * Supports background audio pipeline trigger with reactive pulsing aura and duration display.
 */
@Composable
fun EmergencyAudioButton(
    isRecording: Boolean,
    durationText: String = "",
    statusText: String = "",
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    buttonSize: Dp = 148.dp
) {
    val pulse = rememberPulse(isRecording, activeScale = 1.20f, activeAlpha = 0.70f, activeMillis = 600)

    // Violet palette for audio mode; white content stays >= 4.5:1 on the core.
    val ringColor = MaterialTheme.semantic.audio
    val coreColor = if (isRecording) AudioVioletStrong else AudioVioletDeep
    val haloColor = AudioViolet

    val outerSize = buttonSize
    val auraSize = buttonSize * 0.95f
    val ringSize = buttonSize * 0.85f
    val coreSize = buttonSize * 0.75f
    val iconSize = (buttonSize.value * 0.22f).dp.coerceIn(24.dp, 36.dp)

    val tight = buttonSize < 160.dp && LocalDensity.current.fontScale > 1.3f
    val showTimer = isRecording && durationText.isNotBlank()

    val description = stringResource(
        if (isRecording) R.string.comp_audio_stop else R.string.comp_audio_start
    ) + if (showTimer) ", $durationText" else ""
    val idleState = stringResource(R.string.comp_state_idle)
    val recordingState = stringResource(R.string.comp_state_recording)
    val state = listOf(if (isRecording) recordingState else idleState, statusText)
        .filter { it.isNotBlank() }
        .joinToString(", ")

    Box(
        modifier = modifier
            .size(outerSize)
            .testTag("emergency_audio_button"),
        contentAlignment = Alignment.Center
    ) {
        // Outer pulsing glow aura (mirrored styling)
        Box(
            modifier = Modifier
                .size(auraSize)
                .scale(pulse.scale.value)
                .clip(CircleShape)
                .background(haloColor.copy(alpha = pulse.alpha.value))
        )

        // Middle cyber ring border
        Box(
            modifier = Modifier
                .size(ringSize)
                .clip(CircleShape)
                .border(
                    width = if (isRecording) 3.dp else 2.dp,
                    color = ringColor,
                    shape = CircleShape
                )
        )

        // Center clickable button core: one merged node for screen readers
        Box(
            modifier = Modifier
                .size(coreSize)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            coreColor,
                            if (isRecording) AudioVioletDeep else AudioVioletNight
                        )
                    )
                )
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = ripple(color = Color.White),
                    role = Role.Button,
                    onClick = onClick
                )
                .semantics {
                    contentDescription = description
                    stateDescription = state
                },
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .padding(2.dp)
                    .clearAndSetSemantics {}
            ) {
                Icon(
                    imageVector = if (isRecording) Icons.Filled.Stop else Icons.Filled.Mic,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(iconSize)
                )

                if (!tight) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = stringResource(if (isRecording) R.string.comp_label_rec else R.string.comp_label_audio),
                        color = Color.White,
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Black,
                        maxLines = 1
                    )
                }

                val subtitle = when {
                    showTimer -> durationText
                    !tight && buttonSize >= 130.dp -> statusText
                    else -> ""
                }
                if (subtitle.isNotBlank()) {
                    Text(
                        text = subtitle,
                        color = Color.White,
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
            }
        }
    }
}
