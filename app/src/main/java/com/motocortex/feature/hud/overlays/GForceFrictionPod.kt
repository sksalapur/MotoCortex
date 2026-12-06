package com.motocortex.feature.hud.overlays

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.motocortex.domain.trip.DailyPeaks
import com.motocortex.domain.trip.SensorData
import com.motocortex.ui.components.bezelGlassSheen
import com.motocortex.ui.theme.LiquidGlassSurface
import com.motocortex.ui.theme.LocalCockpitColors
import com.motocortex.ui.theme.tabular
import kotlin.math.abs
import kotlin.math.hypot

/**
 * 2D G-Force Friction Circle + Live Max Lean Today overlay pod.
 *
 * - `compact = true`: Compact strip card for Themes 1-3.
 * - `compact = false`: Large track-focus G-Force friction circle for Theme 4.
 */
@Composable
fun GForceFrictionPod(
    sensorData: SensorData,
    dailyPeaks: DailyPeaks,
    onResetPeaks: () -> Unit,
    compact: Boolean = true,
    modifier: Modifier = Modifier
) {
    val colors = LocalCockpitColors.current
    val trail = remember { mutableStateListOf<Pair<Float, Float>>() }

    LaunchedEffect(sensorData.lateralG, sensorData.longitudinalG) {
        trail.add(sensorData.lateralG to sensorData.longitudinalG)
        if (trail.size > 12) {
            trail.removeAt(0)
        }
    }

    if (compact) {
        LiquidGlassSurface(
            modifier = modifier.fillMaxWidth(),
            cornerRadius = 14.dp
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                FrictionCircleCanvas(
                    lateralG = sensorData.lateralG,
                    longitudinalG = sensorData.longitudinalG,
                    trail = trail,
                    maxRangeG = 1.0f,
                    tiltDeg = sensorData.leanAngleDeg,
                    modifier = Modifier.size(72.dp)
                )

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val leanDir = when {
                            sensorData.leanAngleDeg < -1.0f -> "L"
                            sensorData.leanAngleDeg > 1.0f -> "R"
                            else -> ""
                        }
                        Text(
                            text = "LEAN ${String.format(java.util.Locale.US, "%.1f", abs(sensorData.leanAngleDeg))}° $leanDir",
                            color = colors.accent,
                            style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.ExtraBold).tabular()
                        )
                        Surface(
                            modifier = Modifier.clickable { onResetPeaks() },
                            color = colors.surfaceVariant,
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = "RESET",
                                color = colors.subInk,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        PeakMetricMini("MAX L", "${String.format(java.util.Locale.US, "%.1f", dailyPeaks.maxLeftLeanDeg)}°", colors.coldIce)
                        PeakMetricMini("MAX R", "${String.format(java.util.Locale.US, "%.1f", dailyPeaks.maxRightLeanDeg)}°", colors.secondary)
                        PeakMetricMini(
                            "PEAK G",
                            String.format(java.util.Locale.US, "%.2fg", maxOf(dailyPeaks.peakBrakingG, dailyPeaks.peakLateralG)),
                            colors.warn
                        )
                    }
                }
            }
        }
    } else {
        Box(
            modifier = modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .aspectRatio(1f, matchHeightConstraintsFirst = true)
                    .padding(4.dp),
                contentAlignment = Alignment.Center
            ) {
                FrictionCircleCanvas(
                    lateralG = sensorData.lateralG,
                    longitudinalG = sensorData.longitudinalG,
                    trail = trail,
                    maxRangeG = 1.0f,
                    tiltDeg = sensorData.leanAngleDeg,
                    showLabels = true,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}

@Composable
private fun PeakMetricMini(label: String, value: String, color: Color) {
    val colors = LocalCockpitColors.current
    Column {
        Text(text = label, color = colors.dimInk, fontSize = 9.sp, fontWeight = FontWeight.Bold)
        Text(
            text = value,
            color = color,
            style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Bold).tabular()
        )
    }
}

@Composable
fun FrictionCircleCanvas(
    lateralG: Float,
    longitudinalG: Float,
    trail: List<Pair<Float, Float>>,
    maxRangeG: Float = 1.0f,
    tiltDeg: Float = 0f,
    showLabels: Boolean = false,
    modifier: Modifier = Modifier
) {
    val colors = LocalCockpitColors.current

    Box(
        modifier = modifier.bezelGlassSheen(
            tiltDeg = tiltDeg,
            tintColor = colors.accent,
            isDaylight = colors.isDaylight
        ),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val radius = (size.minDimension * 0.44f).coerceAtLeast(10f)
            val center = Offset(size.width / 2f, size.height / 2f)

            // Outer bezel background
            drawCircle(
                color = colors.surfaceVariant.copy(alpha = 0.55f),
                radius = radius,
                center = center
            )

            // Concentric 0.25g, 0.50g, 0.75g, 1.0g rings
            val ringFractions = listOf(0.25f, 0.50f, 0.75f, 1.0f)
            ringFractions.forEachIndexed { idx, frac ->
                val ringColor = if (idx == ringFractions.lastIndex) {
                    colors.hairlineBorder.copy(alpha = 0.9f)
                } else {
                    colors.hairlineBorder.copy(alpha = 0.55f)
                }
                drawCircle(
                    color = ringColor,
                    radius = radius * frac,
                    center = center,
                    style = Stroke(
                        width = if (idx == ringFractions.lastIndex) 2f else 1.2f,
                        pathEffect = if (idx == 1) PathEffect.dashPathEffect(floatArrayOf(6f, 6f)) else null
                    )
                )
            }

            // Crosshair axes
            drawLine(
                color = colors.hairlineBorder.copy(alpha = 0.7f),
                start = Offset(center.x - radius, center.y),
                end = Offset(center.x + radius, center.y),
                strokeWidth = 1.2f
            )
            drawLine(
                color = colors.hairlineBorder.copy(alpha = 0.7f),
                start = Offset(center.x, center.y - radius),
                end = Offset(center.x, center.y + radius),
                strokeWidth = 1.2f
            )

            fun mapOffset(lat: Float, lon: Float): Offset {
                val mag = hypot(lat, lon)
                val scale = if (mag > maxRangeG && mag > 0.001f) maxRangeG / mag else 1f
                val nx = ((lat * scale) / maxRangeG).coerceIn(-1f, 1f)
                // Braking (negative longitudinalG) plots TOP, Accel plots BOTTOM in classic vehicle friction circle
                val ny = ((-lon * scale) / maxRangeG).coerceIn(-1f, 1f)
                return Offset(center.x + nx * radius, center.y - ny * radius)
            }

            // Motion trail
            trail.forEachIndexed { idx, (lat, lon) ->
                val frac = (idx + 1).toFloat() / trail.size.coerceAtLeast(1)
                val pt = mapOffset(lat, lon)
                drawCircle(
                    color = colors.accent.copy(alpha = 0.10f + 0.30f * frac),
                    radius = 2.5f + 2.5f * frac,
                    center = pt
                )
            }

            // Vector line & live puck
            val puckOffset = mapOffset(lateralG, longitudinalG)
            val totalG = hypot(lateralG, longitudinalG)
            val puckColor = when {
                totalG > 0.75f -> colors.danger
                totalG > 0.45f -> colors.warn
                else -> colors.accent
            }

            drawLine(
                color = puckColor.copy(alpha = 0.45f),
                start = center,
                end = puckOffset,
                strokeWidth = 2.2f
            )
            drawCircle(
                color = puckColor.copy(alpha = 0.28f),
                radius = if (showLabels) 15f else 9f,
                center = puckOffset
            )
            drawCircle(
                color = puckColor,
                radius = if (showLabels) 7.5f else 4.5f,
                center = puckOffset
            )
        }

        if (showLabels) {
            Text(
                text = "BRK",
                color = colors.dimInk,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 6.dp)
            )
            Text(
                text = "ACC",
                color = colors.dimInk,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 6.dp)
            )
            Text(
                text = "L",
                color = colors.dimInk,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = 6.dp)
            )
            Text(
                text = "R",
                color = colors.dimInk,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 6.dp)
            )
        }
    }
}
