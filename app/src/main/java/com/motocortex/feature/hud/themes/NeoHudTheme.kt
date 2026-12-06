package com.motocortex.feature.hud.themes

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.motocortex.domain.metrics.GearState
import com.motocortex.domain.metrics.IgnitionState
import com.motocortex.feature.hud.HudSnapshot
import com.motocortex.feature.hud.overlays.GForceFrictionPod
import com.motocortex.ui.components.bezelGlassSheen
import com.motocortex.ui.theme.LocalCockpitColors
import com.motocortex.ui.theme.liquidGlass
import com.motocortex.ui.theme.tabular

/**
 * Theme 1 — MotoCortex Neo:
 * Segmented RPM LED scale + bold Gear tile + high-legibility 2x2 tabular telemetry grid +
 * Throttle/Power strip + toggleable G-Force/Max Lean pod.
 * Responsive across portrait phones and compact landscape handlebar mounts.
 */
@Composable
fun NeoHudTheme(
    snapshot: HudSnapshot,
    onTogglePowerUnit: () -> Unit,
    onResetDailyPeaks: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalCockpitColors.current
    val rpm = snapshot.rpm
    val shiftRpm = snapshot.derived.shiftRpm
    val redlineRpm = snapshot.derived.redlineRpm

    val rpmColorTarget = rpmZoneColor(rpm, shiftRpm, redlineRpm, colors)
    val rpmColor by animateColorAsState(rpmColorTarget, tween(220), label = "neoRpmCol")

    val speedText = snapshot.speedKmh?.toInt()?.toString() ?: "--"
    val tempText = snapshot.coolantTempC?.toInt()?.let { "$it°" } ?: "--"
    val tempColor = coolantZoneColor(snapshot.coolantTempC, snapshot.derived.warmUpTempC, colors)
    val mileageText = formatMileageDisplay(snapshot)
    val mileageColor = when {
        !snapshot.hasActiveStream -> colors.dimInk
        snapshot.isIdling || snapshot.ignitionState == IgnitionState.OFF -> colors.warn
        (snapshot.rollingKmL ?: 0.0) > 35.0 -> colors.secondary
        else -> colors.accent
    }
    val (dteText, dteLabel) = formatDteDisplay(snapshot)

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isLandscape = maxWidth > maxHeight
        if (isLandscape) {
            // 3-column wide landscape cockpit designed to fit cleanly inside ~220-260dp height
            Row(
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column(
                    modifier = Modifier
                        .weight(1.15f)
                        .fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    NeoRpmHeroCard(
                        snapshot = snapshot,
                        rpmColor = rpmColor,
                        compact = true,
                        modifier = Modifier.weight(1f)
                    )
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

                Column(
                    modifier = Modifier
                        .weight(1.1f)
                        .fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        HudMetricTile(
                            label = "Speed",
                            value = speedText,
                            unit = "km/h",
                            valueColor = if (snapshot.speedKmh != null) colors.ink else colors.dimInk,
                            valueSize = 24.sp,
                            verticalPadding = 3.dp,
                            modifier = Modifier.weight(1f).fillMaxHeight()
                        )
                        HudMetricTile(
                            label = "Coolant",
                            value = tempText,
                            unit = if (snapshot.derived.isColdEngine) "cold" else "°C",
                            valueColor = tempColor,
                            valueSize = 24.sp,
                            verticalPadding = 3.dp,
                            modifier = Modifier.weight(0.9f).fillMaxHeight()
                        )
                    }
                    if (!snapshot.isRideModeSimplified) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            HudMetricTile(
                                label = "Economy",
                                value = mileageText,
                                unit = "km/L",
                                valueColor = mileageColor,
                                valueSize = 22.sp,
                                verticalPadding = 3.dp,
                                modifier = Modifier.weight(1f).fillMaxHeight()
                            )
                            HudMetricTile(
                                label = "Range",
                                value = dteText,
                                unit = dteLabel,
                                valueColor = if (snapshot.dteKm != null && snapshot.dteKm!! < 35.0) colors.danger else colors.ink,
                                valueSize = 22.sp,
                                verticalPadding = 3.dp,
                                modifier = Modifier.weight(1f).fillMaxHeight()
                            )
                        }
                    }
                }

                if (snapshot.config.showGForcePod && !snapshot.isRideModeSimplified) {
                    Box(
                        modifier = Modifier
                            .weight(0.75f)
                            .fillMaxHeight()
                            .liquidGlass(cornerRadius = 14.dp)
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
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                NeoRpmHeroCard(snapshot = snapshot, rpmColor = rpmColor, compact = false)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    HudMetricTile(
                        label = "Speed",
                        value = speedText,
                        unit = "km/h",
                        valueColor = if (snapshot.speedKmh != null) colors.ink else colors.dimInk,
                        valueSize = 48.sp,
                        modifier = Modifier.weight(1.1f)
                    )
                    HudMetricTile(
                        label = if (snapshot.coolantTempC != null && snapshot.derived.isColdEngine) "Cold" else "Coolant",
                        value = tempText,
                        unit = "°C",
                        valueColor = tempColor,
                        valueSize = 42.sp,
                        modifier = Modifier.weight(0.9f)
                    )
                }

                if (!snapshot.isRideModeSimplified) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        HudMetricTile(
                            label = "Economy",
                            value = mileageText,
                            unit = "km/L",
                            valueColor = mileageColor,
                            valueSize = 32.sp,
                            modifier = Modifier.weight(1f)
                        )
                        HudMetricTile(
                            label = "Range",
                            value = dteText,
                            unit = dteLabel,
                            valueColor = when {
                                snapshot.dteKm == null -> colors.dimInk
                                snapshot.dteKm!! < 30.0 -> colors.danger
                                snapshot.dteKm!! < 80.0 -> colors.warn
                                else -> colors.ink
                            },
                            valueSize = 32.sp,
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
private fun NeoRpmHeroCard(
    snapshot: HudSnapshot,
    rpmColor: Color,
    compact: Boolean,
    modifier: Modifier = Modifier
) {
    val colors = LocalCockpitColors.current
    val rpm = snapshot.rpm
    val maxScaleRpm = (snapshot.derived.redlineRpm + 1000).coerceAtLeast(9000).toDouble()
    val segments = 24
    val litSegments = if (rpm != null) {
        ((rpm / maxScaleRpm) * segments).toInt().coerceIn(0, segments)
    } else 0

    Box(
        modifier = modifier
            .fillMaxWidth()
            .liquidGlass(cornerRadius = 16.dp, tintColor = rpmColor)
            .bezelGlassSheen(
                tiltDeg = snapshot.sensorData.leanAngleDeg,
                tintColor = rpmColor,
                isDaylight = colors.isDaylight
            )
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = if (compact) 8.dp else 12.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(2.5.dp)
            ) {
                for (i in 0 until segments) {
                    val segRpm = ((i + 1).toDouble() / segments) * maxScaleRpm
                    val isLit = i < litSegments
                    val segColor = when {
                        !isLit -> colors.surfaceVariant
                        segRpm >= snapshot.derived.redlineRpm - 400 -> colors.rpmRedline
                        segRpm >= snapshot.derived.shiftRpm -> colors.rpmHigh
                        segRpm >= 2000 -> colors.rpmOptimal
                        else -> colors.coldIce
                    }
                    val segHeight = if (i >= segments - 6) (if (compact) 9.dp else 14.dp) else (if (compact) 7.dp else 10.dp)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(segHeight)
                            .clip(RoundedCornerShape(2.dp))
                            .background(segColor)
                    )
                }
            }

            Spacer(modifier = Modifier.height(if (compact) 6.dp else 10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                Column {
                    val rpmText = when {
                        !snapshot.hasActiveStream -> "--"
                        snapshot.ignitionState == IgnitionState.OFF -> "OFF"
                        rpm != null -> rpm.toInt().toString()
                        else -> "--"
                    }
                    Text(
                        text = rpmText,
                        color = if (snapshot.ignitionState == IgnitionState.OFF) colors.warn else rpmColor,
                        style = TextStyle(
                            fontSize = if (compact) 38.sp else 54.sp,
                            fontWeight = FontWeight.Black,
                            lineHeight = if (compact) 38.sp else 54.sp
                        ).tabular()
                    )
                    Text(
                        text = if (snapshot.ignitionState == IgnitionState.OFF) "IGNITION OFF" else "ENGINE RPM",
                        color = colors.subInk,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.4.sp
                    )
                }

                val gearText = formatGearBadge(snapshot.gearState)
                val gearAccent = when (snapshot.gearState) {
                    is GearState.Gear -> colors.accent
                    is GearState.Neutral -> colors.secondary
                    else -> colors.dimInk
                }
                Box(
                    modifier = Modifier.liquidGlass(
                        cornerRadius = 12.dp,
                        borderColor = gearAccent.copy(alpha = 0.55f),
                        tintColor = gearAccent,
                        surfaceAlpha = if (colors.isDaylight) 0.90f else 0.24f
                    )
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = if (compact) 14.dp else 18.dp, vertical = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "GEAR",
                            color = colors.subInk,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.2.sp
                        )
                        Text(
                            text = gearText,
                            color = gearAccent,
                            style = TextStyle(
                                fontSize = if (compact) 28.sp else 36.sp,
                                fontWeight = FontWeight.Black,
                                lineHeight = if (compact) 30.sp else 38.sp
                            ).tabular()
                        )
                    }
                }
            }
        }
    }
}
