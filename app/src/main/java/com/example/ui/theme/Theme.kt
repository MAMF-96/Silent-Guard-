package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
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

/**
 * CamHub-style glass treatment: translucent slate panels with a hairline border, sitting on an ambient
 * gradient backdrop. Hairlines are decorative only; interactive controls keep [CustomThemeColors.border].
 */
@Immutable
data class GlassStyle(
    val fill: Color,
    val fillStrong: Color,
    val border: Color,
    val borderStrong: Color,
    /** Hairline used for dividers inside cards. */
    val divider: Color,
    /** Segmented-control / input wells. */
    val well: Color,
    /** Selected segment inside a well. */
    val wellSelected: Color,
    val background: Brush,
    /** Colours of the two faint radial glows drawn over [background]. */
    val glowPrimary: Color,
    val glowSecondary: Color
)

fun glassStyle(isDark: Boolean): GlassStyle = if (isDark) {
    GlassStyle(
        fill = HudGlassBg,
        fillStrong = HudGlassBgStrong,
        border = Color.White.copy(alpha = 0.10f),
        borderStrong = Color.White.copy(alpha = 0.14f),
        divider = Color.White.copy(alpha = 0.08f),
        well = Color.White.copy(alpha = 0.06f),
        wellSelected = ObsidianSurfaceElevated,
        background = Brush.linearGradient(listOf(AmbientDark1, AmbientDark2, AmbientDark3)),
        glowPrimary = VioletNeon.copy(alpha = 0.10f),
        glowSecondary = CyanNeon.copy(alpha = 0.06f)
    )
} else {
    GlassStyle(
        fill = HudGlassBgLight,
        fillStrong = HudGlassBgLightStrong,
        border = Color(0x14111827),
        borderStrong = Color(0x1F111827),
        divider = Color(0x1A111827),
        well = Color(0xCCF1F5F9),
        wellSelected = Color.White,
        background = Brush.linearGradient(listOf(AmbientLight1, AmbientLight2, AmbientLight3)),
        glowPrimary = VioletDeep.copy(alpha = 0.06f),
        glowSecondary = CyanDeep.copy(alpha = 0.05f)
    )
}

val LocalGlass = staticCompositionLocalOf { glassStyle(isDark = true) }

/** rounded-lg (8) · rounded-xl (12) · rounded-2xl (16) · sheets (24). */
val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(24.dp)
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

/** Glass panel tokens for the current theme. */
val MaterialTheme.glass: GlassStyle
    @Composable
    @ReadOnlyComposable
    get() = LocalGlass.current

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
    val base = if (isDark) {
        darkColorScheme(
            surfaceContainerLowest = ObsidianBg,
            surfaceContainerLow = ObsidianSurfaceLow,
            surfaceContainer = ObsidianSurface,
            surfaceContainerHigh = ObsidianSurfaceHigh,
            surfaceContainerHighest = ObsidianSurfaceElevated,
            surfaceBright = ObsidianSurfaceBright,
            surfaceDim = ObsidianBg,
            inverseSurface = TextPrimary,
            inverseOnSurface = ObsidianBg,
            outlineVariant = Color(0xFF2A3348),
            secondaryContainer = Color(0xFF232C3F),
            onSecondaryContainer = TextPrimary,
            errorContainer = Color(0xFF3D1E26),
            onErrorContainer = CrimsonNeon,
            scrim = Color(0x99000000)
        )
    } else {
        lightColorScheme(
            surfaceContainerLowest = LightSurface,
            surfaceContainerLow = LightSurfaceLow,
            surfaceContainer = LightSurfaceLow,
            surfaceContainerHigh = LightBg,
            surfaceContainerHighest = LightSurfaceElevated,
            surfaceBright = LightSurface,
            surfaceDim = LightSurfaceElevated,
            inverseSurface = TextPrimaryLight,
            inverseOnSurface = LightBg,
            outlineVariant = Color(0xFFCBD5E1),
            secondaryContainer = LightSurfaceElevated,
            onSecondaryContainer = TextPrimaryLight,
            errorContainer = Color(0xFFFDE2E2),
            onErrorContainer = CrimsonDeep
        )
    }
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
        surfaceTint = Color.Transparent,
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
    val locales = configuration.locales
    val arabic = locales.size() > 0 && locales.get(0).language == "ar"
    val fonts = rememberAppFonts(arabic)
    val typography = remember(fonts, arabic) { appTypography(fonts, arabic) }

    val (accentColor, accentGlow) = getAccentColors(accentTheme, isDark)
    val colorScheme = createColorScheme(accentColor, isDark)

    // Status/navigation bar icons follow the app theme, not the system one: with the app in
    // light mode on a dark-mode phone, white icons would sit on the white background.
    val view = androidx.compose.ui.platform.LocalView.current
    if (!view.isInEditMode) {
        androidx.compose.runtime.SideEffect {
            var ctx: android.content.Context? = view.context
            while (ctx is android.content.ContextWrapper && ctx !is android.app.Activity) {
                ctx = ctx.baseContext
            }
            val window = (ctx as? android.app.Activity)?.window
            if (window != null) {
                androidx.core.view.WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = !isDark
                    isAppearanceLightNavigationBars = !isDark
                }
            }
        }
    }

    CompositionLocalProvider(
        LocalCustomTheme provides themeColors(accentColor, accentGlow, isDark),
        LocalSemanticColors provides semanticColors(accentColor, isDark),
        LocalAppDimensions provides dimensions,
        LocalGlass provides glassStyle(isDark),
        LocalAppFonts provides fonts
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = typography,
            shapes = AppShapes,
            content = content
        )
    }
}
