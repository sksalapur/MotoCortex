package com.motocortex.ui.theme

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.abs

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
 * Resolves the effective rendering tier taking into account Android API level and highway RIDE mode.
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
 * AGSL shader rendering an SDF rounded-rect Fresnel catchlight + subtle outer-bevel chromatic dispersion.
 * Interior area (`d < -rimWidth`) outputs zero alpha so telemetry digits remain 100% razor-sharp.
 */
private const val LIQUID_GLASS_OVERLAY_AGSL = """
    uniform float2 uSize;
    uniform float uRadius;
    uniform float2 uTilt;
    uniform float uDayness;
    uniform float4 uTint;

    float sdRoundBox(float2 p, float2 b, float r) {
        float2 q = abs(p) - b + float2(r);
        return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
    }

    float2 gradRoundBox(float2 p, float2 b, float r) {
        float eps = 1.0;
        float gx = sdRoundBox(p + float2(eps, 0.0), b, r) - sdRoundBox(p - float2(eps, 0.0), b, r);
        float gy = sdRoundBox(p + float2(0.0, eps), b, r) - sdRoundBox(p - float2(0.0, eps), b, r);
        return normalize(float2(gx, gy) + float2(0.0001));
    }

    half4 main(float2 fragCoord) {
        float2 safeSize = max(uSize, float2(2.0, 2.0));
        float2 halfSize = safeSize * 0.5;
        float2 p = fragCoord - halfSize;
        float rad = min(uRadius, min(halfSize.x, halfSize.y) - 1.0);
        float d = sdRoundBox(p, halfSize, max(rad, 1.0));

        if (d > 0.5) {
            return half4(0.0);
        }

        // Gentle top-glass sheen wash (never obscures text)
        float uvY = fragCoord.y / safeSize.y;
        float topSheen = smoothstep(0.45, 0.0, uvY) * mix(0.045, 0.075, uDayness);

        // Interior fast path: >85% of card area skips 4-tap SDF gradient + pow() math
        if (d < -14.0) {
            if (topSheen <= 0.001) {
                return half4(0.0);
            }
            float3 sheenRgb = mix(half3(1.0), uTint.rgb, 0.38);
            return half4(sheenRgb * topSheen, topSheen);
        }

        // Strict outer bevel band (concentrated inside the outermost ~14px rim)
        float rimBand = smoothstep(-14.0, -0.5, d);
        float crispEdge = smoothstep(-3.0, -0.2, d);
        float2 n = gradRoundBox(p, halfSize, max(rad, 1.0));

        // Tilt-driven directional light source (default top-left shifted gently by lean angle)
        float2 lightDir = normalize(float2(-0.68 + uTilt.x * 0.45, -0.74 + uTilt.y * 0.35));
        float fresnel = pow(max(dot(n, lightDir), 0.0), 1.7);
        float backBounce = pow(max(dot(n, -lightDir), 0.0), 2.5) * 0.45;

        // Subtle chromatic prism dispersion strictly along extreme edge pixels
        float prismMask = smoothstep(-7.0, -0.6, d) * (fresnel * 0.9 + 0.1);
        float3 baseRgb = mix(half3(1.0), uTint.rgb, 0.38);
        float3 prismRgb = float3(
            baseRgb.r + prismMask * 0.22 * max(n.x, 0.0),
            baseRgb.g + prismMask * 0.08,
            baseRgb.b + prismMask * 0.28 * max(-n.x, 0.0)
        );

        float edgeAlpha = (rimBand * (0.04 + fresnel * 0.14 + backBounce * 0.06) + crispEdge * fresnel * 0.16);
        float totalAlpha = clamp(edgeAlpha * mix(1.0, 0.72, uDayness) + topSheen, 0.0, 0.28);
        return half4(prismRgb * totalAlpha, totalAlpha);
    }
"""

/**
 * AGSL distortion filter used inside [RenderEffect.createRuntimeShaderEffect] on background plates
 * ONLY (never on text) so frosted backdrop refraction stays smooth without blurring telemetry digits.
 */
