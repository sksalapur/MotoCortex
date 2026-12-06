package com.motocortex.feature.hud.themes

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.motocortex.domain.metrics.GearState
import com.motocortex.domain.metrics.IgnitionState
import com.motocortex.feature.hud.HudSnapshot
import androidx.compose.foundation.layout.PaddingValues
import com.motocortex.ui.theme.CockpitColors
import com.motocortex.ui.theme.LiquidGlassSurface
import com.motocortex.ui.theme.LocalCockpitColors
import com.motocortex.ui.theme.tabular

@Composable
fun rpmZoneColor(rpm: Double?, shiftRpm: Int, redlineRpm: Int, colors: CockpitColors): Color {
    if (rpm == null) return colors.dimInk
    return when {
        rpm >= redlineRpm - 400 -> colors.rpmRedline
        rpm >= shiftRpm -> colors.rpmHigh
        rpm >= 2000 -> colors.rpmOptimal
        else -> colors.coldIce
    }
}

@Composable
fun coolantZoneColor(tempC: Double?, warmUpTempC: Double, colors: CockpitColors): Color {
    if (tempC == null) return colors.dimInk
    return when {
        tempC < warmUpTempC -> colors.coldIce
        tempC > 105.0 -> colors.danger
        tempC > 95.0 -> colors.warn
        else -> colors.secondary
    }
}

@Composable
fun HudMetricTile(
    label: String,
    value: String,
    unit: String,
    valueColor: Color,
    valueSize: TextUnit = 36.sp,
    cornerRadius: Dp = 14.dp,
    borderColor: Color? = null,
    verticalPadding: Dp = 10.dp,
    modifier: Modifier = Modifier
) {
    val colors = LocalCockpitColors.current
    LiquidGlassSurface(
        modifier = modifier,
        cornerRadius = cornerRadius,
        borderColor = borderColor,
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = verticalPadding)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = label.uppercase(),
                color = colors.dimInk,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.1.sp,
                maxLines = 1
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = value,
                color = valueColor,
                style = TextStyle(
                    fontSize = valueSize,
                    fontWeight = FontWeight.Black,
                    textAlign = TextAlign.Center
                ).tabular(),
                maxLines = 1
            )
            if (unit.isNotEmpty()) {
                Text(
                    text = unit,
                    color = colors.subInk,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
fun HudThrottleStrip(
    throttlePct: Double?,
    powerKw: Double,
    powerHp: Double,
    torqueNm: Double,
    hasActiveStream: Boolean,
    useKw: Boolean,
    onTogglePowerUnit: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalCockpitColors.current
    val frac = ((throttlePct ?: 0.0) / 100.0).coerceIn(0.0, 1.0).toFloat()
    val animFrac by animateFloatAsState(targetValue = frac, animationSpec = tween(140), label = "tps")
    val barColor by animateColorAsState(
        targetValue = when {
            throttlePct == null -> colors.dimInk
            frac < 0.45f -> colors.accent
            frac < 0.78f -> colors.secondary
            frac < 0.92f -> colors.warn
            else -> colors.danger
        },
        animationSpec = tween(180),
        label = "tpsCol"
    )

    LiquidGlassSurface(
        modifier = modifier.fillMaxWidth(),
        cornerRadius = 14.dp,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 9.dp)
    ) {
        Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "THROTTLE",
                        color = colors.subInk,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.1.sp
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = throttlePct?.let { String.format(java.util.Locale.US, "%.0f%%", it) } ?: "--%",
                        color = if (throttlePct != null) barColor else colors.dimInk,
                        style = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.ExtraBold).tabular()
                    )
                }

                // Interactive Power/Torque pill
                Surface(
                    modifier = Modifier.clickable { onTogglePowerUnit() },
                    color = colors.surfaceVariant,
                    shape = RoundedCornerShape(8.dp)
                ) {
                    val pwrStr = if (!hasActiveStream || powerKw <= 0.05) {
                        "-- kW  •  -- Nm"
                    } else if (useKw) {
                        "${String.format(java.util.Locale.US, "%.1f", powerKw)} kW  •  ${String.format(java.util.Locale.US, "%.1f", torqueNm)} Nm"
                    } else {
                        "${String.format(java.util.Locale.US, "%.1f", powerHp)} HP  •  ${String.format(java.util.Locale.US, "%.1f", torqueNm)} Nm"
                    }
                    Text(
                        text = pwrStr,
                        color = if (hasActiveStream && powerKw > 0.05) colors.accent else colors.dimInk,
                        style = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Bold).tabular(),
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(colors.surfaceVariant)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(animFrac)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(4.dp))
                        .background(barColor)
                )
            }
        }
    }

fun formatMileageDisplay(snapshot: HudSnapshot): String {
    return when {
        !snapshot.hasActiveStream -> "--"
        snapshot.ignitionState == IgnitionState.OFF -> "OFF"
        snapshot.isIdling -> "IDLE"
        snapshot.rollingKmL != null -> String.format(java.util.Locale.US, "%.1f", snapshot.rollingKmL)
        else -> "--"
    }
}

fun formatDteDisplay(snapshot: HudSnapshot): Pair<String, String> {
    val dte = snapshot.dteKm
    val stored = snapshot.storedDteKm
    return when {
        dte != null -> String.format(java.util.Locale.US, "%.0f", dte) to "km left"
        stored != null && stored > 0.0 -> "~${String.format(java.util.Locale.US, "%.0f", stored)}" to "km (stored)"
        else -> "--" to "km left"
    }
}

fun formatGearBadge(gearState: GearState): String = gearState.displayText()
