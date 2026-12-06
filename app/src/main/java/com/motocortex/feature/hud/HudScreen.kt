package com.motocortex.feature.hud

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.motocortex.core.bluetooth.ConnectionState
import com.motocortex.core.model.TelemetryState
import com.motocortex.domain.metrics.DerivedMetrics
import com.motocortex.domain.metrics.GearState
import com.motocortex.domain.metrics.IgnitionState
import com.motocortex.domain.trip.TripState
import com.motocortex.ui.theme.CoolantCold
import com.motocortex.ui.theme.CoolantHot
import com.motocortex.ui.theme.CoolantNormal
import com.motocortex.ui.theme.DarkBackground
import com.motocortex.ui.theme.PrimaryCyan
import com.motocortex.ui.theme.PrimaryCyanDim
import com.motocortex.ui.theme.RpmCold
import com.motocortex.ui.theme.RpmHigh
import com.motocortex.ui.theme.RpmOptimal
import com.motocortex.ui.theme.RpmRedline
import com.motocortex.ui.theme.StatusAmber
import com.motocortex.ui.theme.StatusGreen
import com.motocortex.ui.theme.StatusRed
import com.motocortex.ui.theme.SurfaceDark
import com.motocortex.ui.theme.TextDim
import com.motocortex.ui.theme.TextPrimary
import com.motocortex.ui.theme.TextSecondary

/**
 * Primary riding-mode HUD dashboard.
 *
 * Full-screen, high-contrast dark UI optimized for glanceability on a phone mount.
 * - Black background (#0A0A0A) — maximum contrast, minimum OLED burn-in
 * - Large numerics — readable from 40cm at arm's length
 * - Color-coded zones — RPM and coolant temp transition colors by range
 * - Connection status pill — top-left, tappable when disconnected
 * - No scrolling — everything visible without interaction
 */
