package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.SdStorage
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.AmberStatus
import com.example.ui.theme.GreenSuccess
import com.example.ui.theme.LocalCustomTheme
import com.example.ui.theme.RedEmergency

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
                    text = "SYSTEM TELEMETRY",
                    color = theme.textSecondary,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp
                )
                TechBadge(
                    text = if (isRecording) "RECORDING" else "READY",
                    accentColor = if (isRecording) RedEmergency else GreenSuccess
                )
            }

            // Metrics Grid
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                StatusMetricItem(
                    icon = Icons.Filled.Videocam,
                    label = "CAMERA",
                    value = if (cameraReady) "ACTIVE" else "STANDBY",
                    valueColor = if (cameraReady) theme.primary else theme.textMuted
                )

                StatusMetricItem(
                    icon = Icons.Filled.SdStorage,
                    label = "VAULT",
                    value = "$storageUsedPercent%",
                    valueColor = if (storageUsedPercent > 85) AmberStatus else theme.primary
                )

                StatusMetricItem(
                    icon = Icons.Filled.BatteryChargingFull,
                    label = "BATTERY",
                    value = "$batteryPercentage%",
                    valueColor = if (batteryPercentage < 20) RedEmergency else GreenSuccess
                )

                StatusMetricItem(
                    icon = if (micEnabled) Icons.Filled.Mic else Icons.Filled.MicOff,
                    label = "AUDIO",
                    value = if (micEnabled) "MIC ON" else "MIC OFF",
                    valueColor = if (micEnabled) theme.primary else theme.textMuted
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
    valueColor: Color
) {
    val theme = LocalCustomTheme.current
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = valueColor,
            modifier = Modifier.size(18.dp)
        )
        Text(
            text = label,
            fontSize = 9.sp,
            color = theme.textMuted,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Medium
        )
        Text(
            text = value,
            fontSize = 12.sp,
            color = theme.textPrimary,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold
        )
    }
}
