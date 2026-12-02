package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.camera.LensInfo
import com.example.ui.theme.LocalCustomTheme

@Composable
fun LensSelector(
    availableLenses: List<LensInfo>,
    selectedLens: LensInfo?,
    onLensSelected: (LensInfo) -> Unit,
    modifier: Modifier = Modifier
) {
    val theme = LocalCustomTheme.current

    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        availableLenses.forEach { lens ->
            val isSelected = lens.id == selectedLens?.id
            val borderColor = if (isSelected) theme.primary else theme.border
            val bgColor = if (isSelected) theme.primary.copy(alpha = 0.2f) else theme.surfaceElevated

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(bgColor)
                    .border(1.dp, borderColor, RoundedCornerShape(8.dp))
                    .clickable { onLensSelected(lens) }
                    .padding(horizontal = 10.dp, vertical = 6.dp)
                    .testTag("lens_option_${lens.id}"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = lens.lensType.shortLabel,
                    color = if (isSelected) theme.primary else theme.textMuted,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                )
            }
        }
    }
}
