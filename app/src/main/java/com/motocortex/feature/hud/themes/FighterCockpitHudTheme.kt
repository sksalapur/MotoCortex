package com.motocortex.feature.hud.themes

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.motocortex.feature.hud.HudSnapshot
import com.motocortex.feature.hud.overlays.GForceFrictionPod
import com.motocortex.ui.theme.LocalCockpitColors
import com.motocortex.ui.theme.liquidGlass
import com.motocortex.ui.theme.tabular
import kotlin.math.abs

/**
 * Theme 3 — Fighter Cockpit:
 * Angular avionics HUD with artificial-horizon roll/G indicator, live kW/HP + Nm bars,
 * and sharp tactical boxed readouts.
 */
@Composable
fun FighterCockpitHudTheme(
    snapshot: HudSnapshot,
    onTogglePowerUnit: () -> Unit,
    onResetDailyPeaks: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalCockpitColors.current
    val rpmText = snapshot.rpm?.toInt()?.toString() ?: "--"
    val speedText = snapshot.speedKmh?.toInt()?.toString() ?: "--"
    val tempText = snapshot.coolantTempC?.toInt()?.let { "$it°C" } ?: "--"
    val mileageText = formatMileageDisplay(snapshot)
    val (dteText, _) = formatDteDisplay(snapshot)
    val gearText = formatGearBadge(snapshot.gearState)

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isLandscape = maxWidth > maxHeight
        if (isLandscape) {
            Row(
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ArtificialHorizonHud(
                    leanAngleDeg = snapshot.sensorData.leanAngleDeg,
                    longitudinalG = snapshot.sensorData.longitudinalG,
                    speedText = speedText,
                    gearText = gearText,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                )

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        AvionicsReadoutBox("RPM", rpmText, rpmZoneColor(snapshot.rpm, snapshot.derived.shiftRpm, snapshot.derived.redlineRpm, colors), Modifier.weight(1f), compact = true)
                        AvionicsReadoutBox("ECT", tempText, coolantZoneColor(snapshot.coolantTempC, snapshot.derived.warmUpTempC, colors), Modifier.weight(1f), compact = true)
                        if (!snapshot.isRideModeSimplified) {
                            AvionicsReadoutBox("KM/L", mileageText, colors.secondary, Modifier.weight(1f), compact = true)
                        }
                    }

                    PowerThrustBars(snapshot = snapshot, onTogglePowerUnit = onTogglePowerUnit, compact = true)

                    if (!snapshot.isRideModeSimplified) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            AvionicsReadoutBox(
                                "MAX L/R",
                                "${snapshot.dailyPeaks.maxLeftLeanDeg.toInt()}°/${snapshot.dailyPeaks.maxRightLeanDeg.toInt()}°",
                                colors.coldIce,
                                Modifier.weight(1f),
                                compact = true
                            )
                            AvionicsReadoutBox(
                                "PEAK G",
                                String.format(java.util.Locale.US, "%.2fg", maxOf(snapshot.dailyPeaks.peakBrakingG, snapshot.dailyPeaks.peakLateralG)),
                                colors.warn,
                                Modifier.weight(1f),
                                compact = true
                            )
                        }
                    }
                }
            }
        } else {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AvionicsReadoutBox("SPD KT/KMH", speedText, colors.ink, Modifier.weight(1f))
                    AvionicsReadoutBox("RPM", rpmText, rpmZoneColor(snapshot.rpm, snapshot.derived.shiftRpm, snapshot.derived.redlineRpm, colors), Modifier.weight(1f))
                    AvionicsReadoutBox("GEAR", gearText, colors.accent, Modifier.weight(0.75f))
                }

                ArtificialHorizonHud(
                    leanAngleDeg = snapshot.sensorData.leanAngleDeg,
                    longitudinalG = snapshot.sensorData.longitudinalG,
                    speedText = speedText,
                    gearText = gearText,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .aspectRatio(1.45f)
                )

                PowerThrustBars(snapshot = snapshot, onTogglePowerUnit = onTogglePowerUnit)

                if (!snapshot.isRideModeSimplified) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AvionicsReadoutBox("COOLANT", tempText, coolantZoneColor(snapshot.coolantTempC, snapshot.derived.warmUpTempC, colors), Modifier.weight(1f))
                        AvionicsReadoutBox("ECONOMY", "$mileageText km/L", colors.secondary, Modifier.weight(1f))
                        AvionicsReadoutBox("RANGE", "$dteText km", colors.ink, Modifier.weight(1f))
                    }

                    if (snapshot.config.showGForcePod) {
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
}