private const val LIQUID_GLASS_BACKDROP_REFRACT_AGSL = """
    uniform shader content;
    uniform float2 uSize;
    uniform float uRadius;
    uniform float2 uTilt;

    float sdRoundBox(float2 p, float2 b, float r) {
        float2 q = abs(p) - b + float2(r);
        return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
    }

    half4 main(float2 fragCoord) {
        float2 safeSize = max(uSize, float2(2.0, 2.0));
        float2 halfSize = safeSize * 0.5;
        float2 p = fragCoord - halfSize;
        float rad = min(uRadius, min(halfSize.x, halfSize.y) - 1.0);
        float d = sdRoundBox(p, halfSize, max(rad, 1.0));

        // Lens refraction factor concentrated strictly in outer 18px perimeter
        float rimZone = smoothstep(-18.0, 0.0, d);
        float2 shift = normalize(p + float2(0.0001)) * rimZone * 3.5 + uTilt * (rimZone * 2.0);
        half4 base = content.eval(fragCoord - shift);
        half4 redTap = content.eval(fragCoord - shift * 1.35);
        half4 blueTap = content.eval(fragCoord - shift * 0.65);

        return half4(
            mix(base.r, redTap.r, rimZone * 0.45),
            base.g,
            mix(base.b, blueTap.b, rimZone * 0.45),
            base.a
        );
    }
"""

