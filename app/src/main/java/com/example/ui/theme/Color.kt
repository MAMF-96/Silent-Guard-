package com.example.ui.theme

import androidx.compose.ui.graphics.Color

// This file is the only place for palette hex values. Theme.kt maps them to semantic tokens.

// Obsidian & Cyber Palette (dark)
val ObsidianBg = Color(0xFF0A0E17)
val ObsidianSurface = Color(0xFF111827)
val ObsidianSurfaceElevated = Color(0xFF1E293B)
val ObsidianBorder = Color(0xFF64748B) // >= 3:1 against all dark surfaces

// Light surfaces
val LightBg = Color(0xFFF8FAFC)
val LightSurface = Color(0xFFFFFFFF)
val LightSurfaceElevated = Color(0xFFF1F5F9)
val LightBorder = Color(0xFF7C8BA1) // >= 3:1 against all light surfaces

// Accents (dark mode)
val CyanNeon = Color(0xFF00E5FF)
val CyanAccent = Color(0xFF06B6D4)
val CyanGlow = Color(0x3300E5FF)
val EmeraldNeon = Color(0xFF10B981)
val AmberNeon = Color(0xFFF59E0B)
val VioletNeon = Color(0xFFC084FC)
val CrimsonNeon = Color(0xFFFF5A72)
val SlateNeon = Color(0xFF94A3B8)

// Accents (light mode), all >= 4.5:1 on light surfaces
val CyanDeep = Color(0xFF0E7490)
val EmeraldDeep = Color(0xFF047857)
val AmberDeep = Color(0xFFB45309)
val VioletDeep = Color(0xFF7C3AED)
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
val TextPrimary = Color(0xFFF8FAFC)
val TextSecondary = Color(0xFF94A3B8)
val TextMuted = Color(0xFF8394AB)

// Text (light)
val TextPrimaryLight = Color(0xFF0F172A)
val TextSecondaryLight = Color(0xFF475569)
val TextMutedLight = Color(0xFF5B6B82)

// HUD gradients and glass
val HudGlassBg = Color(0xCC111827)
val HudGlassBgLight = Color(0xE6FFFFFF)
val HudBorderNeon = Color(0x6600E5FF)
val HudBorderAlert = Color(0x66FF1744)
