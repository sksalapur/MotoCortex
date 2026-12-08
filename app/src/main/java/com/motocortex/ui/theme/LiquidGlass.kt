/*
 * Hardware liquid glass integration built on Kyant0/backdrop v2.0.0 (Apache License 2.0)
 * and Kushagra Singh's BitChord mobile optimizations (vibrancy, 0.33x / 0.25x downscaled
 * backdrop recording, frosted fallback, and directional SDF highlight rims).
 */
package com.motocortex.ui.theme

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.motocortex.ui.theme.backdrop.Backdrop
import com.motocortex.ui.theme.backdrop.backdropHighlight
import com.motocortex.ui.theme.backdrop.backdrops.LayerBackdrop
import com.motocortex.ui.theme.backdrop.backdrops.emptyBackdrop
import com.motocortex.ui.theme.backdrop.drawBackdrop
import com.motocortex.ui.theme.backdrop.effects.blur
import com.motocortex.ui.theme.backdrop.effects.colorControls
import com.motocortex.ui.theme.backdrop.effects.lens
import com.motocortex.ui.theme.backdrop.highlight.Highlight
import com.motocortex.ui.theme.backdrop.highlight.HighlightStyle
import com.motocortex.ui.theme.backdrop.isRenderEffectSupported
import com.motocortex.ui.theme.backdrop.isRuntimeShaderSupported
import com.motocortex.ui.theme.backdrop.shadow.Shadow

enum class LiquidGlassMode(val id: String, val displayName: String) {
    FULL("full", "Full"),
    LITE("lite", "Lite"),
    OFF("off", "Off");

    companion object {
        fun fromId(id: String?): LiquidGlassMode? = entries.firstOrNull {
            it.id.equals(id?.trim(), ignoreCase = true) ||
                it.name.equals(id?.trim(), ignoreCase = true)
        }
    }
}

@Immutable
data class CockpitTilt(
    val rollDeg: Float = 0f,
    val pitchDeg: Float = 0f
)

@Immutable
data class LiquidGlassEnv(
    val configuredMode: LiquidGlassMode = LiquidGlassMode.FULL,
    val rideModeSimplified: Boolean = false,
    val effectiveMode: LiquidGlassMode = LiquidGlassMode.FULL,
    val tiltProvider: () -> CockpitTilt = { CockpitTilt() }
)

val LocalLiquidGlassEnv = staticCompositionLocalOf { LiquidGlassEnv() }
val LocalCockpitTilt = compositionLocalOf { CockpitTilt() }

/**
 * The root scene [Backdrop] (app content painted on an opaque canvas floor) sampled
 * by floating overlays outside that layer (floating dock, top/bottom overlays).
 */
val LocalAppBackdrop = staticCompositionLocalOf<Backdrop> { emptyBackdrop() }

/**
 * Optional export target populated by a [liquidGlassBackdrop] surface (e.g. the floating dock)
 * so an upper optical element ([GlassSelectionPill]) can refract both page + bar in one pass.
 */
internal val LocalGlassExport = compositionLocalOf<LayerBackdrop?> { null }

/**
 * Clearance reserved at the bottom of the non-scrolling HUD screen so tactical controls
 * remain clear of the floating liquid glass bottom dock.
 */
val LocalBottomDockClearance = compositionLocalOf { 0.dp }

/**
 * BitChord/Kyant0 optical backdrop pipeline constants.
 */
private const val VIBRANCY = 1f
private const val BLUR_RADIUS_DP = 8f
private const val LENS_HEIGHT = 0.5f
private const val LENS_AMOUNT = 0.5f
private const val LENS_MAX_DP = 48f
private const val SURFACE_OPACITY = 0.42f
private const val GLASS_RESOLUTION_SCALE = 0.33f
private const val FROST_BLUR_RADIUS_DP = 16f
private const val FROST_RESOLUTION_SCALE = 0.25f
internal val GLASS_EDGE_WIDTH = 0.5.dp
internal val GLASS_EDGE_COLOR_DARK = Color.White.copy(alpha = 0.12f)
internal val GLASS_EDGE_COLOR_LIGHT = Color.White.copy(alpha = 0.45f)

/**
 * Resolves whether RenderEffect backdrop sampling is supported by the OS (API 31+).
 */
fun isGlassSupported(sdkInt: Int = Build.VERSION.SDK_INT): Boolean =
    sdkInt >= Build.VERSION_CODES.S

/**
 * Resolves whether AGSL RuntimeShader lens refraction & dispersion is supported (API 33+).
 */
