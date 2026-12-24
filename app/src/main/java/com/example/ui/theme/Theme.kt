package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.data.datastore.AppAccentTheme
import com.example.data.datastore.AppThemeMode

data class AppDimensions(
    val paddingSmall: Dp,
    val paddingMedium: Dp,
    val paddingLarge: Dp,
    val cornerRadiusSmall: Dp,
    val cornerRadiusMedium: Dp,
    val cornerRadiusLarge: Dp,
    val iconSizeSmall: Dp,
    val iconSizeMedium: Dp,
    val buttonHeight: Dp
)

val LocalAppDimensions = staticCompositionLocalOf {
    AppDimensions(
        paddingSmall = 8.dp,
        paddingMedium = 16.dp,
        paddingLarge = 24.dp,
        cornerRadiusSmall = 8.dp,
        cornerRadiusMedium = 12.dp,
        cornerRadiusLarge = 16.dp,
        iconSizeSmall = 16.dp,
        iconSizeMedium = 24.dp,
        buttonHeight = 48.dp
    )
}

data class CustomThemeColors(
    val isDark: Boolean,
    val primary: Color,
    val primaryGlow: Color,
    val background: Color,
    val surface: Color,
    val surfaceElevated: Color,
    val border: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val glassBg: Color
)

/** Status and on-color tokens, with separate dark and light values. Read via MaterialTheme.semantic. */
data class SemanticColors(
    val success: Color,
    val onSuccess: Color,
    val warning: Color,
    val onWarning: Color,
    val danger: Color,
    val onDanger: Color,
    val onAccent: Color,
    val audio: Color
)

/** Black-ish or white, whichever contrasts more with [background] (WCAG relative luminance). */
fun onColorFor(background: Color): Color {
    val l = background.luminance()
    val withWhite = 1.05f / (l + 0.05f)
    val withDark = (l + 0.05f) / (ObsidianBg.luminance() + 0.05f)
    return if (withWhite >= withDark) Color.White else ObsidianBg
}

private fun semanticColors(accent: Color, isDark: Boolean): SemanticColors {
    val success = if (isDark) EmeraldNeon else EmeraldDeep
    val warning = if (isDark) AmberNeon else AmberDeep
    val danger = if (isDark) CrimsonNeon else CrimsonDeep
    return SemanticColors(
        success = success,
        onSuccess = onColorFor(success),
        warning = warning,
        onWarning = onColorFor(warning),
        danger = danger,
        onDanger = onColorFor(danger),
        onAccent = onColorFor(accent),
        audio = if (isDark) VioletNeon else VioletDeep
    )
}

private fun themeColors(accent: Color, glow: Color, isDark: Boolean): CustomThemeColors =
    if (isDark) {
        CustomThemeColors(
            isDark = true,
            primary = accent,
            primaryGlow = glow,
            background = ObsidianBg,
            surface = ObsidianSurface,
            surfaceElevated = ObsidianSurfaceElevated,
            border = ObsidianBorder,
            textPrimary = TextPrimary,
            textSecondary = TextSecondary,
            textMuted = TextMuted,
            glassBg = HudGlassBg
        )
    } else {
        CustomThemeColors(
            isDark = false,
            primary = accent,
            primaryGlow = glow,
            background = LightBg,
            surface = LightSurface,
            surfaceElevated = LightSurfaceElevated,
            border = LightBorder,
            textPrimary = TextPrimaryLight,
            textSecondary = TextSecondaryLight,
            textMuted = TextMutedLight,
            glassBg = HudGlassBgLight
        )
    }

val LocalCustomTheme = staticCompositionLocalOf { themeColors(CyanNeon, CyanGlow, isDark = true) }

val LocalSemanticColors = staticCompositionLocalOf { semanticColors(CyanNeon, isDark = true) }

val MaterialTheme.semantic: SemanticColors
    @Composable
    @ReadOnlyComposable
    get() = LocalSemanticColors.current