/**
 * Zero-allocation liquid glass modifier supporting:
 * - API 33+ SDF rim refraction + chromatic dispersion AGSL shader (when [mode] == [LiquidGlassMode.FULL])
 * - Cached Fresnel multi-stop gradient & specular hairline rim ([LiquidGlassMode.LITE] / API 26-32 fallback)
 * - Clean crisp solid surface ([LiquidGlassMode.OFF])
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
    val dayness = if (colors.isDaylight) 1f else 0f

    val bgAlpha = surfaceAlpha ?: when {
        effectiveMode == LiquidGlassMode.OFF -> 1f
        colors.isDaylight -> 0.92f
        else -> 0.84f
    }

    val cachedOverlayShader = remember(effectiveMode) {
        if (effectiveMode == LiquidGlassMode.FULL && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            try {
                RuntimeShader(LIQUID_GLASS_OVERLAY_AGSL)
            } catch (_: Throwable) {
                null
            }
        } else {
            null
        }
    }

    this
        .clip(RoundedCornerShape(cornerRadius))
        .drawWithCache {
            val radiusPx = cornerRadius.toPx()
            val topHighlightAlpha = when (effectiveMode) {
                LiquidGlassMode.OFF -> 0f
                LiquidGlassMode.LITE -> if (colors.isDaylight) 0.55f else 0.11f
                LiquidGlassMode.FULL -> if (colors.isDaylight) 0.65f else 0.14f
            }
            val bottomTintAlpha = if (colors.isDaylight) 0.08f else 0.07f

            val fillBrush = if (effectiveMode == LiquidGlassMode.OFF) {
                Brush.verticalGradient(listOf(baseSurface, baseSurface))
            } else {
                Brush.verticalGradient(
                    colors = listOf(
                        lerp(baseSurface, Color.White, topHighlightAlpha).copy(alpha = bgAlpha),
                        baseSurface.copy(alpha = bgAlpha),
                        lerp(baseSurface, resolvedTint, bottomTintAlpha).copy(alpha = (bgAlpha + 0.08f).coerceAtMost(1f))
                    )
                )
            }

            val specularBorderColor = lerp(Color.White, resolvedTint, 0.35f)
            val rimBrush = if (effectiveMode == LiquidGlassMode.OFF) {
                Brush.linearGradient(listOf(resolvedBorder, resolvedBorder))
            } else {
                Brush.linearGradient(
                    colors = listOf(
                        specularBorderColor.copy(alpha = if (colors.isDaylight) 0.85f else 0.42f),
                        resolvedBorder.copy(alpha = if (colors.isDaylight) 0.65f else 0.65f),
                        resolvedTint.copy(alpha = if (colors.isDaylight) 0.40f else 0.25f)
                    ),
                    start = Offset.Zero,
                    end = Offset(size.width, size.height)
                )
            }

            val glowBrush = if (enableGlow && effectiveMode != LiquidGlassMode.OFF) {
                Brush.radialGradient(
                    colors = listOf(
                        resolvedTint.copy(alpha = if (colors.isDaylight) 0.07f else 0.08f),
                        Color.Transparent
                    ),
                    center = Offset(size.width * 0.2f, 0f),
                    radius = (maxOf(size.width, size.height) * 0.9f).coerceAtLeast(1f)
                )
            } else {
                null
            }

            val strokePx = if (effectiveMode == LiquidGlassMode.OFF) 1.dp.toPx() else 0.9.dp.toPx()
            val innerStrokePx = 0.75.dp.toPx()
            val innerRimColor = Color.White.copy(alpha = if (colors.isDaylight) 0.55f else 0.10f)
            val corner = CornerRadius(radiusPx, radiusPx)
            val agslBrush = if (effectiveMode == LiquidGlassMode.FULL &&
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                cachedOverlayShader != null
            ) {
                ShaderBrush(cachedOverlayShader)
            } else {
                null
            }

            onDrawWithContent {
                drawRoundRect(brush = fillBrush, cornerRadius = corner)
                glowBrush?.let { drawRoundRect(brush = it, cornerRadius = corner) }

                drawContent()

                // API 33+ AGSL rim refraction + Fresnel dispersion overlay (strictly outer rim)
                if (cachedOverlayShader != null && agslBrush != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    val tiltNow = env.tiltProvider()
                    val rollNorm = ((if (tiltNow.rollDeg != 0f) tiltNow.rollDeg else activeTilt.rollDeg) / 45f).coerceIn(-1f, 1f)
                    val pitchNorm = ((if (tiltNow.pitchDeg != 0f) tiltNow.pitchDeg else activeTilt.pitchDeg) / 45f).coerceIn(-1f, 1f)
                    val specularTint = lerp(Color.White, resolvedTint, 0.28f)
                    cachedOverlayShader.setFloatUniform("uSize", size.width, size.height)
                    cachedOverlayShader.setFloatUniform("uRadius", radiusPx)
                    cachedOverlayShader.setFloatUniform("uTilt", rollNorm, pitchNorm)
                    cachedOverlayShader.setFloatUniform("uDayness", dayness)
                    cachedOverlayShader.setFloatUniform("uTint", specularTint.red, specularTint.green, specularTint.blue, 1f)
                    drawRoundRect(brush = agslBrush, cornerRadius = corner)
                }

                // Luminous inner specular rim highlight
                if (effectiveMode != LiquidGlassMode.OFF) {
                    drawRoundRect(
                        color = innerRimColor,
                        topLeft = Offset(innerStrokePx, innerStrokePx),
                        size = size.copy(
                            width = (size.width - innerStrokePx * 2f).coerceAtLeast(1f),
                            height = (size.height - innerStrokePx * 2f).coerceAtLeast(1f)
                        ),
                        cornerRadius = corner,
                        style = Stroke(width = innerStrokePx)
                    )
                }

                // Dual-stop outer bevel border
                drawRoundRect(
                    brush = rimBrush,
                    cornerRadius = corner,
                    style = Stroke(width = strokePx)
                )
            }
        }
}

/**
 * Frosted backdrop plate using API 33+ [RenderEffect.createBlurEffect] chained with
 * [RenderEffect.createRuntimeShaderEffect] STRICTLY behind foreground text content so
 * telemetry digits never lose crispness. Zero-alloc cached inside `remember`.
 */
