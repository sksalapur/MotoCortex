package com.motocortex.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

private val MotoCortexTypography = Typography(
    displayLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Black,
        fontSize = 57.sp,
        lineHeight = 62.sp,
        letterSpacing = (-0.5).sp,
        fontFeatureSettings = "tnum"
    ),
    headlineLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 28.sp,
        lineHeight = 34.sp
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 26.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 1.1.sp
    )
)

@Composable
fun MotoCortexTheme(
    palette: HudPalette = HudPalette.OLED_CYAN,
    liquidGlassEnv: LiquidGlassEnv = LiquidGlassEnv(),
    content: @Composable () -> Unit
) {
    val tokens = paletteColorsFor(palette)
    val colorScheme = if (tokens.isDaylight) {
        lightColorScheme(
            primary = tokens.accent,
            onPrimary = tokens.canvas,
            secondary = tokens.secondary,
            onSecondary = tokens.canvas,
            tertiary = tokens.warn,
            background = tokens.canvas,
            onBackground = tokens.ink,
            surface = tokens.surface,
            onSurface = tokens.ink,
            surfaceVariant = tokens.surfaceVariant,
            onSurfaceVariant = tokens.subInk,
            error = tokens.danger,
            onError = tokens.surface
        )
    } else {
        darkColorScheme(
            primary = tokens.accent,
            onPrimary = tokens.canvas,
            secondary = tokens.secondary,
            onSecondary = tokens.canvas,
            tertiary = tokens.warn,
            background = tokens.canvas,
            onBackground = tokens.ink,
            surface = tokens.surface,
            onSurface = tokens.ink,
            surfaceVariant = tokens.surfaceVariant,
            onSurfaceVariant = tokens.subInk,
            error = tokens.danger,
            onError = tokens.ink
        )
    }

    CompositionLocalProvider(
        LocalCockpitColors provides tokens,
        LocalLiquidGlassEnv provides liquidGlassEnv
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = MotoCortexTypography,
            content = content
        )
    }
}