fun isLensSupported(sdkInt: Int = Build.VERSION.SDK_INT): Boolean =
    sdkInt >= Build.VERSION_CODES.TIRAMISU

/**
 * Resolves the effective rendering tier taking into account Android API level and highway RIDE mode.
 * API < 33 cannot run the AGSL RuntimeShader lens and downgrades gracefully from FULL -> LITE.
 */
fun resolveEffectiveGlassMode(
    configured: LiquidGlassMode,
    rideModeEnabled: Boolean,
    speedKmh: Double?,
    sdkInt: Int = Build.VERSION.SDK_INT
): LiquidGlassMode {
    if (configured == LiquidGlassMode.OFF) return LiquidGlassMode.OFF
    if (rideModeEnabled && (speedKmh ?: 0.0) > 30.0 && configured == LiquidGlassMode.FULL) {
        return LiquidGlassMode.LITE
    }
    if (sdkInt < Build.VERSION_CODES.TIRAMISU && configured == LiquidGlassMode.FULL) {
        return LiquidGlassMode.LITE
    }
    return configured
}

/**
 * True BitChord/Kyant0 hardware liquid-glass modifier sampling a recorded [Backdrop] (by default
 * [LocalAppBackdrop]):
 * - `FULL` (API 33+): `1.5x` vibrancy + `8.dp` blur + 7-tap spectral `lens()` @ `0.33x` scale,
 *   tilt-responsive directional AGSL [Highlight] rim, soft contact [Shadow], and smoked tint.
 * - `LITE` (manual, RIDE Mode > 30 km/h, or API 31-32): `1.5x` vibrancy + `16.dp` frost blur
 *   @ `0.25x` scale with zero shader allocation.
 * - `OFF` or API 26-30: clean translucent/opaque surface + crisp hairline rim.
 */
fun Modifier.liquidGlassBackdrop(
    shape: CornerBasedShape,
    backdrop: Backdrop? = null,
    tintColor: Color? = null,
    surfaceAlpha: Float? = null,
    borderColor: Color? = null,
    modeOverride: LiquidGlassMode? = null,
    refractionEnabled: Boolean = true,
    includeShadow: Boolean = true
): Modifier = composed {
    val colors = LocalCockpitColors.current
    val env = LocalLiquidGlassEnv.current
    val activeTilt = LocalCockpitTilt.current
    val effectiveMode = modeOverride ?: env.effectiveMode
    val resolvedBackdrop = backdrop ?: LocalAppBackdrop.current
    val exportedBackdrop = LocalGlassExport.current

    if (effectiveMode == LiquidGlassMode.OFF) {
        val edgeColor = borderColor ?: colors.hairlineBorder
        return@composed this
            .clip(shape)
            .background(colors.surface, shape)
            .border(0.75.dp, edgeColor, shape)
    }

    val themeTint = if (colors.isDaylight) Color(0xFFFAFAFA) else Color(0xFF121212)
    val tintedSurfaceBase = if (tintColor != null) {
        lerp(themeTint, tintColor, if (colors.isDaylight) 0.14f else 0.22f)
    } else {
        lerp(themeTint, colors.surface, 0.20f)
    }
    val resolvedAlpha = surfaceAlpha ?: if (colors.isDaylight) 0.50f else SURFACE_OPACITY
    val surfaceTintColor = tintedSurfaceBase.copy(alpha = resolvedAlpha)
    val edgeColor = borderColor ?: if (colors.isDaylight) GLASS_EDGE_COLOR_LIGHT else GLASS_EDGE_COLOR_DARK

    if (!isRenderEffectSupported()) {
        return@composed this
            .clip(shape)
            .background(
                color = tintedSurfaceBase.copy(alpha = (resolvedAlpha + 0.34f).coerceAtMost(0.94f)),
                shape = shape
            )
            .border(0.75.dp, edgeColor, shape)
    }

    val density = LocalDensity.current
    val isFrostMode = effectiveMode == LiquidGlassMode.LITE || !refractionEnabled
    val resolutionScale = if (isFrostMode) FROST_RESOLUTION_SCALE else GLASS_RESOLUTION_SCALE
    val blurRadiusDp = if (isFrostMode) FROST_BLUR_RADIUS_DP else BLUR_RADIUS_DP
    val blurPx = with(density) { blurRadiusDp.dp.toPx() } * resolutionScale
    val lensHeightPx = with(density) { (LENS_HEIGHT * LENS_MAX_DP).dp.toPx() } * resolutionScale
    val lensAmountPx = with(density) { (LENS_AMOUNT * LENS_MAX_DP).dp.toPx() } * resolutionScale

    val isRuntimeSupported = isRuntimeShaderSupported()
    val highlightAlpha = if (colors.isDaylight) 0.85f else 0.72f
    val highlightColor = lerp(Color.White, tintColor ?: colors.accent, 0.20f).copy(alpha = 0.52f)

    this
        .drawBackdrop(
            backdrop = resolvedBackdrop,
            shape = { shape },
            effects = {
                colorControls(saturation = 1f + 0.5f * VIBRANCY)
                blur(blurPx)
                if (!isFrostMode && isRuntimeShaderSupported()) {
                    lens(
                        refractionHeight = lensHeightPx,
                        refractionAmount = lensAmountPx,
                        depthEffect = true,
                        chromaticAberration = true,
                    )
                }
            },
            highlight = {
                if (isRuntimeSupported) {
                    val tiltNow = env.tiltProvider()
                    val rollDeg = if (tiltNow.rollDeg != 0f) tiltNow.rollDeg else activeTilt.rollDeg
                    val lightAngle = 45f + (rollDeg / 45f).coerceIn(-1f, 1f) * 20f
                    Highlight.Default.copy(
                        alpha = highlightAlpha,
                        style = HighlightStyle.Default(
                            color = highlightColor,
                            angle = lightAngle,
                            falloff = 1.15f
                        )
                    )
                } else {
                    null
                }
            },
            shadow = {
                if (includeShadow) {
                    Shadow(
                        radius = 18.dp,
                        color = Color.Black.copy(alpha = if (colors.isDaylight) 0.14f else 0.36f)
                    )
                } else null
            },
            onDrawSurface = {
                drawRect(color = surfaceTintColor, size = size)
            },
            exportedBackdrop = exportedBackdrop,
            backdropScale = resolutionScale,
        )
        .border(GLASS_EDGE_WIDTH, edgeColor, shape)
}

