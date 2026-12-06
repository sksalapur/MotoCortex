package com.motocortex.feature.hud.themes

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.motocortex.feature.hud.HudSnapshot
import com.motocortex.feature.hud.overlays.GForceFrictionPod
import com.motocortex.ui.components.bezelGlassSheen
import com.motocortex.ui.theme.LocalCockpitColors
import com.motocortex.ui.theme.tabular
import kotlin.math.abs

/**
 * Theme 4 — Track & G-Force Pro:
 * Hero 2D Friction Circle + Lean Angle Wing Gauge + oversized Max Lean Today (L / R) +
 * Peak Braking & Lateral G counters + compact RPM / Gear / Speed telemetry strip.
 */
@Composable
fun TrackGForceHudTheme(
    snapshot: HudSnapshot,
    onResetDailyPeaks: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalCockpitColors.current
    val rpmText = snapshot.rpm?.toInt()?.toString() ?: "--"
    val speedText = snapshot.speedKmh?.toInt()?.toString() ?: "--"
    val gearText = formatGearBadge(snapshot.gearState)

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isLandscape = maxWidth > maxHeight
        if (isLandscape) {
            Row(
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    modifier = Modifier
                        .weight(0.75f)
                        .fillMaxHeight(),
                    color = colors.surface,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, colors.hairlineBorder)
                ) {
                    GForceFrictionPod(
                        sensorData = snapshot.sensorData,
                        dailyPeaks = snapshot.dailyPeaks,
                        onResetPeaks = onResetDailyPeaks,
                        compact = false,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(6.dp)
                    )
                }

                Column(
                    modifier = Modifier
                        .weight(1.25f)
                        .fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TrackHeaderStrip(speedText, rpmText, gearText, snapshot, compact = true)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        LeanWingGauge(
                            leanAngleDeg = snapshot.sensorData.leanAngleDeg,
                            maxLeftDeg = snapshot.dailyPeaks.maxLeftLeanDeg,
                            maxRightDeg = snapshot.dailyPeaks.maxRightLeanDeg,
                            compact = true,
                            modifier = Modifier
                                .weight(1.05f)
                                .fillMaxHeight()
                        )
                        DailyPeaksGrid2x2(
                            snapshot = snapshot,
                            onResetDailyPeaks = onResetDailyPeaks,
                            modifier = Modifier
                                .weight(0.95f)
                                .fillMaxHeight()
                        )
                    }
                }
            }
        } else {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TrackHeaderStrip(speedText, rpmText, gearText, snapshot, compact = false)

                LeanWingGauge(
                    leanAngleDeg = snapshot.sensorData.leanAngleDeg,
                    maxLeftDeg = snapshot.dailyPeaks.maxLeftLeanDeg,
                    maxRightDeg = snapshot.dailyPeaks.maxRightLeanDeg,
                    compact = false,
                    modifier = Modifier.fillMaxWidth()
                )

                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    color = colors.surface,
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, colors.hairlineBorder)
                ) {
                    GForceFrictionPod(
                        sensorData = snapshot.sensorData,
                        dailyPeaks = snapshot.dailyPeaks,
                        onResetPeaks = onResetDailyPeaks,
                        compact = false,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(8.dp)
                    )
                }

                DailyPeaksRow(snapshot = snapshot, compact = false, onResetDailyPeaks = onResetDailyPeaks)
            }
        }
    }
}

@Composable
private fun TrackHeaderStrip(
    speedText: String,
    rpmText: String,
    gearText: String,
    snapshot: HudSnapshot,
    compact: Boolean
) {
    val colors = LocalCockpitColors.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = colors.surface,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, colors.hairlineBorder)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = if (compact) 6.dp else 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("SPEED", color = colors.dimInk, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                Text(
                    text = "$speedText km/h",
                    color = if (snapshot.speedKmh != null) colors.ink else colors.dimInk,
                    style = TextStyle(fontSize = if (compact) 18.sp else 24.sp, fontWeight = FontWeight.Black).tabular()
                )
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("RPM", color = colors.dimInk, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                Text(
                    text = rpmText,
                    color = rpmZoneColor(snapshot.rpm, snapshot.derived.shiftRpm, snapshot.derived.redlineRpm, colors),
                    style = TextStyle(fontSize = if (compact) 18.sp else 24.sp, fontWeight = FontWeight.Black).tabular()
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("GEAR", color = colors.dimInk, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                Text(
                    text = gearText,
                    color = colors.accent,
                    style = TextStyle(fontSize = if (compact) 20.sp else 26.sp, fontWeight = FontWeight.Black).tabular()
                )
            }
        }
    }
}

