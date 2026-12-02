package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.LocalCustomTheme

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
    val theme = LocalCustomTheme.current
    val infiniteTransition = rememberInfiniteTransition(label = "audio_pulse_transition")

    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = if (isRecording) 1.20f else 1.05f,
        animationSpec = infiniteRepeatable(
            animation = tween(if (isRecording) 600 else 1800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "audio_pulse_scale"
    )

    val haloAlpha by infiniteTransition.animateFloat(
        initialValue = 0.2f,
        targetValue = if (isRecording) 0.70f else 0.35f,
        animationSpec = infiniteRepeatable(
            animation = tween(if (isRecording) 600 else 1800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "audio_halo_alpha"
    )

    // Neon Purple/Violet Cyber Palette for Audio Mode
    val audioAccentColor = Color(0xFFA855F7) // Violet-500
    val audioCoreColor = if (isRecording) Color(0xFF9333EA) else Color(0xFF6B21A8)
    val haloColor = audioAccentColor.copy(alpha = 0.7f)

    val outerSize = buttonSize
    val auraSize = buttonSize * 0.95f
    val ringSize = buttonSize * 0.85f
    val coreSize = buttonSize * 0.75f
    val iconSize = (buttonSize.value * 0.22f).dp.coerceIn(24.dp, 36.dp)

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
                .scale(pulseScale)
                .clip(CircleShape)
                .background(haloColor.copy(alpha = haloAlpha))
        )

        // Middle cyber ring border
        Box(
            modifier = Modifier
                .size(ringSize)
                .clip(CircleShape)
                .border(
                    width = if (isRecording) 3.dp else 2.dp,
                    color = if (isRecording) audioAccentColor else audioAccentColor.copy(alpha = 0.5f),
                    shape = CircleShape
                )
        )

        // Center clickable button core
        Box(
            modifier = Modifier
                .size(coreSize)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            if (isRecording) audioAccentColor else audioCoreColor,
                            if (isRecording) audioCoreColor else Color(0xFF1E1035)
                        )
                    )
                )
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = ripple(color = Color.White),
                    onClick = onClick
                ),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(2.dp)
            ) {
                Icon(
                    imageVector = if (isRecording) Icons.Filled.Stop else Icons.Filled.Mic,
                    contentDescription = if (isRecording) "Stop Audio Recording" else "Start Audio Recording",
                    tint = Color.White,
                    modifier = Modifier.size(iconSize)
                )

                Spacer(modifier = Modifier.height(2.dp))

                Text(
                    text = if (isRecording) "REC" else "AUDIO",
                    color = Color.White,
                    fontSize = if (buttonSize < 120.dp) 9.sp else 11.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 1.sp
                )

                if (isRecording && durationText.isNotBlank()) {
                    Text(
                        text = durationText,
                        color = Color.White.copy(alpha = 0.9f),
                        fontSize = if (buttonSize < 120.dp) 8.sp else 9.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold
                    )
                } else if (statusText.isNotBlank()) {
                    Text(
                        text = statusText,
                        color = Color.White.copy(alpha = 0.8f),
                        fontSize = if (buttonSize < 120.dp) 7.sp else 8.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }
        }
    }
}
