package com.motocortex.feature.health

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.motocortex.core.model.TelemetryState
import com.motocortex.ui.theme.DarkBackground
import com.motocortex.ui.theme.PrimaryCyan
import com.motocortex.ui.theme.StatusAmber
import com.motocortex.ui.theme.StatusGreen
import com.motocortex.ui.theme.StatusRed
import com.motocortex.ui.theme.SurfaceDark
import com.motocortex.ui.theme.TextDim
import com.motocortex.ui.theme.TextPrimary
import com.motocortex.ui.theme.TextSecondary

/**
 * Engine Health detail screen.
 *
 * Shows ALL live OBD-II telemetry values in a scrollable card layout.
 * Each row shows: label | value | unit | status indicator (green/amber/red).
 */
@Composable
fun EngineHealthScreen(
    onBack: () -> Unit = {},
    viewModel: EngineHealthViewModel = hiltViewModel()
) {
    val telemetry by viewModel.telemetryState.collectAsState()
    val derived by viewModel.derivedMetrics.collectAsState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DarkBackground)
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        Text(
            text = "Engine Health",
            color = TextPrimary,
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold
        )
        Text(text = "Live OBD-II telemetry", color = TextDim, fontSize = 12.sp)

        Spacer(modifier = Modifier.height(16.dp))

        // ── RPM & Speed ───────────────────────────────────────────────
        HealthSection("Powertrain") {
            HealthRow(
                label = "Engine RPM",
                value = telemetry.rpm?.let { String.format("%.0f", it) } ?: "–",
                unit = "rpm",
                status = rpmStatus(telemetry.rpm),
                rawValue = telemetry.rpm,
                minLimit = 0.0,
                maxLimit = 10000.0
            )
            HealthRow(
                label = "Vehicle Speed",
                value = telemetry.speedKmh?.let { String.format("%.0f", it) } ?: "–",
                unit = "km/h",
                status = HealthStatus.OK,
                rawValue = telemetry.speedKmh,
                minLimit = 0.0,
                maxLimit = 180.0
            )
            HealthRow(
                label = "Throttle Position",
                value = telemetry.throttlePct?.let { String.format("%.1f", it) } ?: "–",
                unit = "%",
                status = HealthStatus.OK,
                rawValue = telemetry.throttlePct,
                minLimit = 0.0,
                maxLimit = 100.0
            )
            HealthRow(
                label = "Engine Load",
                value = telemetry.engineLoadPct?.let { String.format("%.1f", it) } ?: "–",
                unit = "%",
                status = loadStatus(telemetry.engineLoadPct),
                rawValue = telemetry.engineLoadPct,
                minLimit = 0.0,
                maxLimit = 100.0
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        // ── Temperatures ─────────────────────────────────────────────
        HealthSection("Temperatures") {
            HealthRow(
                label = "Coolant Temp",
                value = telemetry.coolantTempC?.let { String.format("%.0f", it) } ?: "–",
                unit = "°C",
                status = coolantStatus(telemetry.coolantTempC),
                rawValue = telemetry.coolantTempC,
                minLimit = 20.0,
                maxLimit = 120.0
            )
            HealthRow(
                label = "Intake Air Temp",
                value = telemetry.intakeAirTempC?.let { String.format("%.0f", it) } ?: "–",
                unit = "°C",
                status = intakeStatus(telemetry.intakeAirTempC),
                rawValue = telemetry.intakeAirTempC,
                minLimit = 10.0,
                maxLimit = 80.0
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        // ── Fuel System ───────────────────────────────────────────────
        HealthSection("Fuel System") {
            HealthRow(
                label = "Short Term Fuel Trim",
                value = telemetry.stftPct?.let { String.format("%+.1f", it) } ?: "–",
                unit = "%",
                status = fuelTrimStatus(telemetry.stftPct),
                rawValue = telemetry.stftPct,
                minLimit = -25.0,
                maxLimit = 25.0,
                centerZero = true
            )
            HealthRow(
                label = "Long Term Fuel Trim",
                value = telemetry.ltftPct?.let { String.format("%+.1f", it) } ?: "–",
                unit = "%",
                status = fuelTrimStatus(telemetry.ltftPct),
                rawValue = telemetry.ltftPct,
                minLimit = -25.0,
                maxLimit = 25.0,
                centerZero = true
            )
            HealthRow(
                label = "O₂ Sensor Voltage",
                value = telemetry.o2Voltage?.let { String.format("%.3f", it) } ?: "–",
                unit = "V",
                status = o2Status(telemetry.o2Voltage),
                rawValue = telemetry.o2Voltage,
                minLimit = 0.0,
                maxLimit = 1.0
            )
            HealthRow(
                label = "Fuel Economy (Inst.)",
                value = derived.instantKmL?.let { String.format("%.1f", it) } ?: "–",
                unit = "km/L",
                status = HealthStatus.OK,
                rawValue = derived.instantKmL,
                minLimit = 0.0,
                maxLimit = 80.0
            )
            HealthRow(
                label = "Estimated Tank Level",
                value = derived.remainingFuelL?.let { String.format("%.2f", it) } ?: "–",
                unit = "L",
                status = HealthStatus.OK,
                rawValue = derived.remainingFuelL,
                minLimit = 0.0,
                maxLimit = 20.0
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        // ── Power & Torque Output ─────────────────────────────────────
        HealthSection("Estimated Output") {
            HealthRow(
                label = "Brake Power",
                value = if (derived.powerKw > 0.05) String.format("%.1f", derived.powerKw) else "–",
                unit = "kW (${String.format("%.1f", derived.powerHp)} HP)",
                status = HealthStatus.OK,
                rawValue = if (derived.powerKw > 0.0) derived.powerKw else null,
                minLimit = 0.0,
                maxLimit = 30.0
            )
            HealthRow(
                label = "Engine Torque",
                value = if (derived.torqueNm > 0.1) String.format("%.1f", derived.torqueNm) else "–",
                unit = "Nm",
                status = HealthStatus.OK,
                rawValue = if (derived.torqueNm > 0.0) derived.torqueNm else null,
                minLimit = 0.0,
                maxLimit = 35.0
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        // ── Ignition & Air ────────────────────────────────────────────
        HealthSection("Ignition & Air") {
            HealthRow(
                label = "Timing Advance",
                value = telemetry.timingAdvanceDeg?.let { String.format("%.1f", it) } ?: "–",
                unit = "° BTDC",
                status = HealthStatus.OK,
                rawValue = telemetry.timingAdvanceDeg,
                minLimit = -20.0,
                maxLimit = 60.0,
                centerZero = true
            )
            HealthRow(
                label = "MAP Sensor",
                value = telemetry.mapKpa?.let { String.format("%.1f", it) } ?: "–",
                unit = "kPa",
                status = HealthStatus.OK,
                rawValue = telemetry.mapKpa,
                minLimit = 0.0,
                maxLimit = 120.0
            )
            HealthRow(
                label = "MAF Rate",
                value = telemetry.mafGps?.let { String.format("%.2f", it) } ?: "–",
                unit = "g/s",
                status = HealthStatus.OK,
                rawValue = telemetry.mafGps,
                minLimit = 0.0,
                maxLimit = 100.0
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        // ── Electrical ────────────────────────────────────────────────
        val correctedVoltage = derived.correctedBatteryVoltageV ?: telemetry.batteryVoltage
        HealthSection("Electrical") {
            HealthRow(
                label = "Battery Voltage (Calibrated)",
                value = correctedVoltage?.let { String.format("%.2f", it) } ?: "–",
                unit = "V",
                status = batteryStatus(correctedVoltage),
                rawValue = correctedVoltage,
                minLimit = 10.0,
                maxLimit = 16.0
            )
            HealthRow(
                label = "ECU Voltage (PID 0142)",
                value = derived.ecuVoltageV?.let { String.format("%.2f", it) } ?: "–",
                unit = "V",
                status = batteryStatus(derived.ecuVoltageV),
                rawValue = derived.ecuVoltageV,
                minLimit = 10.0,
                maxLimit = 16.0
            )
            HealthRow(
                label = "Wiring Voltage Delta",
                value = derived.wiringVoltageDeltaV?.let { String.format("%+.2f", it) } ?: "–",
                unit = "V",
                status = when {
                    derived.wiringVoltageDeltaV == null -> HealthStatus.UNKNOWN
                    kotlin.math.abs(derived.wiringVoltageDeltaV!!) > 0.6 -> HealthStatus.WARN
                    else -> HealthStatus.OK
                },
                rawValue = derived.wiringVoltageDeltaV,
                minLimit = -1.5,
                maxLimit = 1.5,
                centerZero = true
            )
        }

        Spacer(modifier = Modifier.height(80.dp))
    }
}

// ── Section & Row Composables ────────────────────────────────────────

@Composable
private fun HealthSection(title: String, content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(SurfaceDark, RoundedCornerShape(16.dp))
            .padding(16.dp)
    ) {
        Text(
            text = title.uppercase(),
            color = PrimaryCyan,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.5.sp
        )
        Spacer(modifier = Modifier.height(10.dp))
        content()
    }
}

@Composable
private fun HealthRow(
    label: String,
    value: String,
    unit: String,
    status: HealthStatus,
    rawValue: Double?,
    minLimit: Double,
    maxLimit: Double,
    centerZero: Boolean = false
) {
    val statusColor = when (status) {
        HealthStatus.OK -> StatusGreen
        HealthStatus.WARN -> StatusAmber
        HealthStatus.CRITICAL -> StatusRed
        HealthStatus.UNKNOWN -> TextDim
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Status dot + label
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                androidx.compose.foundation.layout.Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(statusColor)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(text = label, color = TextSecondary, fontSize = 13.sp)
            }

            // Value + unit
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = value,
                    color = statusColor,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                )
                if (unit.isNotEmpty()) {
                    Spacer(modifier = Modifier.width(3.dp))
                    Text(text = unit, color = TextDim, fontSize = 10.sp)
                }
            }
        }
        
        // Visual Slider
        Spacer(modifier = Modifier.height(6.dp))
        androidx.compose.foundation.layout.Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(SurfaceDark.copy(alpha = 0.5f)) // Track background
        ) {
            // Center tick mark if centerZero is true
            if (centerZero) {
                androidx.compose.foundation.layout.Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .width(2.dp)
                        .height(6.dp)
                        .background(TextDim)
                )
            }
            
            if (rawValue != null) {
                val fraction = if (centerZero) {
                    val range = maxLimit - minLimit
                    if (range == 0.0) 0.5f else ((rawValue - minLimit) / range).toFloat().coerceIn(0f, 1f)
                } else {
                    val range = maxLimit - minLimit
                    if (range == 0.0) 0f else ((rawValue - minLimit) / range).toFloat().coerceIn(0f, 1f)
                }
                
                if (centerZero) {
                    // Fill from center to the fraction
                    val fillWidth = Math.abs(fraction - 0.5f) * 2f
                    val alignment = if (fraction < 0.5f) Alignment.CenterEnd else Alignment.CenterStart
                    
                    Row(modifier = Modifier.fillMaxSize()) {
                        if (fraction < 0.5f) {
                            // Left side fill
                            androidx.compose.foundation.layout.Box(modifier = Modifier.weight(0.5f).height(6.dp), contentAlignment = Alignment.CenterEnd) {
                                androidx.compose.foundation.layout.Box(
                                    modifier = Modifier
                                        .fillMaxWidth(fillWidth)
                                        .height(6.dp)
                                        .background(statusColor)
                                )
                            }
                            androidx.compose.foundation.layout.Box(modifier = Modifier.weight(0.5f).height(6.dp))
                        } else {
                            // Right side fill
                            androidx.compose.foundation.layout.Box(modifier = Modifier.weight(0.5f).height(6.dp))
                            androidx.compose.foundation.layout.Box(modifier = Modifier.weight(0.5f).height(6.dp), contentAlignment = Alignment.CenterStart) {
                                androidx.compose.foundation.layout.Box(
                                    modifier = Modifier
                                        .fillMaxWidth(fillWidth)
                                        .height(6.dp)
                                        .background(statusColor)
                                )
                            }
                        }
                    }
                } else {
                    // Standard left-to-right fill
                    androidx.compose.foundation.layout.Box(
                        modifier = Modifier
                            .fillMaxWidth(fraction)
                            .height(6.dp)
                            .background(statusColor)
                    )
                }
            }
        }
    }
}

// ── Status helpers ───────────────────────────────────────────────────

enum class HealthStatus { OK, WARN, CRITICAL, UNKNOWN }

private fun rpmStatus(rpm: Double?) = when {
    rpm == null -> HealthStatus.UNKNOWN
    rpm > 7000 -> HealthStatus.CRITICAL
    rpm > 5500 -> HealthStatus.WARN
    else -> HealthStatus.OK
}

private fun coolantStatus(temp: Double?) = when {
    temp == null -> HealthStatus.UNKNOWN
    temp > 105 -> HealthStatus.CRITICAL
    temp > 90 -> HealthStatus.WARN
    temp < 40 -> HealthStatus.WARN   // Cold engine
    else -> HealthStatus.OK
}

private fun intakeStatus(temp: Double?) = when {
    temp == null -> HealthStatus.UNKNOWN
    temp > 60 -> HealthStatus.WARN
    else -> HealthStatus.OK
}

private fun loadStatus(load: Double?) = when {
    load == null -> HealthStatus.UNKNOWN
    load > 90 -> HealthStatus.CRITICAL
    load > 75 -> HealthStatus.WARN
    else -> HealthStatus.OK
}

private fun fuelTrimStatus(trim: Double?) = when {
    trim == null -> HealthStatus.UNKNOWN
    trim < -15 || trim > 15 -> HealthStatus.CRITICAL
    trim < -10 || trim > 10 -> HealthStatus.WARN
    else -> HealthStatus.OK
}

private fun o2Status(voltage: Double?) = when {
    voltage == null -> HealthStatus.UNKNOWN
    voltage < 0.1 || voltage > 0.95 -> HealthStatus.WARN
    else -> HealthStatus.OK
}

private fun batteryStatus(v: Double?) = when {
    v == null -> HealthStatus.UNKNOWN
    v < 11.5 -> HealthStatus.CRITICAL
    v < 12.2 -> HealthStatus.WARN
    else -> HealthStatus.OK
}
