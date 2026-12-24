package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.SdStorage
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.LocalCustomTheme
import com.example.ui.theme.semantic
import com.example.ui.theme.trackedSpacing

@Composable
fun StatusCard(
    isRecording: Boolean,
    batteryPercentage: Int,
    storageUsedPercent: Int,
    micEnabled: Boolean,
    cameraReady: Boolean,
    modifier: Modifier = Modifier
) {
    val theme = LocalCustomTheme.current
    val semantic = MaterialTheme.semantic

    CyberCard(
        modifier = modifier.fillMaxWidth(),
        isAlert = isRecording
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            // Header Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.comp_status_title),
                    color = theme.textSecondary,
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = trackedSpacing(1.sp),
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 8.dp)
                        .semantics { heading() }
                )
                TechBadge(
                    text = stringResource(if (isRecording) R.string.comp_status_recording else R.string.comp_status_ready),
                    accentColor = if (isRecording) semantic.danger else semantic.success
                )
            }

            // Metrics Grid
            Row(modifier = Modifier.fillMaxWidth()) {
                StatusMetricItem(
                    icon = Icons.Filled.Videocam,
                    label = stringResource(R.string.comp_status_camera),
                    value = stringResource(if (cameraReady) R.string.comp_status_active else R.string.comp_status_standby),
                    valueColor = if (cameraReady) theme.primary else theme.textMuted,
                    modifier = Modifier.weight(1f)
                )

                StatusMetricItem(
                    icon = Icons.Filled.SdStorage,
                    label = stringResource(R.string.comp_status_vault),
                    value = stringResource(R.string.comp_percent, storageUsedPercent),
                    valueColor = if (storageUsedPercent > 85) semantic.warning else theme.primary,
                    modifier = Modifier.weight(1f)
                )

                StatusMetricItem(
                    icon = Icons.Filled.BatteryChargingFull,
                    label = stringResource(R.string.comp_status_battery),
                    value = stringResource(R.string.comp_percent, batteryPercentage),
                    valueColor = if (batteryPercentage < 20) semantic.danger else semantic.success,
                    modifier = Modifier.weight(1f)
                )

                StatusMetricItem(
                    icon = if (micEnabled) Icons.Filled.Mic else Icons.Filled.MicOff,
                    label = stringResource(R.string.comp_status_audio),
                    value = stringResource(if (micEnabled) R.string.comp_status_mic_on else R.string.comp_status_mic_off),
                    valueColor = if (micEnabled) theme.primary else theme.textMuted,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun StatusMetricItem(
    icon: ImageVector,
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier
) {
    val theme = LocalCustomTheme.current
    Column(
        modifier = modifier.semantics(mergeDescendants = true) {},
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = valueColor,
            modifier = Modifier.size(18.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = theme.textMuted,
            fontFamily = FontFamily.Monospace,
            textAlign = TextAlign.Center
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelSmall,
            color = theme.textPrimary,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )
    }
}
