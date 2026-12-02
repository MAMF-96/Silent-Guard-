package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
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

val LocalCustomTheme = staticCompositionLocalOf {
    CustomThemeColors(
        isDark = true,
        primary = CyanNeon,
        primaryGlow = CyanGlow,
        background = ObsidianBg,
        surface = ObsidianSurface,
        surfaceElevated = ObsidianSurfaceElevated,
        border = ObsidianBorder,
        textPrimary = TextPrimary,
        textSecondary = TextSecondary,
        textMuted = TextMuted,
        glassBg = HudGlassBg
    )
}

fun getAccentColors(accent: AppAccentTheme, isDark: Boolean): Pair<Color, Color> {
    return when (accent) {
        AppAccentTheme.CYAN -> Pair(
            if (isDark) Color(0xFF00E5FF) else Color(0xFF0891B2),
            if (isDark) Color(0x3300E5FF) else Color(0x330891B2)
        )
        AppAccentTheme.EMERALD -> Pair(
            if (isDark) Color(0xFF10B981) else Color(0xFF059669),
            if (isDark) Color(0x3310B981) else Color(0x33059669)
        )
        AppAccentTheme.AMBER -> Pair(
            if (isDark) Color(0xFFF59E0B) else Color(0xFFD97706),
            if (isDark) Color(0x33F59E0B) else Color(0x33D97706)
        )
        AppAccentTheme.VIOLET -> Pair(
            if (isDark) Color(0xFFA855F7) else Color(0xFF7C3AED),
            if (isDark) Color(0x33A855F7) else Color(0x337C3AED)
        )
        AppAccentTheme.CRIMSON -> Pair(
            if (isDark) Color(0xFFFF1744) else Color(0xFFDC2626),
            if (isDark) Color(0x33FF1744) else Color(0x33DC2626)
        )
        AppAccentTheme.SLATE -> Pair(
            if (isDark) Color(0xFF94A3B8) else Color(0xFF475569),
            if (isDark) Color(0x3394A3B8) else Color(0x33475569)
        )
    }
}

fun createColorScheme(accentColor: Color, isDark: Boolean): ColorScheme {
    return if (isDark) {
        darkColorScheme(
            primary = accentColor,
            onPrimary = ObsidianBg,
            primaryContainer = accentColor.copy(alpha = 0.2f),
            onPrimaryContainer = accentColor,
            secondary = accentColor,
            onSecondary = ObsidianBg,
            tertiary = RedEmergency,
            onTertiary = Color.White,
            background = ObsidianBg,
            onBackground = TextPrimary,
            surface = ObsidianSurface,
            onSurface = TextPrimary,
            surfaceVariant = ObsidianSurfaceElevated,
            onSurfaceVariant = TextSecondary,
            outline = ObsidianBorder
        )
    } else {
        lightColorScheme(
            primary = accentColor,
            onPrimary = Color.White,
            primaryContainer = accentColor.copy(alpha = 0.15f),
            onPrimaryContainer = accentColor,
            secondary = accentColor,
            onSecondary = Color.White,
            tertiary = RedEmergency,
            onTertiary = Color.White,
            background = Color(0xFFF8FAFC),
            onBackground = Color(0xFF0F172A),
            surface = Color(0xFFFFFFFF),
            onSurface = Color(0xFF0F172A),
            surfaceVariant = Color(0xFFF1F5F9),
            onSurfaceVariant = Color(0xFF475569),
            outline = Color(0xFFCBD5E1)
        )
    }
}

fun getAppDimensions(screenWidth: Int): AppDimensions {
    val scale = (screenWidth / 360f).coerceIn(0.8f, 1.5f)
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

    val customColors = if (isDark) {
        CustomThemeColors(
            isDark = true,
            primary = accentColor,
            primaryGlow = accentGlow,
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
            primary = accentColor,
            primaryGlow = accentGlow,
            background = Color(0xFFF8FAFC),
            surface = Color(0xFFFFFFFF),
            surfaceElevated = Color(0xFFF1F5F9),
            border = Color(0xFFCBD5E1),
            textPrimary = Color(0xFF0F172A),
            textSecondary = Color(0xFF475569),
            textMuted = Color(0xFF64748B),
            glassBg = Color(0xE6FFFFFF)
        )
    }

    CompositionLocalProvider(
        LocalCustomTheme provides customColors,
        LocalAppDimensions provides dimensions
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            content = content
        )
    }
}
