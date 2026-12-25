package com.example.ui.theme

import androidx.compose.ui.graphics.Color

// This file is the only place for palette hex values. Theme.kt maps them to semantic tokens.
// Palette follows the CamHub design language: night slate, glass panels, cyan / violet / mint / amber / coral.

// Night & glass (dark)
val ObsidianBg = Color(0xFF070B14) // Night
val ObsidianSurface = Color(0xFF0E1422) // Panel
val ObsidianSurfaceElevated = Color(0xFF1A2236) // PanelRaised
val ObsidianSurfaceHigh = Color(0xFF141B2B)
val ObsidianSurfaceLow = Color(0xFF0B111D)
val ObsidianSurfaceBright = Color(0xFF222B40)
val ObsidianBorder = Color(0xFF65728E) // control outlines, >= 3:1 against all dark surfaces

// Light surfaces
// Kept at the contrast-checked values: amber/muted text and control outlines need >= 4.5:1 / 3:1 on these.
val LightBg = Color(0xFFF8FAFC)
val LightSurface = Color(0xFFFFFFFF)
val LightSurfaceElevated = Color(0xFFF1F5F9)
val LightSurfaceLow = Color(0xFFF8FAFC)
val LightBorder = Color(0xFF7C8BA1) // control outlines, >= 3:1 against all light surfaces

// Accents (dark mode)
val CyanNeon = Color(0xFF4FD8EB)
val CyanAccent = Color(0xFF06B6D4)
val CyanGlow = Color(0x334FD8EB)
val EmeraldNeon = Color(0xFF5BE3A8) // Mint
val AmberNeon = Color(0xFFFFB74D)
val VioletNeon = Color(0xFF8B7CF6)
val CrimsonNeon = Color(0xFFFF6B6B) // Coral
val SlateNeon = Color(0xFF9AA6C2)

// Accents (light mode), all >= 4.5:1 on light surfaces
val CyanDeep = Color(0xFF006A7A)
val EmeraldDeep = Color(0xFF047857)
val AmberDeep = Color(0xFFB45309)
val VioletDeep = Color(0xFF5B4CC4)
val CrimsonDeep = Color(0xFFB91C1C)
val SlateDeep = Color(0xFF475569)

// Status. These static values are tuned for dark surfaces and for fills.
// For text/icons prefer MaterialTheme.semantic, or Color.themed().
val RedEmergency = Color(0xFFFF1744)
val RedGlow = Color(0x33FF1744)

val AmberStatus = AmberNeon
val GreenSuccess = EmeraldNeon

// Audio capture identity colors
val AudioViolet = Color(0xFFA855F7)
val AudioVioletStrong = Color(0xFF9333EA)
val AudioVioletDeep = Color(0xFF6B21A8)
val AudioVioletNight = Color(0xFF1E1035)

// Text (dark)
val TextPrimary = Color(0xFFE8ECF6) // Ink
val TextSecondary = Color(0xFF9AA6C2) // InkMuted
val TextMuted = Color(0xFF8A96B2)

// Text (light)
val TextPrimaryLight = Color(0xFF0F172B)
val TextSecondaryLight = Color(0xFF475569)
val TextMutedLight = Color(0xFF526078)

// Glass panels (translucent slate over the ambient backdrop)
val HudGlassBg = Color(0xAD0E1422)
val HudGlassBgStrong = Color(0xE00E1422)
val HudGlassBgLight = Color(0xB8FFFFFF)
val HudGlassBgLightStrong = Color(0xE6FFFFFF)
val HudBorderNeon = Color(0x664FD8EB)
val HudBorderAlert = Color(0x66FF1744)

// Ambient backdrop gradient stops
val AmbientDark1 = Color(0xFF0A0F1C)
val AmbientDark2 = Color(0xFF070B14)
val AmbientDark3 = Color(0xFF0E0C1F)
val AmbientLight1 = Color(0xFFE6F3FF)
val AmbientLight2 = Color(0xFFF1F5F9)
val AmbientLight3 = Color(0xFFEFF0FB)