@Composable
private fun ArtificialHorizonHud(
    leanAngleDeg: Float,
    longitudinalG: Float,
    speedText: String,
    gearText: String,
    modifier: Modifier = Modifier
) {
    val colors = LocalCockpitColors.current
    Box(
        modifier = modifier.liquidGlass(
            cornerRadius = 10.dp,
            borderColor = colors.accent.copy(alpha = 0.45f)
        )
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val center = Offset(size.width / 2f, size.height / 2f)
                val pitchOffsetPx = (longitudinalG * size.height * 0.22f).coerceIn(-size.height * 0.3f, size.height * 0.3f)

                // Corner reticle brackets
                val b = 18f
                val m = 12f
                listOf(
                    Offset(m, m) to Offset(m + b, m),
                    Offset(m, m) to Offset(m, m + b),
                    Offset(size.width - m, m) to Offset(size.width - m - b, m),
                    Offset(size.width - m, m) to Offset(size.width - m, m + b),
                    Offset(m, size.height - m) to Offset(m + b, size.height - m),
                    Offset(m, size.height - m) to Offset(m, size.height - m - b),
                    Offset(size.width - m, size.height - m) to Offset(size.width - m - b, size.height - m),
                    Offset(size.width - m, size.height - m) to Offset(size.width - m, size.height - m - b)
                ).forEach { (s, e) ->
                    drawLine(color = colors.accent, start = s, end = e, strokeWidth = 2.5f)
                }

                // Rotating horizon bank line & pitch ladder
                rotate(degrees = -leanAngleDeg, pivot = center) {
                    val lineHalf = size.minDimension * 0.36f
                    val ladderGap = size.minDimension * 0.08f
                    drawLine(
                        color = colors.accent,
                        start = Offset(center.x - lineHalf, center.y + pitchOffsetPx),
                        end = Offset(center.x - ladderGap, center.y + pitchOffsetPx),
                        strokeWidth = 3f
                    )
                    drawLine(
                        color = colors.accent,
                        start = Offset(center.x + ladderGap, center.y + pitchOffsetPx),
                        end = Offset(center.x + lineHalf, center.y + pitchOffsetPx),
                        strokeWidth = 3f
                    )
                    // Upper/lower pitch reference bars
                    val subHalf = lineHalf * 0.45f
                    drawLine(
                        color = colors.accent.copy(alpha = 0.45f),
                        start = Offset(center.x - subHalf, center.y + pitchOffsetPx - size.height * 0.16f),
                        end = Offset(center.x + subHalf, center.y + pitchOffsetPx - size.height * 0.16f),
                        strokeWidth = 1.6f
                    )
                    drawLine(
                        color = colors.warn.copy(alpha = 0.45f),
                        start = Offset(center.x - subHalf, center.y + pitchOffsetPx + size.height * 0.16f),
                        end = Offset(center.x + subHalf, center.y + pitchOffsetPx + size.height * 0.16f),
                        strokeWidth = 1.6f
                    )
                }

                // Fixed aircraft/bike boresight reticle in center
                drawCircle(color = colors.warn, radius = 4f, center = center)
                drawLine(color = colors.warn, start = Offset(center.x - 16f, center.y), end = Offset(center.x - 6f, center.y), strokeWidth = 2f)
                drawLine(color = colors.warn, start = Offset(center.x + 6f, center.y), end = Offset(center.x + 16f, center.y), strokeWidth = 2f)
            }

            // Corner HUD telemetry overlays
            val bankDir = when {
                leanAngleDeg < -1f -> "L"
                leanAngleDeg > 1f -> "R"
                else -> ""
            }
            Text(
                text = "BANK ${String.format(java.util.Locale.US, "%.1f", abs(leanAngleDeg))}° $bankDir",
                color = colors.accent,
                style = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Bold).tabular(),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(16.dp)
            )
            Text(
                text = "G ${String.format(java.util.Locale.US, "%+.2f", longitudinalG)}g",
                color = colors.warn,
                style = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Bold).tabular(),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(16.dp)
            )
            Text(
                text = "$speedText km/h • G$gearText",
                color = colors.ink,
                style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Black).tabular(),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 12.dp)
            )
        }
    }
}