/**
 * Capture-free liquid glass surface & specular rim for interior cards, HUD tiles, and buttons
 * over stable dark/daylight canvases (matches BitChord's `liquidGlassRim` design so internal
 * tiles preserve 100% numeric contrast and never recursively re-capture parent containers).
 */
fun Modifier.liquidGlass(
    cornerRadius: Dp = 16.dp,
    borderColor: Color? = null,
    tintColor: Color? = null,
    surfaceAlpha: Float? = null,
    modeOverride: LiquidGlassMode? = null,
    enableGlow: Boolean = true
): Modifier = composed {
    val colors = LocalCockpitColors.current
    val env = LocalLiquidGlassEnv.current
    val activeTilt = LocalCockpitTilt.current
    val effectiveMode = modeOverride ?: env.effectiveMode

    val resolvedTint = tintColor ?: colors.accent
    val resolvedBorder = borderColor ?: colors.hairlineBorder
    val baseSurface = colors.surface
    val shape = RoundedCornerShape(cornerRadius)

    val bgAlpha = surfaceAlpha ?: when {
        effectiveMode == LiquidGlassMode.OFF -> 1f
        colors.isDaylight -> 0.92f
        else -> 0.86f
    }

    val hasAgslHighlight = effectiveMode == LiquidGlassMode.FULL && isRuntimeShaderSupported()
    val rimHighlightColor = lerp(Color.White, resolvedTint, 0.24f).copy(alpha = 0.46f)

    val surfaceModifier = this
        .clip(shape)
        .drawWithCache {
            val radiusPx = cornerRadius.toPx()
            val topLiftAlpha = when (effectiveMode) {
                LiquidGlassMode.OFF -> 0f
                LiquidGlassMode.LITE -> if (colors.isDaylight) 0.45f else 0.08f
                LiquidGlassMode.FULL -> if (colors.isDaylight) 0.55f else 0.11f
            }
            val bottomTintAlpha = if (colors.isDaylight) 0.06f else 0.05f

            val fillBrush = if (effectiveMode == LiquidGlassMode.OFF) {
                Brush.verticalGradient(listOf(baseSurface, baseSurface))
            } else {
                Brush.verticalGradient(
                    colors = listOf(
                        lerp(baseSurface, Color.White, topLiftAlpha).copy(alpha = bgAlpha),
                        baseSurface.copy(alpha = bgAlpha),
                        lerp(baseSurface, resolvedTint, bottomTintAlpha)
                            .copy(alpha = (bgAlpha + 0.06f).coerceAtMost(1f))
                    )
                )
            }

            val specularBorderColor = lerp(Color.White, resolvedTint, 0.30f)
            val rimBrush = if (effectiveMode == LiquidGlassMode.OFF) {
                Brush.linearGradient(listOf(resolvedBorder, resolvedBorder))
            } else {
                Brush.linearGradient(
                    colors = listOf(
                        specularBorderColor.copy(alpha = if (colors.isDaylight) 0.80f else 0.34f),
                        resolvedBorder.copy(alpha = if (colors.isDaylight) 0.60f else 0.48f),
                        resolvedTint.copy(alpha = if (colors.isDaylight) 0.32f else 0.20f)
                    ),
                    start = Offset.Zero,
                    end = Offset(size.width, size.height)
                )
            }

            val glowBrush = if (enableGlow && effectiveMode != LiquidGlassMode.OFF) {
                Brush.radialGradient(
                    colors = listOf(
                        resolvedTint.copy(alpha = if (colors.isDaylight) 0.06f else 0.07f),
                        Color.Transparent
                    ),
                    center = Offset(size.width * 0.25f, 0f),
                    radius = (maxOf(size.width, size.height) * 0.85f).coerceAtLeast(1f)
                )
            } else {
                null
            }

            val strokePx = if (effectiveMode == LiquidGlassMode.OFF) 1.dp.toPx() else 0.75.dp.toPx()
            val corner = CornerRadius(radiusPx, radiusPx)

            onDrawWithContent {
                drawRoundRect(brush = fillBrush, cornerRadius = corner)
                glowBrush?.let { drawRoundRect(brush = it, cornerRadius = corner) }
                drawContent()
                drawRoundRect(
                    brush = rimBrush,
                    cornerRadius = corner,
                    style = Stroke(width = strokePx)
                )
            }
        }

    if (hasAgslHighlight) {
        surfaceModifier.backdropHighlight(
            shape = { shape },
            highlight = {
                val tiltNow = env.tiltProvider()
                val rollDeg = if (tiltNow.rollDeg != 0f) tiltNow.rollDeg else activeTilt.rollDeg
                val lightAngle = 45f + (rollDeg / 45f).coerceIn(-1f, 1f) * 20f
                Highlight(
                    width = 0.65.dp,
                    alpha = if (colors.isDaylight) 0.55f else 0.72f,
                    style = HighlightStyle.Default(
                        color = rimHighlightColor,
                        angle = lightAngle,
                        falloff = 1.25f
                    )
                )
            }
        )
    } else {
        surfaceModifier
    }
}

