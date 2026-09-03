package com.motocortex.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * MotoCortex color palette.
 *
 * Designed for high-contrast dark riding mode — maximum legibility
 * on a phone mount under sunlight, minimum OLED burn-in.
 */

// Backgrounds
val DarkBackground = Color(0xFF0A0A0A)
val SurfaceDark = Color(0xFF1A1A1A)
val SurfaceVariantDark = Color(0xFF2A2A2A)

// Primary accent — electric cyan for key metrics
val PrimaryCyan = Color(0xFF00E5FF)
val PrimaryCyanDim = Color(0xFF007A8A)

// Status colors
val StatusGreen = Color(0xFF00E676)     // Live / Healthy
val StatusAmber = Color(0xFFFFAB00)     // Warning / Stale
val StatusRed = Color(0xFFFF1744)       // Critical / Error

// RPM gauge color zones (from Prompt 4 spec)
val RpmCold = Color(0xFF4FC3F7)         // Cool blue — cold/idle (<2000)
val RpmOptimal = Color(0xFF66BB6A)      // Green — optimal (2000–6000)
val RpmHigh = Color(0xFFFFA726)         // Amber — high (6000–8000)
val RpmRedline = Color(0xFFEF5350)      // Red — near redline (>8000)

// Coolant temp color zones
val CoolantCold = Color(0xFF4FC3F7)     // Blue — cold (<60°C)
val CoolantNormal = Color(0xFF66BB6A)   // Green — normal (60–100°C)
val CoolantHot = Color(0xFFEF5350)      // Red — overheating (>100°C)

// Text
val TextPrimary = Color(0xFFFFFFFF)
val TextSecondary = Color(0xFFB0B0B0)
val TextDim = Color(0xFF666666)