@Composable
fun HudScreen(
    onNavigateToDevicePicker: () -> Unit = {},
    onNavigateToDetail: () -> Unit = {},
    onTripEnded: (tripId: String) -> Unit = {},
    viewModel: HudViewModel = hiltViewModel()
) {
    val connectionState by viewModel.connectionState.collectAsState()
    val telemetry by viewModel.telemetryState.collectAsState()
    val derived by viewModel.derivedMetrics.collectAsState()
    val tripState by viewModel.tripState.collectAsState()
    val sensorData by viewModel.sensorData.collectAsState()
    val dailyPeaks by viewModel.dailyPeaks.collectAsState()

    val hasActiveStream = connectionState is ConnectionState.Live ||
        connectionState is ConnectionState.Reconnecting
    val displayTelemetry = if (hasActiveStream) telemetry else TelemetryState()
    val displayVoltage = if (hasActiveStream) (derived.correctedBatteryVoltageV ?: telemetry.batteryVoltage) else null
    val displayKmL = if (hasActiveStream) derived.rollingKmL else null
    val displayIsIdling = hasActiveStream && derived.isIdling
    val displayIgnition = if (hasActiveStream) derived.ignitionState else IgnitionState.UNKNOWN
    val displayDte = if (hasActiveStream) derived.dteKm else null
    val displayGear = if (hasActiveStream) derived.currentGear else GearState.Uncalibrated

    // Auto-navigate to PostRideSummaryScreen when trip ends
    LaunchedEffect(tripState) {
        val ended = tripState as? TripState.Ended
        if (ended != null) {
            onTripEnded(ended.tripId)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(DarkBackground)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp)
                .padding(top = 8.dp, bottom = 4.dp)
        ) {
            // ── Top Bar: Connection Status + Voltage ────────────────
            TopStatusBar(
                connectionState = connectionState,
                voltage = displayVoltage,
                onStatusClick = onNavigateToDevicePicker
            )

            // ── Alert Banner ────────────────────────────────────────
            AlertBanner(
                alertFlow = viewModel.alerts,
                modifier = Modifier.padding(vertical = 4.dp)
            )

            Spacer(modifier = Modifier.height(4.dp))

            // ── Trip Recording Strip ────────────────────────────────
            val recording = tripState as? TripState.Recording
            if (recording != null) {
                TripRecordingStrip(recording = recording)
                Spacer(modifier = Modifier.height(4.dp))
            }

            // ── Main Content Area ───────────────────────────────────
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceEvenly
            ) {
                // RPM — largest element, center stage
                RpmDisplay(rpm = displayTelemetry.rpm, ignitionState = displayIgnition)

                // Speed + Coolant Temp — side by side
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SpeedDisplay(
                        speed = displayTelemetry.speedKmh,
                        modifier = Modifier.weight(1f)
                    )
                    CoolantTempDisplay(
                        tempC = displayTelemetry.coolantTempC,
                        modifier = Modifier.weight(1f)
                    )
                }

                // Mileage + DTE — side by side
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MileageDisplay(
                        instantKmL = displayKmL,
                        isIdling = displayIsIdling,
                        ignitionState = displayIgnition,
                        modifier = Modifier.weight(1f)
                    )
                    DteDisplay(
                        dteKm = displayDte,
                        storedDteKm = if (!hasActiveStream) derived.storedDteKm else null,
                        modifier = Modifier.weight(1f)
                    )
                }

                // Throttle Position — horizontal bar
                ThrottleBar(throttlePct = displayTelemetry.throttlePct)
            }

            Spacer(modifier = Modifier.height(4.dp))

            // ── Bottom: Info Strip + Trip FAB side by side ──────────
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Info strip takes remaining space — tappable → Engine Health
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clickable { onNavigateToDetail() }
                ) {
                    BottomInfoStrip(
                        telemetry = displayTelemetry,
                        derived = derived,
                        gearState = displayGear,
                        isLiveStream = hasActiveStream,
                        leanDeg = sensorData.leanAngleDeg,
                        maxLeftDeg = dailyPeaks.maxLeftLeanDeg,
                        maxRightDeg = dailyPeaks.maxRightLeanDeg
                    )
                }

                // Trip FAB — beside the strip, not overlapping
                val isRecording = tripState is TripState.Recording
                val context = LocalContext.current
                FloatingActionButton(
                    onClick = {
                        if (isRecording) {
                            viewModel.stopTrip()
                        } else if (connectionState is ConnectionState.Live) {
                            viewModel.startTrip()
                        } else {
                            android.widget.Toast.makeText(
                                context,
                                "Cannot start trip: ELM327 not connected",
                                android.widget.Toast.LENGTH_SHORT
                            ).show()
                        }
                    },
                    modifier = Modifier.size(48.dp),
                    containerColor = if (isRecording) StatusRed else PrimaryCyan,
                    contentColor = if (isRecording) TextPrimary else DarkBackground
                ) {
                    Text(
                        text = if (isRecording) "■" else "▶",
                        fontSize = if (isRecording) 16.sp else 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════
// Trip Recording Strip
// ═══════════════════════════════════════════════════════════════════════

@Composable
private fun TripRecordingStrip(recording: TripState.Recording) {
    val elapsedSec = (recording.elapsedMs / 1000).toInt()
    val hours = elapsedSec / 3600
    val minutes = (elapsedSec % 3600) / 60
    val seconds = elapsedSec % 60
    val timeStr = if (hours > 0) String.format("%d:%02d:%02d", hours, minutes, seconds)
                  else String.format("%02d:%02d", minutes, seconds)

    // Pulsing red dot
    val infiniteTransition = rememberInfiniteTransition(label = "recDot")
    val dotAlpha by infiniteTransition.animateFloat(
        initialValue = 0.3f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(600),
            repeatMode = RepeatMode.Reverse
        ),
        label = "dotAlpha"
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(StatusRed.copy(alpha = 0.1f), RoundedCornerShape(8.dp))
            .padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Recording indicator
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .alpha(dotAlpha)
                    .background(StatusRed)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = "REC",
                color = StatusRed,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = timeStr,
                color = TextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace
            )
        }

        // Distance + Fuel
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = "${String.format("%.1f", recording.distanceKm)} km",
                color = TextSecondary,
                fontSize = 12.sp,
                fontFamily = FontFamily.Monospace
            )
            Text(
                text = "${String.format("%.2f", recording.currentFuelL)} L",
                color = TextSecondary,
                fontSize = 12.sp,
                fontFamily = FontFamily.Monospace
            )
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════
// Top Status Bar
// ═══════════════════════════════════════════════════════════════════════

@Composable
private fun TopStatusBar(
    connectionState: ConnectionState,
    voltage: Double?,
    onStatusClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Connection status pill
        ConnectionPill(
            state = connectionState,
            onClick = onStatusClick
        )

        // Battery voltage
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "⚡",
                fontSize = 14.sp
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = voltage?.let { String.format("%.1fV", it) } ?: "--V",
                color = if (voltage != null && voltage < 12.0) StatusRed
                else if (voltage != null && voltage > 14.8) StatusAmber
                else TextPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace
            )
        }
    }
}