/**
 * Container composable providing frosted liquid glass depth via [backdrop] when supplied,
 * or directional SDF specular rim styling over solid/dark cockpit canvases when null.
 */
@Composable
fun LiquidGlassSurface(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 16.dp,
    borderColor: Color? = null,
    tintColor: Color? = null,
    surfaceAlpha: Float? = null,
    backdropBlur: Boolean = false,
    backdrop: Backdrop? = null,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = remember(cornerRadius) { RoundedCornerShape(cornerRadius) }
    val glassModifier = if (backdropBlur && backdrop != null) {
        modifier.liquidGlassBackdrop(
            shape = shape,
            backdrop = backdrop,
            tintColor = tintColor,
            surfaceAlpha = surfaceAlpha,
            borderColor = borderColor
        )
    } else {
        modifier.liquidGlass(
            cornerRadius = cornerRadius,
            borderColor = borderColor,
            tintColor = tintColor,
            surfaceAlpha = surfaceAlpha
        )
    }

    Column(
        modifier = glassModifier.padding(contentPadding),
        content = content
    )
}

@Composable
fun LiquidGlassBox(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 20.dp,
    borderColor: Color? = null,
    tintColor: Color? = null,
    surfaceAlpha: Float? = null,
    backdropBlur: Boolean = false,
    backdrop: Backdrop? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val shape = remember(cornerRadius) { RoundedCornerShape(cornerRadius) }
    val glassModifier = if (backdropBlur && backdrop != null) {
        modifier.liquidGlassBackdrop(
            shape = shape,
            backdrop = backdrop,
            tintColor = tintColor,
            surfaceAlpha = surfaceAlpha,
            borderColor = borderColor
        )
    } else {
        modifier.liquidGlass(
            cornerRadius = cornerRadius,
            borderColor = borderColor,
            tintColor = tintColor,
            surfaceAlpha = surfaceAlpha
        )
    }

    Box(modifier = glassModifier, content = content)
}
