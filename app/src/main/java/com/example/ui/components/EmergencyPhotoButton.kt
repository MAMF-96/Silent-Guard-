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
import androidx.compose.material.icons.filled.CameraAlt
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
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
import com.example.ui.theme.LocalCustomTheme
import com.example.ui.theme.semantic

/**
 * Emergency Photo Capture Button mirroring the Emergency Video RecordingButton styling.
 * Supports single-shot trigger with reactive pulsing aura and feedback state.
 */
@Composable
fun EmergencyPhotoButton(
    isCapturing: Boolean,
    photoCount: Int = 0,
    statusText: String = "",
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    buttonSize: Dp = 148.dp
) {
    val theme = LocalCustomTheme.current
    val pulse = rememberPulse(isCapturing, activeScale = 1.18f, activeAlpha = 0.65f, activeMillis = 500)

    val primaryColor = MaterialTheme.semantic.warning
    val haloColor = primaryColor

    val outerSize = buttonSize
    val auraSize = buttonSize * 0.95f
    val ringSize = buttonSize * 0.85f
    val coreSize = buttonSize * 0.75f
    val iconSize = (buttonSize.value * 0.20f).dp.coerceIn(24.dp, 36.dp)

    val tight = buttonSize < 160.dp && LocalDensity.current.fontScale > 1.3f

    val displaySubtitle = when {
        isCapturing -> stringResource(R.string.comp_photo_saving)
        statusText.isNotBlank() -> statusText
        photoCount > 0 -> pluralStringResource(R.plurals.comp_photos_saved, photoCount, photoCount)
        else -> stringResource(R.string.comp_photo_single_shot)
    }
    val description = stringResource(R.string.comp_photo_take)

    Box(
        modifier = modifier
            .size(outerSize)
            .testTag("emergency_photo_button"),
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

        // Middle ring border
        Box(
            modifier = Modifier
                .size(ringSize)
                .clip(CircleShape)
                .border(2.dp, primaryColor.copy(alpha = 0.5f), CircleShape)
        )

        // Main core button: one merged node for screen readers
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
                    role = Role.Button,
                    onClick = onClick
                )
                .semantics {
                    contentDescription = description
                    stateDescription = displaySubtitle
                },
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .padding(4.dp)
                    .clearAndSetSemantics {}
            ) {
                Icon(
                    imageVector = Icons.Filled.CameraAlt,
                    contentDescription = null,
                    tint = primaryColor,
                    modifier = Modifier.size(iconSize)
                )

                if (!tight) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = stringResource(if (isCapturing) R.string.comp_label_snap else R.string.comp_label_photo),
                        color = primaryColor,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Black,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1
                    )
                }

                // The subtitle only fits in the large variant; screen readers get it as state.
                if (!tight && buttonSize >= 130.dp) {
                    Text(
                        text = displaySubtitle,
                        color = if (isCapturing) primaryColor else theme.textSecondary,
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1
                    )
                }
            }
        }
    }
}