@Composable
private fun ConnectionPill(
    state: ConnectionState,
    onClick: () -> Unit
) {
    val (text, color, isPulsing) = when (state) {
        is ConnectionState.Disconnected -> Triple("Disconnected", StatusRed, false)
        is ConnectionState.Connecting -> Triple("Connecting…", StatusAmber, true)
        is ConnectionState.Initializing -> Triple("Init: ${state.step}", StatusAmber, true)
        is ConnectionState.Live -> Triple("Live", StatusGreen, false)
        is ConnectionState.Reconnecting ->
            Triple("Reconnecting (${state.attempt}/${state.maxAttempts})", StatusAmber, true)
        is ConnectionState.Error -> Triple("Error", StatusRed, false)
    }

    val animatedAlpha = if (isPulsing) {
        val transition = rememberInfiniteTransition(label = "pillPulse")
        val alpha by transition.animateFloat(
            initialValue = 1f,
            targetValue = 0.3f,
            animationSpec = infiniteRepeatable(
                animation = tween(600),
                repeatMode = RepeatMode.Reverse
            ),
            label = "pillAlpha"
        )
        alpha
    } else 1f

    val isClickable = state is ConnectionState.Disconnected || state is ConnectionState.Error

    Row(
        modifier = Modifier
            .background(color.copy(alpha = 0.15f), RoundedCornerShape(16.dp))
            .then(
                if (isClickable) Modifier.clickable { onClick() }
                else Modifier
            )
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .alpha(animatedAlpha),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = text,
            color = color,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

// ═══════════════════════════════════════════════════════════════════════
// RPM Display
// ═══════════════════════════════════════════════════════════════════════

@Composable
private fun RpmDisplay(rpm: Double?, ignitionState: IgnitionState = IgnitionState.UNKNOWN) {
    val displayRpm = if (ignitionState == IgnitionState.OFF) null else rpm
    val rpmInt = displayRpm?.toInt()
    val rpmColor = rpmColorForValue(displayRpm)
    val animatedColor by animateColorAsState(
        targetValue = rpmColor,
        animationSpec = tween(300),
        label = "rpmColor"
    )

    val displayText = when {
        ignitionState == IgnitionState.OFF -> "OFF"
        rpmInt != null -> rpmInt.toString()
        else -> "--"
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.padding(vertical = 8.dp)
    ) {
        Text(
            text = displayText,
            color = when {
                ignitionState == IgnitionState.OFF -> StatusAmber
                rpm != null -> animatedColor
                else -> TextDim
            },
            fontSize = 72.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            textAlign = TextAlign.Center,
            lineHeight = 72.sp
        )
        Text(
            text = if (ignitionState == IgnitionState.OFF) "IGNITION" else "RPM",
            color = when {
                ignitionState == IgnitionState.OFF -> StatusAmber.copy(alpha = 0.7f)
                rpm != null -> animatedColor.copy(alpha = 0.7f)
                else -> TextDim
            },
            fontSize = 16.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = 4.sp
        )
    }
}

/**
 * Returns the appropriate color for the given RPM value.
 * Smooth transitions between zones via [animateColorAsState] in the caller.
 */
private fun rpmColorForValue(rpm: Double?): Color {
    if (rpm == null) return TextDim
    return when {
        rpm < 2000 -> RpmCold
        rpm < 6000 -> RpmOptimal
        rpm < 8000 -> RpmHigh
        else -> RpmRedline
    }
}

// ═══════════════════════════════════════════════════════════════════════
// Speed Display
// ═══════════════════════════════════════════════════════════════════════

@Composable
private fun SpeedDisplay(speed: Double?, modifier: Modifier = Modifier) {
    MetricCard(
        value = speed?.toInt()?.toString() ?: "--",
        label = "km/h",
        valueColor = if (speed != null) TextPrimary else TextDim,
        valueFontSize = 48,
        modifier = modifier
    )
}

// ═══════════════════════════════════════════════════════════════════════
// Coolant Temp Display
// ═══════════════════════════════════════════════════════════════════════

@Composable
private fun CoolantTempDisplay(tempC: Double?, modifier: Modifier = Modifier) {
    val color = coolantColorForValue(tempC)
    val animatedColor by animateColorAsState(
        targetValue = color,
        animationSpec = tween(300),
        label = "coolantColor"
    )

    val subLabel = when {
        tempC == null -> "Engine"
        tempC < 60.0 -> "Warming Up"
        tempC > 100.0 -> "HOT!"
        else -> "Engine"
    }

    MetricCard(
        value = tempC?.toInt()?.let { "$it°" } ?: "--",
        label = subLabel,
        valueColor = if (tempC != null) animatedColor else TextDim,
        valueFontSize = 48,
        modifier = modifier
    )
}

private fun coolantColorForValue(tempC: Double?): Color {
    if (tempC == null) return TextDim
    return when {
        tempC < 60.0 -> CoolantCold
        tempC <= 100.0 -> CoolantNormal
        else -> CoolantHot
    }
}

// ═══════════════════════════════════════════════════════════════════════
// Metric Card (reusable)
// ═══════════════════════════════════════════════════════════════════════

@Composable
private fun MetricCard(
    value: String,
    label: String,
    valueColor: Color,
    valueFontSize: Int,
    modifier: Modifier = Modifier
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier
            .background(SurfaceDark, RoundedCornerShape(16.dp))
            .heightIn(min = 100.dp)
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Text(
            text = value,
            color = valueColor,
            fontSize = valueFontSize.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            textAlign = TextAlign.Center,
            maxLines = 1
        )
        Text(
            text = label,
            color = TextSecondary,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1
        )
    }
}

// ═══════════════════════════════════════════════════════════════════════
// Throttle Bar
// ═══════════════════════════════════════════════════════════════════════

@Composable
private fun ThrottleBar(throttlePct: Double?) {
    val fraction = ((throttlePct ?: 0.0) / 100.0).coerceIn(0.0, 1.0).toFloat()
    val animatedFraction by animateFloatAsState(
        targetValue = fraction,
        animationSpec = tween(150),
        label = "throttleFill"
    )

    val barColor = when {
        fraction < 0.4f -> PrimaryCyan
        fraction < 0.7f -> StatusGreen
        fraction < 0.9f -> StatusAmber
        else -> StatusRed
    }
    val animatedBarColor by animateColorAsState(
        targetValue = barColor,
        animationSpec = tween(200),
        label = "throttleColor"
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Label + value
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Throttle",
                color = TextSecondary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = throttlePct?.let { String.format("%.0f%%", it) } ?: "--%",
                color = if (throttlePct != null) animatedBarColor else TextDim,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace
            )
        }

        Spacer(modifier = Modifier.height(4.dp))

        // Horizontal fill bar
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(12.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(SurfaceDark)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(animatedFraction)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(6.dp))
                    .background(animatedBarColor)
            )
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════
// Mileage & DTE Displays
// ═══════════════════════════════════════════════════════════════════════

