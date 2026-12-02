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
import androidx.compose.material.icons.filled.FiberManualRecord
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.LocalCustomTheme
import com.example.ui.theme.RedEmergency
import com.example.ui.theme.RedGlow

@Composable
fun RecordingButton(
    isRecording: Boolean,
    timerText: String = "",
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    buttonSize: Dp = 200.dp
) {
    val theme = LocalCustomTheme.current
    val infiniteTransition = rememberInfiniteTransition(label = "pulse_transition")

    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = if (isRecording) 1.15f else 1.05f,
        animationSpec = infiniteRepeatable(
            animation = tween(if (isRecording) 800 else 1800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_scale"
    )

    val haloAlpha by infiniteTransition.animateFloat(
        initialValue = 0.2f,
        targetValue = if (isRecording) 0.6f else 0.35f,
        animationSpec = infiniteRepeatable(
            animation = tween(if (isRecording) 800 else 1800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "halo_alpha"
    )

    val primaryColor = if (isRecording) RedEmergency else theme.primary
    val haloColor = if (isRecording) RedGlow else theme.primaryGlow

    val outerSize = buttonSize
    val auraSize = buttonSize * 0.95f
    val ringSize = buttonSize * 0.85f
    val coreSize = buttonSize * 0.75f
    val iconSize = (buttonSize.value * 0.20f).dp.coerceIn(24.dp, 36.dp)

    Box(
        modifier = modifier
            .size(outerSize)
            .testTag("emergency_record_button"),
        contentAlignment = Alignment.Center
    ) {
        // Outer pulsing glow aura
        Box(
            modifier = Modifier
                .size(auraSize)
                .scale(pulseScale)
                .clip(CircleShape)
                .background(haloColor.copy(alpha = haloAlpha))
        )

        // Middle ring border
        Box(
            modifier = Modifier
                .size(ringSize)
                .clip(CircleShape)
                .border(2.dp, primaryColor.copy(alpha = 0.5f), CircleShape)
        )

        // Main core button
        Box(
            modifier = Modifier
                .size(coreSize)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            primaryColor.copy(alpha = 0.25f),
                            theme.surface
                        )
                    )
                )
                .border(2.5.dp, primaryColor, CircleShape)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = ripple(bounded = true, color = primaryColor),
                    onClick = onClick
                ),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(4.dp)
            ) {
                Icon(
                    imageVector = if (isRecording) Icons.Filled.Stop else Icons.Filled.FiberManualRecord,
                    contentDescription = if (isRecording) "Stop Recording" else "Start Recording",
                    tint = primaryColor,
                    modifier = Modifier.size(iconSize)
                )

                Spacer(modifier = Modifier.height(2.dp))

                Text(
                    text = if (isRecording) "STOP" else "RECORD",
                    color = primaryColor,
                    fontSize = if (buttonSize < 160.dp) 12.sp else 15.sp,
                    fontWeight = FontWeight.Black,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = if (buttonSize < 160.dp) 1.5.sp else 2.sp
                )

                if (isRecording && timerText.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = timerText,
                        color = theme.textPrimary,
                        fontSize = if (buttonSize < 160.dp) 10.sp else 12.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }
        }
    }
}