@Composable
private fun LeanWingGauge(
    leanAngleDeg: Float,
    maxLeftDeg: Float,
    maxRightDeg: Float,
    compact: Boolean,
    modifier: Modifier = Modifier
) {
    val colors = LocalCockpitColors.current
    Surface(
        modifier = modifier.bezelGlassSheen(
            tiltDeg = leanAngleDeg,
            tintColor = colors.accent,
            isDaylight = colors.isDaylight
        ),
        color = colors.surface,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, colors.hairlineBorder)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (compact) Modifier else Modifier.height(108.dp))
                .padding(horizontal = 12.dp, vertical = if (compact) 6.dp else 10.dp)
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val arcSpanW = size.width * 0.72f
                val arcDiameter = minOf(arcSpanW, size.height * 2.1f)
                val arcSize = Size(arcDiameter, arcDiameter)
                // Place arc smoothly in upper half so digits sit clearly beneath the crown
                val topLeft = Offset((size.width - arcDiameter) / 2f, size.height * 0.08f)
                val maxSweepDeg = 55f
                val bankFrac = (leanAngleDeg / maxSweepDeg).coerceIn(-1f, 1f)

                drawArc(
                    color = colors.surfaceVariant,
                    startAngle = 215f,
                    sweepAngle = 110f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = if (compact) 9f else 12f, cap = StrokeCap.Round)
                )

                val sweepColor = when {
                    abs(leanAngleDeg) >= 38f -> colors.danger
                    abs(leanAngleDeg) >= 24f -> colors.warn
                    else -> colors.accent
                }
                drawArc(
                    color = sweepColor,
                    startAngle = 270f,
                    sweepAngle = bankFrac * 55f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = if (compact) 9f else 12f, cap = StrokeCap.Round)
                )
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.align(Alignment.BottomCenter)
            ) {
                val side = when {
                    leanAngleDeg < -1f -> "LEFT"
                    leanAngleDeg > 1f -> "RIGHT"
                    else -> "UPRIGHT"
                }
                Text(
                    text = "${String.format("%.1f", abs(leanAngleDeg))}°",
                    color = colors.ink,
                    style = TextStyle(fontSize = if (compact) 22.sp else 30.sp, fontWeight = FontWeight.Black).tabular()
                )
                Text(
                    text = side,
                    color = colors.accent,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.4.sp
                )
            }

            Text(
                text = "L ${String.format("%.0f°", maxLeftDeg)}",
                color = colors.coldIce,
                style = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Bold).tabular(),
                modifier = Modifier.align(Alignment.TopStart)
            )
            Text(
                text = "R ${String.format("%.0f°", maxRightDeg)}",
                color = colors.secondary,
                style = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Bold).tabular(),
                modifier = Modifier.align(Alignment.TopEnd)
            )
        }
    }
}

@Composable
private fun DailyPeaksRow(
    snapshot: HudSnapshot,
    compact: Boolean,
    onResetDailyPeaks: () -> Unit
) {
    val colors = LocalCockpitColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        HudMetricTile(
            label = "Max L",
            value = "${String.format("%.1f", snapshot.dailyPeaks.maxLeftLeanDeg)}°",
            unit = if (compact) "" else "today",
            valueColor = colors.coldIce,
            valueSize = if (compact) 16.sp else 22.sp,
            modifier = Modifier.weight(1f).fillMaxHeight()
        )
        HudMetricTile(
            label = "Max R",
            value = "${String.format("%.1f", snapshot.dailyPeaks.maxRightLeanDeg)}°",
            unit = if (compact) "" else "today",
            valueColor = colors.secondary,
            valueSize = if (compact) 16.sp else 22.sp,
            modifier = Modifier.weight(1f).fillMaxHeight()
        )
        HudMetricTile(
            label = "Brake G",
            value = String.format("%.2f", snapshot.dailyPeaks.peakBrakingG),
            unit = if (compact) "" else "peak g",
            valueColor = colors.warn,
            valueSize = if (compact) 16.sp else 22.sp,
            modifier = Modifier.weight(1f).fillMaxHeight()
        )
        Surface(
            modifier = Modifier
                .fillMaxHeight()
                .clickable { onResetDailyPeaks() },
            color = colors.surface,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, colors.hairlineBorder)
        ) {
            Box(
                modifier = Modifier.padding(horizontal = 14.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "RESET",
                    color = colors.warn,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 0.8.sp
                )
            }
        }
    }
}

@Composable
private fun DailyPeaksGrid2x2(
    snapshot: HudSnapshot,
    onResetDailyPeaks: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalCockpitColors.current
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            CompactPeakTile(
                label = "MAX L",
                value = "${String.format("%.1f", snapshot.dailyPeaks.maxLeftLeanDeg)}°",
                color = colors.coldIce,
                modifier = Modifier.weight(1f).fillMaxHeight()
            )
            CompactPeakTile(
                label = "MAX R",
                value = "${String.format("%.1f", snapshot.dailyPeaks.maxRightLeanDeg)}°",
                color = colors.secondary,
                modifier = Modifier.weight(1f).fillMaxHeight()
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            CompactPeakTile(
                label = "BRAKE G",
                value = String.format("%.2f", snapshot.dailyPeaks.peakBrakingG),
                color = colors.warn,
                modifier = Modifier.weight(1f).fillMaxHeight()
            )
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clickable { onResetDailyPeaks() },
                color = colors.surface,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, colors.hairlineBorder)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = "RESET",
                        color = colors.warn,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 0.8.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun CompactPeakTile(
    label: String,
    value: String,
    color: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier
) {
    val colors = LocalCockpitColors.current
    Surface(
        modifier = modifier,
        color = colors.surface,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, colors.hairlineBorder)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(text = label, color = colors.dimInk, fontSize = 8.sp, fontWeight = FontWeight.Bold, lineHeight = 9.sp)
            Text(
                text = value,
                color = color,
                style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Black, lineHeight = 16.sp).tabular()
            )
        }
    }
}
