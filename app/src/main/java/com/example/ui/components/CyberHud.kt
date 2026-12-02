package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.LocalCustomTheme
import com.example.ui.theme.LocalAppDimensions
import com.example.ui.theme.RedEmergency

@Composable
fun CyberCard(
    modifier: Modifier = Modifier,
    borderColor: Color? = null,
    isAlert: Boolean = false,
    content: @Composable BoxScope.() -> Unit
) {
    val theme = LocalCustomTheme.current
    val dims = LocalAppDimensions.current
    val effectiveBorder = when {
        isAlert -> RedEmergency.copy(alpha = 0.6f)
        borderColor != null -> borderColor
        else -> theme.border
    }
    val effectiveBg = theme.glassBg

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(dims.cornerRadiusMedium))
            .background(effectiveBg)
            .border(1.dp, effectiveBorder, RoundedCornerShape(dims.cornerRadiusMedium))
            .padding(dims.paddingMedium),
        content = content
    )
}

@Composable
fun TechBadge(
    text: String,
    modifier: Modifier = Modifier,
    accentColor: Color? = null,
    backgroundColor: Color? = null,
    hasDot: Boolean = true
) {
    val theme = LocalCustomTheme.current
    val dims = LocalAppDimensions.current
    val effectiveAccent = accentColor ?: theme.primary
    val effectiveBg = backgroundColor ?: effectiveAccent.copy(alpha = 0.12f)

    Row(
        modifier = modifier
            .clip(RoundedCornerShape(dims.cornerRadiusSmall))
            .background(effectiveBg)
            .border(0.5.dp, effectiveAccent.copy(alpha = 0.4f), RoundedCornerShape(dims.cornerRadiusSmall))
            .padding(horizontal = dims.paddingSmall, vertical = dims.paddingSmall / 2),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (hasDot) {
            Box(
                modifier = Modifier
                    .size(dims.iconSizeSmall)
                    .clip(CircleShape)
                    .background(effectiveAccent)
                    .padding(end = dims.paddingSmall / 4)
            )
            Box(modifier = Modifier.size(dims.iconSizeSmall))
        }
        Text(
            text = text,
            color = effectiveAccent,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            letterSpacing = 0.8.sp
        )
    }
}
