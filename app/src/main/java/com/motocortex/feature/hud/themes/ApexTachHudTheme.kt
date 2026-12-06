package com.motocortex.feature.hud.themes

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import com.motocortex.domain.metrics.GearState
import com.motocortex.feature.hud.HudSnapshot
import com.motocortex.feature.hud.overlays.GForceFrictionPod
import com.motocortex.ui.components.bezelGlassSheen
import com.motocortex.ui.theme.LocalCockpitColors
import com.motocortex.ui.theme.liquidGlass
import com.motocortex.ui.theme.tabular
import kotlin.math.cos
import kotlin.math.sin

/**
 * Theme 2 — Apex Tach:
 * Supersport 240-degree curved tachometer arc with zone glowing bands, bezel glass sheen,
 * responsive centered Gear + Speed readout, and flanking telemetry pods.
 */
@Composable
fun ApexTachHudTheme(
    snapshot: HudSnapshot,
    onTogglePowerUnit: () -> Unit,
    onResetDailyPeaks: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalCockpitColors.current
    val (dteText, dteLabel) = formatDteDisplay(snapshot)
    val mileageText = formatMileageDisplay(snapshot)
    val tempText = snapshot.coolantTempC?.toInt()?.let { "$it°" } ?: "--"
    val tempColor = coolantZoneColor(snapshot.coolantTempC, snapshot.derived.warmUpTempC, colors)

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isLandscape = maxWidth > maxHeight
        if (isLandscape) {
            Row(
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SupersportTachDial(
                    snapshot = snapshot,
                    modifier = Modifier
                        .weight(0.95f)
                        .fillMaxHeight()
                )

                Column(
                    modifier = Modifier
                        .weight(1.25f)
                        .fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        HudMetricTile(
                            label = "Coolant",
                            value = tempText,
                            unit = "°C",
                            valueColor = tempColor,
                            valueSize = 26.sp,
                            modifier = Modifier.weight(1f).fillMaxHeight()
                        )
                        HudMetricTile(
                            label = "Economy",
                            value = mileageText,
                            unit = "km/L",
                            valueColor = colors.secondary,
                            valueSize = 26.sp,
                            modifier = Modifier.weight(1f).fillMaxHeight()
                        )
                        if (!snapshot.isRideModeSimplified) {
                            HudMetricTile(
                                label = "Range",
                                value = dteText,
                                unit = dteLabel,
                                valueColor = colors.ink,
                                valueSize = 24.sp,
                                modifier = Modifier.weight(1f).fillMaxHeight()
                            )
                        }
                    }

                    HudThrottleStrip(
                        throttlePct = snapshot.throttlePct,
                        powerKw = snapshot.derived.powerKw,
                        powerHp = snapshot.derived.powerHp,
                        torqueNm = snapshot.derived.torqueNm,
                        hasActiveStream = snapshot.hasActiveStream,
                        useKw = snapshot.config.powerUnitKw,
                        onTogglePowerUnit = onTogglePowerUnit
                    )
                }

                if (snapshot.config.showGForcePod && !snapshot.isRideModeSimplified) {
                    Surface(
                        modifier = Modifier
                            .weight(0.65f)
                            .fillMaxHeight(),
                        color = colors.surface,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, colors.hairlineBorder)
                    ) {
                        GForceFrictionPod(
                            sensorData = snapshot.sensorData,
                            dailyPeaks = snapshot.dailyPeaks,
                            onResetPeaks = onResetDailyPeaks,
                            compact = false,
                            modifier = Modifier.padding(6.dp)
                        )
                    }
                }
            }
        } else {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                SupersportTachDial(
                    snapshot = snapshot,
                    modifier = Modifier
                        .fillMaxWidth(0.90f)
                        .weight(1f, fill = false)
                        .aspectRatio(1.05f)
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    HudMetricTile(
                        label = "Coolant",
                        value = tempText,
                        unit = "°C",
                        valueColor = tempColor,
                        valueSize = 28.sp,
                        modifier = Modifier.weight(1f)
                    )
                    if (!snapshot.isRideModeSimplified) {
                        HudMetricTile(
                            label = "Economy",
                            value = mileageText,
                            unit = "km/L",
                            valueColor = colors.secondary,
                            valueSize = 28.sp,
                            modifier = Modifier.weight(1f)
                        )
                        HudMetricTile(
                            label = "Range",
                            value = dteText,
                            unit = dteLabel,
                            valueColor = colors.ink,
                            valueSize = 28.sp,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                HudThrottleStrip(
                    throttlePct = snapshot.throttlePct,
                    powerKw = snapshot.derived.powerKw,
                    powerHp = snapshot.derived.powerHp,
                    torqueNm = snapshot.derived.torqueNm,
                    hasActiveStream = snapshot.hasActiveStream,
                    useKw = snapshot.config.powerUnitKw,
                    onTogglePowerUnit = onTogglePowerUnit
                )

                if (snapshot.config.showGForcePod && !snapshot.isRideModeSimplified) {
                    GForceFrictionPod(
                        sensorData = snapshot.sensorData,
                        dailyPeaks = snapshot.dailyPeaks,
                        onResetPeaks = onResetDailyPeaks,
                        compact = true
                    )
                }
            }
        }
    }
}

