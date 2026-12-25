package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.storage.StorageStatus
import com.example.ui.theme.LocalCustomTheme
import com.example.ui.theme.LocalGlass
import com.example.ui.theme.monoFont
import com.example.ui.theme.semantic

@Composable
fun StorageIndicator(
    storageStatus: StorageStatus?,
    modifier: Modifier = Modifier
) {
    if (storageStatus == null) return
    val theme = LocalCustomTheme.current

    val percent = (storageStatus.usedPercentageOfQuota * 100).toInt()
    val barColor = when {
        storageStatus.quotaExceeded -> MaterialTheme.semantic.danger
        storageStatus.warningThresholdReached -> MaterialTheme.semantic.warning
        else -> theme.primary
    }
    // Text cue so the warning state does not rely on color.
    val alertText = when {
        storageStatus.quotaExceeded -> stringResource(R.string.comp_storage_full)
        storageStatus.warningThresholdReached -> stringResource(R.string.comp_storage_almost_full)
        else -> null
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {},
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = stringResource(
                    R.string.comp_storage_quota,
                    storageStatus.formattedVaultUsed,
                    storageStatus.formattedQuota
                ),
                color = theme.textSecondary,
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 8.dp)
            )
            Text(
                text = stringResource(R.string.comp_percent, percent),
                color = barColor,
                style = MaterialTheme.typography.labelSmall,
                fontFamily = monoFont,
                fontWeight = FontWeight.Bold
            )
        }

        // Progress track
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(CircleShape)
                .background(LocalGlass.current.well)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(storageStatus.usedPercentageOfQuota)
                    .height(6.dp)
                    .clip(CircleShape)
                    .background(Brush.horizontalGradient(listOf(barColor.copy(alpha = 0.7f), barColor)))
            )
        }

        if (alertText != null) {
            Text(
                text = alertText,
                color = barColor,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold
            )
        }
    }
}