@Composable
fun LiquidGlassBackdropPlate(
    cornerRadius: Dp = 24.dp,
    blurRadiusDp: Dp = 14.dp,
    tintColor: Color? = null,
    modifier: Modifier = Modifier
) {
    val colors = LocalCockpitColors.current
    val env = LocalLiquidGlassEnv.current
    val effectiveMode = env.effectiveMode
    val resolvedTint = tintColor ?: colors.accent
    val shape = RoundedCornerShape(cornerRadius)

    if (effectiveMode == LiquidGlassMode.FULL && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val backdropShader = remember {
            try {
                RuntimeShader(LIQUID_GLASS_BACKDROP_REFRACT_AGSL)
            } catch (_: Throwable) {
                null
            }
        }
        val effectCache = remember {
            object {
                var lastKey: String = ""
                var cachedEffect: androidx.compose.ui.graphics.RenderEffect? = null
            }
        }

        Box(
            modifier = modifier
                .clip(shape)
                .graphicsLayer {
                    clip = true
                    this.shape = shape
                    if (backdropShader != null) {
                        val blurPx = blurRadiusDp.toPx().coerceAtLeast(1f)
                        val w = size.width.coerceAtLeast(2f)
                        val h = size.height.coerceAtLeast(2f)
                        val cacheKey = "$w:$h:$blurPx"
                        if (cacheKey != effectCache.lastKey) {
                            effectCache.lastKey = cacheKey
                            effectCache.cachedEffect = buildChainedBackdropEffect(
                                shader = backdropShader,
                                width = w,
                                height = h,
                                radiusPx = cornerRadius.toPx(),
                                rollNorm = 0.25f,
                                pitchNorm = -0.15f,
                                blurPx = blurPx
                            )
                        }
                        renderEffect = effectCache.cachedEffect
                    }
                }
                .drawBehind {
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                lerp(colors.surface, resolvedTint, if (colors.isDaylight) 0.14f else 0.16f)
                                    .copy(alpha = if (colors.isDaylight) 0.88f else 0.72f),
                                colors.surfaceVariant.copy(alpha = if (colors.isDaylight) 0.84f else 0.68f)
                            )
                        )
                    )
                }
        )
    } else {
        Box(
            modifier = modifier
                .clip(shape)
                .background(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            lerp(colors.surface, resolvedTint, if (colors.isDaylight) 0.08f else 0.10f)
                                .copy(alpha = if (effectiveMode == LiquidGlassMode.OFF) 1f else 0.90f),
                            colors.surface.copy(alpha = if (effectiveMode == LiquidGlassMode.OFF) 1f else 0.94f)
                        )
                    )
                )
        )
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun buildChainedBackdropEffect(
    shader: RuntimeShader,
    width: Float,
    height: Float,
    radiusPx: Float,
    rollNorm: Float,
    pitchNorm: Float,
    blurPx: Float
): androidx.compose.ui.graphics.RenderEffect? {
    return try {
        shader.setFloatUniform("uSize", width, height)
        shader.setFloatUniform("uRadius", radiusPx)
        shader.setFloatUniform("uTilt", rollNorm, pitchNorm)
        val blur = RenderEffect.createBlurEffect(blurPx, blurPx, Shader.TileMode.CLAMP)
        val refract = RenderEffect.createRuntimeShaderEffect(shader, "content")
        RenderEffect.createChainEffect(refract, blur).asComposeRenderEffect()
    } catch (_: Throwable) {
        null
    }
}

/**
 * Container composable combining a frosted backdrop plate (when [backdropBlur] = true),
 * outer SDF refraction rim, luminous hairline border, and crisp unblurred foreground content.
 */
@Composable
fun LiquidGlassSurface(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 16.dp,
    borderColor: Color? = null,
    tintColor: Color? = null,
    surfaceAlpha: Float? = null,
    backdropBlur: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    Box(
        modifier = modifier.liquidGlass(
            cornerRadius = cornerRadius,
            borderColor = borderColor,
            tintColor = tintColor,
            surfaceAlpha = surfaceAlpha
        )
    ) {
        if (backdropBlur) {
            LiquidGlassBackdropPlate(
                cornerRadius = cornerRadius,
                tintColor = tintColor,
                modifier = Modifier.matchParentSize()
            )
        }
        Column(
            modifier = Modifier.padding(contentPadding),
            content = content
        )
    }
}

@Composable
fun LiquidGlassBox(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 20.dp,
    borderColor: Color? = null,
    tintColor: Color? = null,
    backdropBlur: Boolean = false,
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = modifier.liquidGlass(
            cornerRadius = cornerRadius,
            borderColor = borderColor,
            tintColor = tintColor
        )
    ) {
        if (backdropBlur) {
            LiquidGlassBackdropPlate(
                cornerRadius = cornerRadius,
                tintColor = tintColor,
                modifier = Modifier.matchParentSize()
            )
        }
        content()
    }
}
