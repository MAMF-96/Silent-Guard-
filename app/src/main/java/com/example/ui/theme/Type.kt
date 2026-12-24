package com.example.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp

private fun style(size: Int, line: Int, weight: FontWeight = FontWeight.Normal) =
    TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = weight,
        fontSize = size.sp,
        lineHeight = line.sp,
        // Zero tracking everywhere: letter spacing breaks Arabic cursive joining.
        letterSpacing = 0.sp
    )

// Hierarchy: 22 (screen title) / 16 (section, body) / 13 (supporting). Nothing below 12sp.
val Typography =
    Typography(
        displayLarge = style(57, 64),
        displayMedium = style(45, 52),
        displaySmall = style(36, 44),
        headlineLarge = style(32, 40, FontWeight.Bold),
        headlineMedium = style(28, 36, FontWeight.Bold),
        headlineSmall = style(24, 32, FontWeight.Bold),
        titleLarge = style(22, 30, FontWeight.Bold),
        titleMedium = style(16, 24, FontWeight.SemiBold),
        titleSmall = style(13, 20, FontWeight.SemiBold),
        bodyLarge = style(16, 24),
        bodyMedium = style(14, 21),
        bodySmall = style(13, 19),
        labelLarge = style(14, 20, FontWeight.Medium),
        labelMedium = style(13, 18, FontWeight.Medium),
        labelSmall = style(12, 16, FontWeight.Medium)
    )

/** Letter spacing for short mono-caps labels and badges only; zero in right-to-left layouts. */
@Composable
@ReadOnlyComposable
fun trackedSpacing(value: TextUnit): TextUnit =
    if (LocalLayoutDirection.current == LayoutDirection.Rtl) 0.sp else value