@Composable
private fun PowerThrustBars(
    snapshot: HudSnapshot,
    onTogglePowerUnit: () -> Unit,
    compact: Boolean = false
) {
    val colors = LocalCockpitColors.current
    val pwrFrac = if (snapshot.hasActiveStream) (snapshot.derived.powerKw / 16.0).coerceIn(0.0, 1.0).toFloat() else 0f
    val trqFrac = if (snapshot.hasActiveStream) (snapshot.derived.torqueNm / 22.0).coerceIn(0.0, 1.0).toFloat() else 0f

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .liquidGlass(cornerRadius = 10.dp)
            .clickable { onTogglePowerUnit() }
            .padding(horizontal = 12.dp, vertical = if (compact) 5.dp else 9.dp),
        verticalArrangement = Arrangement.spacedBy(if (compact) 3.dp else 6.dp)
    ) {
        AvionicsBarRow(
            label = if (snapshot.config.powerUnitKw) "POWER (kW)" else "POWER (HP)",
            valueText = if (!snapshot.hasActiveStream || snapshot.derived.powerKw <= 0.05) "--"
            else if (snapshot.config.powerUnitKw) String.format(java.util.Locale.US, "%.1f kW", snapshot.derived.powerKw)
            else String.format(java.util.Locale.US, "%.1f HP", snapshot.derived.powerHp),
            fraction = pwrFrac,
            color = colors.accent,
            compact = compact
        )
        AvionicsBarRow(
            label = "TORQUE",
            valueText = if (!snapshot.hasActiveStream || snapshot.derived.torqueNm <= 0.1) "--"
            else String.format(java.util.Locale.US, "%.1f Nm", snapshot.derived.torqueNm),
            fraction = trqFrac,
            color = colors.secondary,
            compact = compact
        )
    }
}

@Composable
private fun AvionicsBarRow(label: String, valueText: String, fraction: Float, color: Color, compact: Boolean = false) {
    val colors = LocalCockpitColors.current
    Column {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(text = label, color = colors.subInk, fontSize = if (compact) 9.sp else 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
            Text(text = valueText, color = color, style = TextStyle(fontSize = if (compact) 11.sp else 12.sp, fontWeight = FontWeight.Black).tabular())
        }
        Spacer(modifier = Modifier.height(if (compact) 2.dp else 3.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (compact) 4.dp else 6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(colors.surfaceVariant)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(3.dp))
                    .background(color)
            )
        }
    }
}

@Composable
private fun AvionicsReadoutBox(
    label: String,
    value: String,
    color: Color,
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    val colors = LocalCockpitColors.current
    Column(
        modifier = modifier
            .liquidGlass(cornerRadius = 8.dp)
            .padding(horizontal = if (compact) 8.dp else 10.dp, vertical = if (compact) 4.dp else 7.dp)
    ) {
        Text(text = label, color = colors.dimInk, fontSize = if (compact) 8.sp else 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, maxLines = 1)
        Spacer(modifier = Modifier.height(if (compact) 1.dp else 2.dp))
        Text(text = value, color = color, style = TextStyle(fontSize = if (compact) 15.sp else 20.sp, fontWeight = FontWeight.Black).tabular(), maxLines = 1)
    }
}