@Composable
private fun MileageDisplay(
    instantKmL: Double?,
    isIdling: Boolean,
    ignitionState: IgnitionState = IgnitionState.UNKNOWN,
    modifier: Modifier = Modifier
) {
    val displayValue = when {
        ignitionState == IgnitionState.OFF -> "Ign Off"
        isIdling -> "Idling"
        instantKmL != null -> String.format("%.1f", instantKmL)
        else -> "--"
    }
    MetricCard(
        value = displayValue,
        label = "km/L",
        valueColor = when {
            ignitionState == IgnitionState.OFF -> StatusAmber
            isIdling -> StatusAmber
            instantKmL != null && instantKmL > 35.0 -> StatusGreen
            instantKmL != null -> PrimaryCyan
            else -> TextDim
        },
        valueFontSize = 36,
        modifier = modifier
    )
}

@Composable
private fun DteDisplay(
    dteKm: Double?,
    storedDteKm: Double? = null,
    modifier: Modifier = Modifier
) {
    val displayVal = when {
        dteKm != null -> String.format("%.0f", dteKm)
        storedDteKm != null && storedDteKm > 0.0 -> "~${String.format("%.0f", storedDteKm)}"
        else -> "--"
    }
    val subLabel = when {
        dteKm != null -> "km left"
        storedDteKm != null && storedDteKm > 0.0 -> "km (stored)"
        else -> "km left"
    }
    MetricCard(
        value = displayVal,
        label = subLabel,
        valueColor = when {
            dteKm == null -> TextDim
            dteKm < 30.0 -> StatusRed
            dteKm < 80.0 -> StatusAmber
            else -> TextSecondary
        },
        valueFontSize = 36,
        modifier = modifier
    )
}

// ═══════════════════════════════════════════════════════════════════════
// Bottom Info Strip
// ═══════════════════════════════════════════════════════════════════════

@Composable
private fun BottomInfoStrip(
    telemetry: TelemetryState,
    derived: DerivedMetrics,
    gearState: GearState,
    isLiveStream: Boolean,
    leanDeg: Float,
    maxLeftDeg: Float,
    maxRightDeg: Float
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(SurfaceDark, RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
    ) {
        InfoChip(
            label = "Pwr",
            value = if (isLiveStream && derived.powerKw > 0.05) {
                String.format("%.1fkW", derived.powerKw)
            } else {
                telemetry.engineLoadPct?.let { String.format("%.0f%%", it) } ?: "--"
            }
        )
        InfoDivider()
        InfoChip(
            label = "Lean",
            value = String.format("%.0f°", kotlin.math.abs(leanDeg))
        )
        InfoDivider()
        InfoChip(
            label = "Gear",
            value = gearState.displayText()
        )
    }
}

@Composable
private fun InfoChip(label: String, value: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = "$label:",
            color = TextDim,
            fontSize = 12.sp
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = value,
            color = TextSecondary,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace
        )
    }
}

@Composable
private fun InfoDivider() {
    Box(
        modifier = Modifier
            .width(1.dp)
            .height(16.dp)
            .background(TextDim.copy(alpha = 0.3f))
    )
}