/** Maps the static dark-tuned status constants to the variant for the current theme. */
@Composable
@ReadOnlyComposable
fun Color.themed(): Color {
    val semantic = LocalSemanticColors.current
    return when (this) {
        RedEmergency -> semantic.danger
        AmberStatus -> semantic.warning
        GreenSuccess -> semantic.success
        else -> this
    }
}

fun getAccentColors(accent: AppAccentTheme, isDark: Boolean): Pair<Color, Color> {
    val color = when (accent) {
        AppAccentTheme.CYAN -> if (isDark) CyanNeon else CyanDeep
        AppAccentTheme.EMERALD -> if (isDark) EmeraldNeon else EmeraldDeep
        AppAccentTheme.AMBER -> if (isDark) AmberNeon else AmberDeep
        AppAccentTheme.VIOLET -> if (isDark) VioletNeon else VioletDeep
        AppAccentTheme.CRIMSON -> if (isDark) CrimsonNeon else CrimsonDeep
        AppAccentTheme.SLATE -> if (isDark) SlateNeon else SlateDeep
    }
    return color to color.copy(alpha = 0.2f)
}

fun createColorScheme(accentColor: Color, isDark: Boolean): ColorScheme {
    val colors = themeColors(accentColor, accentColor.copy(alpha = 0.2f), isDark)
    val semantic = semanticColors(accentColor, isDark)
    val base = if (isDark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = accentColor,
        onPrimary = semantic.onAccent,
        primaryContainer = accentColor.copy(alpha = if (isDark) 0.2f else 0.12f),
        onPrimaryContainer = accentColor,
        secondary = accentColor,
        onSecondary = semantic.onAccent,
        tertiary = semantic.danger,
        onTertiary = semantic.onDanger,
        error = semantic.danger,
        onError = semantic.onDanger,
        background = colors.background,
        onBackground = colors.textPrimary,
        surface = colors.surface,
        onSurface = colors.textPrimary,
        surfaceVariant = colors.surfaceElevated,
        onSurfaceVariant = colors.textSecondary,
        outline = colors.border
    )
}

fun getAppDimensions(screenWidth: Int): AppDimensions {
    // Never scale below 1.0: shrinking pushed touch targets under 48dp on narrow screens.
    val scale = (screenWidth / 360f).coerceIn(1f, 1.5f)
    return AppDimensions(
        paddingSmall = (8 * scale).dp,
        paddingMedium = (16 * scale).dp,
        paddingLarge = (24 * scale).dp,
        cornerRadiusSmall = (8 * scale).dp,
        cornerRadiusMedium = (12 * scale).dp,
        cornerRadiusLarge = (16 * scale).dp,
        iconSizeSmall = (16 * scale).dp,
        iconSizeMedium = (24 * scale).dp,
        buttonHeight = (48 * scale).dp
    )
}

@Composable
fun MyApplicationTheme(
    themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    accentTheme: AppAccentTheme = AppAccentTheme.CYAN,
    content: @Composable () -> Unit
) {
    val isSystemDark = isSystemInDarkTheme()
    val configuration = androidx.compose.ui.platform.LocalConfiguration.current
    val dimensions = remember(configuration.screenWidthDp) { getAppDimensions(configuration.screenWidthDp) }
    val isDark = when (themeMode) {
        AppThemeMode.SYSTEM -> isSystemDark
        AppThemeMode.DARK -> true
        AppThemeMode.LIGHT -> false
    }

    val (accentColor, accentGlow) = getAccentColors(accentTheme, isDark)
    val colorScheme = createColorScheme(accentColor, isDark)

    CompositionLocalProvider(
        LocalCustomTheme provides themeColors(accentColor, accentGlow, isDark),
        LocalSemanticColors provides semanticColors(accentColor, isDark),
        LocalAppDimensions provides dimensions
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            content = content
        )
    }
}
