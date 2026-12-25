package com.example.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.example.R

/** Display (headings), body and mono (numbers, timers, codes) faces of the CamHub design language. */
@Immutable
data class AppFonts(val display: FontFamily, val body: FontFamily, val mono: FontFamily)

val LocalAppFonts = staticCompositionLocalOf {
    AppFonts(FontFamily.SansSerif, FontFamily.SansSerif, FontFamily.Monospace)
}

private val PlusJakartaSans = FontFamily(
    Font(R.font.plus_jakarta_sans_500, FontWeight.Medium),
    Font(R.font.plus_jakarta_sans_600, FontWeight.SemiBold),
    Font(R.font.plus_jakarta_sans_700, FontWeight.Bold),
    Font(R.font.plus_jakarta_sans_700, FontWeight.ExtraBold)
)

private val DmSans = FontFamily(
    Font(R.font.dm_sans_400, FontWeight.Normal),
    Font(R.font.dm_sans_500, FontWeight.Medium),
    Font(R.font.dm_sans_600, FontWeight.SemiBold),
    Font(R.font.dm_sans_700, FontWeight.Bold),
    Font(R.font.dm_sans_700, FontWeight.ExtraBold)
)

private val PlexSansArabic = FontFamily(
    Font(R.font.ibm_plex_sans_arabic_400, FontWeight.Light),
    Font(R.font.ibm_plex_sans_arabic_400, FontWeight.Normal),
    Font(R.font.ibm_plex_sans_arabic_500, FontWeight.Medium),
    Font(R.font.ibm_plex_sans_arabic_600, FontWeight.SemiBold),
    Font(R.font.ibm_plex_sans_arabic_700, FontWeight.Bold),
    Font(R.font.ibm_plex_sans_arabic_700, FontWeight.ExtraBold)
)

private val JetBrainsMono = FontFamily(
    Font(R.font.jetbrains_mono_400, FontWeight.Normal),
    Font(R.font.jetbrains_mono_500, FontWeight.Medium),
    Font(R.font.jetbrains_mono_700, FontWeight.SemiBold),
    Font(R.font.jetbrains_mono_700, FontWeight.Bold),
    Font(R.font.jetbrains_mono_700, FontWeight.ExtraBold)
)

/** Plus Jakarta Sans + DM Sans; IBM Plex Sans Arabic for both in Arabic. JetBrains Mono for numbers. */
@Composable
fun rememberAppFonts(arabic: Boolean): AppFonts = remember(arabic) {
    if (arabic) AppFonts(PlexSansArabic, PlexSansArabic, JetBrainsMono)
    else AppFonts(PlusJakartaSans, DmSans, JetBrainsMono)
}

/** JetBrains Mono: timers, counts, percentages, codes. */
val monoFont: FontFamily
    @Composable @ReadOnlyComposable get() = LocalAppFonts.current.mono

/** Plus Jakarta Sans (IBM Plex Sans Arabic in Arabic): headings. */
val displayFont: FontFamily
    @Composable @ReadOnlyComposable get() = LocalAppFonts.current.display

// Hierarchy: 24 (screen title) / 20 (dialog title) / 16 (card title, body) / 13-14 (supporting). Nothing below 12sp.
// Negative tracking on Latin display text only: letter spacing breaks Arabic cursive joining.
fun appTypography(fonts: AppFonts, arabic: Boolean): Typography {
    fun display(size: Int, line: Int, weight: FontWeight, track: Double) = TextStyle(
        fontFamily = fonts.display,
        fontWeight = weight,
        fontSize = size.sp,
        lineHeight = line.sp,
        letterSpacing = if (arabic) 0.sp else track.sp
    )
    fun body(size: Int, line: Int, weight: FontWeight = FontWeight.Normal) = TextStyle(
        fontFamily = fonts.body,
        fontWeight = weight,
        fontSize = size.sp,
        lineHeight = line.sp,
        letterSpacing = 0.sp
    )
    return Typography(
        displayLarge = display(52, 60, FontWeight.Bold, -1.0),
        displayMedium = display(42, 50, FontWeight.Bold, -0.8),
        displaySmall = display(34, 42, FontWeight.Bold, -0.6),
        headlineLarge = display(30, 38, FontWeight.Bold, -0.6),
        headlineMedium = display(26, 34, FontWeight.Bold, -0.5),
        headlineSmall = display(24, 32, FontWeight.Bold, -0.4),
        titleLarge = display(20, 28, FontWeight.Bold, -0.3),
        titleMedium = display(16, 24, FontWeight.SemiBold, -0.2),
        titleSmall = display(14, 20, FontWeight.SemiBold, -0.1),
        bodyLarge = body(16, 24),
        bodyMedium = body(14, 21),
        bodySmall = body(13, 19),
        labelLarge = body(14, 20, FontWeight.SemiBold),
        labelMedium = body(13, 18, FontWeight.Medium),
        labelSmall = body(12, 16, FontWeight.Medium)
    )
}

/** Letter spacing for short mono-caps labels and badges only; zero in right-to-left layouts. */
@Composable
@ReadOnlyComposable
fun trackedSpacing(value: TextUnit): TextUnit =
    if (LocalLayoutDirection.current == LayoutDirection.Rtl) 0.sp else value
