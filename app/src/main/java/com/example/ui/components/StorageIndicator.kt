package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.storage.StorageStatus
import com.example.ui.theme.AmberStatus
import com.example.ui.theme.LocalCustomTheme
import com.example.ui.theme.RedEmergency

@Composable
fun StorageIndicator(
    storageStatus: StorageStatus?,
    modifier: Modifier = Modifier
) {
    if (storageStatus == null) return
    val theme = LocalCustomTheme.current

    val percent = (storageStatus.usedPercentageOfQuota * 100).toInt()
    val barColor = when {
        storageStatus.quotaExceeded -> RedEmergency
        storageStatus.warningThresholdReached -> AmberStatus
        else -> theme.primary
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "VAULT QUOTA (${storageStatus.formattedVaultUsed} / ${storageStatus.formattedQuota})",
                color = theme.textMuted,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = "$percent%",
                color = barColor,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold
            )
        }

        // Progress track
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(theme.surfaceElevated)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(storageStatus.usedPercentageOfQuota)
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(barColor)
            )
        }
    }
}
