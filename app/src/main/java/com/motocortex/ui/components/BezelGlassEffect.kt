package com.motocortex.ui.components

import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.lerp
import kotlin.math.cos
import kotlin.math.sin

private const val DIAL_GLASS_AGSL = """
    uniform float2 uSize;
    uniform float uTilt;
    uniform float uDayness;
    uniform float4 uTint;

    half4 main(float2 fragCoord) {
        float2 safeSize = max(uSize, float2(1.0, 1.0));
        float2 uv = fragCoord / safeSize;
        float2 p = uv - float2(0.5, 0.5);
        float c = cos(uTilt);
        float s = sin(uTilt);
        float diag = p.x * c - p.y * s;
        float glint = smoothstep(0.20, 0.0, abs(diag + 0.14));
        float rim = smoothstep(0.40, 0.54, length(p));
        float strength = (glint * 0.055 + rim * 0.035) * mix(0.85, 0.50, uDayness);
        float alpha = clamp(strength, 0.0, 0.09);
        return half4(uTint.rgb * alpha, alpha);
    }
"""

/**
 * Renders a tilt-reactive glass bezel specular sheen over gauges or elevated cards:
 * - API 33+: executes an AGSL [RuntimeShader] driven by live IMU tilt (`tiltDeg`).
 * - API 26-32: cleanly degrades to an equivalent tilted [Brush.linearGradient].
 */
fun Modifier.bezelGlassSheen(
    tiltDeg: Float,
    tintColor: Color,
    isDaylight: Boolean
): Modifier = drawWithContent {
    drawContent()
    val tiltRad = Math.toRadians(tiltDeg.coerceIn(-45f, 45f).toDouble()).toFloat()
    val sheenColor = lerp(Color.White, tintColor, 0.25f)

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val shader = RuntimeShader(DIAL_GLASS_AGSL).apply {
            setFloatUniform("uSize", size.width, size.height)
            setFloatUniform("uTilt", tiltRad)
            setFloatUniform("uDayness", if (isDaylight) 1f else 0f)
            setFloatUniform("uTint", sheenColor.red, sheenColor.green, sheenColor.blue, 1f)
        }
        drawRect(brush = ShaderBrush(shader))
    } else {
        val dx = sin(tiltRad) * size.width * 0.35f
        val dy = cos(tiltRad) * size.height * 0.35f
        val alphaTop = if (isDaylight) 0.09f else 0.12f
        val brush = Brush.linearGradient(
            colors = listOf(
                sheenColor.copy(alpha = alphaTop),
                Color.Transparent,
                sheenColor.copy(alpha = alphaTop * 0.45f)
            ),
            start = Offset(size.width * 0.5f - dx, 0f),
            end = Offset(size.width * 0.5f + dx, size.height + dy * 0.2f)
        )
        drawRect(brush = brush)
    }
}
