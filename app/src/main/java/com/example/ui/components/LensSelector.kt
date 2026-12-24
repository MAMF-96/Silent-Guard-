package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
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
        modifier = modifier.selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        availableLenses.forEach { lens ->
            val isSelected = lens.id == selectedLens?.id
            val borderColor = if (isSelected) theme.primary else theme.border
            val bgColor = if (isSelected) theme.primary.copy(alpha = 0.2f) else theme.surfaceElevated
            val lensName = lens.lensType.displayName

            Box(
                modifier = Modifier
                    .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(bgColor)
                    .border(if (isSelected) 2.dp else 1.dp, borderColor, RoundedCornerShape(8.dp))
                    .selectable(
                        selected = isSelected,
                        role = Role.RadioButton,
                        onClick = { onLensSelected(lens) }
                    )
                    .semantics { contentDescription = lensName }
                    .padding(horizontal = 10.dp, vertical = 6.dp)
                    .testTag("lens_option_${lens.id}"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = lens.lensType.shortLabel,
                    color = if (isSelected) theme.primary else theme.textSecondary,
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    modifier = Modifier.clearAndSetSemantics {}
                )
            }
        }
    }
}