@Composable
private fun SupersportTachDial(
    snapshot: HudSnapshot,
    modifier: Modifier = Modifier
) {
    val colors = LocalCockpitColors.current
    val maxScaleRpm = (snapshot.derived.redlineRpm + 1000).coerceAtLeast(9500).toFloat()
    val rawRpm = snapshot.rpm?.toFloat() ?: 0f
    val animRpm by animateFloatAsState(
        targetValue = rawRpm.coerceIn(0f, maxScaleRpm),
        animationSpec = tween(140),
        label = "apexRpm"
    )
    val rpmColor = rpmZoneColor(snapshot.rpm, snapshot.derived.shiftRpm, snapshot.derived.redlineRpm, colors)

    Box(
        modifier = modifier
            .liquidGlass(cornerRadius = 22.dp, tintColor = rpmColor)
            .bezelGlassSheen(
                tiltDeg = snapshot.sensorData.leanAngleDeg,
                tintColor = rpmColor,
                isDaylight = colors.isDaylight
            )
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(10.dp),
            contentAlignment = Alignment.Center
        ) {
            val dialDim = min(maxWidth, maxHeight)
            val isCompactDial = dialDim < 230.dp
            val speedFont = if (isCompactDial) 38.sp else 62.sp
            val rpmFont = if (isCompactDial) 12.sp else 16.sp
            val gearFont = if (isCompactDial) 10.sp else 12.sp

            Canvas(modifier = Modifier.fillMaxSize()) {
                val strokeWidth = size.minDimension * 0.082f
                val diameter = size.minDimension - strokeWidth * 1.5f
                val topLeft = Offset((size.width - diameter) / 2f, (size.height - diameter) / 2f)
                val arcSize = Size(diameter, diameter)
                val startAngle = 150f
                val totalSweep = 240f

                drawArc(
                    color = colors.surfaceVariant,
                    startAngle = startAngle,
                    sweepAngle = totalSweep,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                )

                val redStartFrac = ((snapshot.derived.redlineRpm - 400f) / maxScaleRpm).coerceIn(0.6f, 0.95f)
                drawArc(
                    color = colors.rpmRedline.copy(alpha = 0.28f),
                    startAngle = startAngle + redStartFrac * totalSweep,
                    sweepAngle = (1f - redStartFrac) * totalSweep,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokeWidth, cap = StrokeCap.Butt)
                )

                val sweepFrac = (animRpm / maxScaleRpm).coerceIn(0f, 1f)
                if (snapshot.rpm != null && sweepFrac > 0.005f) {
                    drawArc(
                        color = rpmColor,
                        startAngle = startAngle,
                        sweepAngle = totalSweep * sweepFrac,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                    )
                }

                val center = Offset(size.width / 2f, size.height / 2f)
                val outerR = diameter / 2f + strokeWidth * 0.50f
                val innerR = diameter / 2f - strokeWidth * 0.50f
                val tickSteps = (maxScaleRpm / 1000f).toInt()
                for (step in 0..tickSteps) {
                    val f = (step * 1000f / maxScaleRpm).coerceIn(0f, 1f)
                    val angleRad = Math.toRadians((startAngle + f * totalSweep).toDouble())
                    drawLine(
                        color = if (step * 1000 >= snapshot.derived.redlineRpm) colors.rpmRedline else colors.subInk,
                        start = Offset(
                            center.x + (innerR * cos(angleRad)).toFloat(),
                            center.y + (innerR * sin(angleRad)).toFloat()
                        ),
                        end = Offset(
                            center.x + (outerR * cos(angleRad)).toFloat(),
                            center.y + (outerR * sin(angleRad)).toFloat()
                        ),
                        strokeWidth = 2f
                    )
                }
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                val gearText = formatGearBadge(snapshot.gearState)
                val gearColor = if (snapshot.gearState is GearState.Gear) colors.accent else colors.subInk
                Box(
                    modifier = Modifier.liquidGlass(
                        cornerRadius = 8.dp,
                        borderColor = gearColor.copy(alpha = 0.55f),
                        tintColor = gearColor,
                        surfaceAlpha = if (colors.isDaylight) 0.90f else 0.24f
                    )
                ) {
                    Text(
                        text = "GEAR $gearText",
                        color = gearColor,
                        style = TextStyle(fontSize = gearFont, fontWeight = FontWeight.Black, letterSpacing = 1.sp).tabular(),
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }

                Spacer(modifier = Modifier.height(if (isCompactDial) 2.dp else 6.dp))

                Text(
                    text = snapshot.speedKmh?.toInt()?.toString() ?: "--",
                    color = if (snapshot.speedKmh != null) colors.ink else colors.dimInk,
                    style = TextStyle(fontSize = speedFont, fontWeight = FontWeight.Black, lineHeight = speedFont).tabular()
                )
                Text(
                    text = "KM/H",
                    color = colors.subInk,
                    fontSize = if (isCompactDial) 9.sp else 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.6.sp
                )

                Spacer(modifier = Modifier.height(if (isCompactDial) 2.dp else 6.dp))

                Text(
                    text = snapshot.rpm?.toInt()?.let { "$it RPM" } ?: "-- RPM",
                    color = rpmColor,
                    style = TextStyle(fontSize = rpmFont, fontWeight = FontWeight.ExtraBold).tabular()
                )
            }
        }
    }
}
