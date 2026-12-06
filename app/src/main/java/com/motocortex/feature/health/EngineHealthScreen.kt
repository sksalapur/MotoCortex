package com.motocortex.feature.health

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.motocortex.ui.components.CockpitCard
import com.motocortex.ui.components.CockpitPageHeader
import com.motocortex.ui.components.CockpitSectionHeader
import com.motocortex.ui.theme.LocalCockpitColors
import com.motocortex.ui.theme.tabular
import java.util.Locale
import kotlin.math.abs

/**
 * Engine Health detail screen displaying live ECU parameters, Speed-Density
 * fuel & tank estimates, live kW/HP/Torque output, and ATRV vs PID 0142 voltage delta.
 */
@Composable
fun EngineHealthScreen(
    onBack: () -> Unit = {},
    viewModel: EngineHealthViewModel = hiltViewModel()
) {
    val colors = LocalCockpitColors.current
    val telemetry by viewModel.telemetryState.collectAsState()
    val derived by viewModel.derivedMetrics.collectAsState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas)
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        CockpitPageHeader(
            title = "Engine Health",
            subtitle = "Real-time ECU sensors & derived powertrain output",
            onBack = onBack
        )

        CockpitSectionHeader("Powertrain")
        Spacer(modifier = Modifier.height(8.dp))
        CockpitCard(modifier = Modifier.fillMaxWidth()) {
            HealthRow(
                label = "Engine RPM",
                value = telemetry.rpm?.let { String.format(Locale.US, "%.0f", it) } ?: "--",
                unit = "rpm",
                status = rpmStatus(telemetry.rpm),
                rawValue = telemetry.rpm,
                minLimit = 0.0,
                maxLimit = 10000.0
            )
            HealthRow(
                label = "Vehicle Speed",
                value = telemetry.speedKmh?.let { String.format(Locale.US, "%.0f", it) } ?: "--",
                unit = "km/h",
                status = if (telemetry.speedKmh != null) HealthStatus.OK else HealthStatus.UNKNOWN,
                rawValue = telemetry.speedKmh,
                minLimit = 0.0,
                maxLimit = 160.0
            )
            HealthRow(
                label = "Throttle (Calibrated)",
                value = telemetry.throttlePct?.let { String.format(Locale.US, "%.1f", it) } ?: "--",
                unit = "%",
                status = if (telemetry.throttlePct != null) HealthStatus.OK else HealthStatus.UNKNOWN,
                rawValue = telemetry.throttlePct,
                minLimit = 0.0,
                maxLimit = 100.0
            )
            HealthRow(
                label = "Engine Load",
                value = telemetry.engineLoadPct?.let { String.format(Locale.US, "%.1f", it) } ?: "--",
                unit = "%",
                status = loadStatus(telemetry.engineLoadPct),
                rawValue = telemetry.engineLoadPct,
                minLimit = 0.0,
                maxLimit = 100.0
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        CockpitSectionHeader("Estimated Output")
        Spacer(modifier = Modifier.height(8.dp))
        CockpitCard(modifier = Modifier.fillMaxWidth()) {
            HealthRow(
                label = "Brake Power",
                value = if (derived.powerKw > 0.05) String.format(Locale.US, "%.1f", derived.powerKw) else "--",
                unit = "kW (${String.format(Locale.US, "%.1f", derived.powerHp)} HP)",
                status = if (derived.powerKw > 0.05) HealthStatus.OK else HealthStatus.UNKNOWN,
                rawValue = if (derived.powerKw > 0.0) derived.powerKw else null,
                minLimit = 0.0,
                maxLimit = 22.0
            )
            HealthRow(
                label = "Engine Torque",
                value = if (derived.torqueNm > 0.1) String.format(Locale.US, "%.1f", derived.torqueNm) else "--",
                unit = "Nm",
                status = if (derived.torqueNm > 0.1) HealthStatus.OK else HealthStatus.UNKNOWN,
                rawValue = if (derived.torqueNm > 0.0) derived.torqueNm else null,
                minLimit = 0.0,
                maxLimit = 30.0
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        CockpitSectionHeader("Temperatures")
        Spacer(modifier = Modifier.height(8.dp))
        CockpitCard(modifier = Modifier.fillMaxWidth()) {
            HealthRow(
                label = "Coolant Temp",
                value = telemetry.coolantTempC?.let { String.format(Locale.US, "%.0f", it) } ?: "--",
                unit = "°C",
                status = coolantStatus(telemetry.coolantTempC),
                rawValue = telemetry.coolantTempC,
                minLimit = 20.0,
                maxLimit = 120.0
            )
            HealthRow(
                label = "Intake Air Temp",
                value = telemetry.intakeAirTempC?.let { String.format(Locale.US, "%.0f", it) } ?: "--",
                unit = "°C",
                status = intakeStatus(telemetry.intakeAirTempC),
                rawValue = telemetry.intakeAirTempC,
                minLimit = 10.0,
                maxLimit = 80.0
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        CockpitSectionHeader("Fuel & Air (${derived.airflowSource.name})")
        Spacer(modifier = Modifier.height(8.dp))
        CockpitCard(modifier = Modifier.fillMaxWidth()) {
            HealthRow(
                label = "Short Term Fuel Trim",
                value = telemetry.stftPct?.let { String.format(Locale.US, "%+.1f", it) } ?: "--",
                unit = "%",
                status = fuelTrimStatus(telemetry.stftPct),
                rawValue = telemetry.stftPct,
                minLimit = -25.0,
                maxLimit = 25.0,
                centerZero = true
            )
            HealthRow(
                label = "Long Term Fuel Trim",
                value = telemetry.ltftPct?.let { String.format(Locale.US, "%+.1f", it) } ?: "--",
                unit = "%",
                status = fuelTrimStatus(telemetry.ltftPct),
                rawValue = telemetry.ltftPct,
                minLimit = -25.0,
                maxLimit = 25.0,
                centerZero = true
            )
            HealthRow(
                label = "O₂ Sensor Voltage",
                value = telemetry.o2Voltage?.let { String.format(Locale.US, "%.3f", it) } ?: "--",
                unit = "V",
                status = o2Status(telemetry.o2Voltage),
                rawValue = telemetry.o2Voltage,
                minLimit = 0.0,
                maxLimit = 1.0
            )
            HealthRow(
                label = "Timing Advance",
                value = telemetry.timingAdvanceDeg?.let { String.format(Locale.US, "%.1f", it) } ?: "--",
                unit = "° BTDC",
                status = if (telemetry.timingAdvanceDeg != null) HealthStatus.OK else HealthStatus.UNKNOWN,
                rawValue = telemetry.timingAdvanceDeg,
                minLimit = -20.0,
                maxLimit = 60.0,
                centerZero = true
            )
            HealthRow(
                label = "MAP / MAF",
                value = telemetry.mapKpa?.let { String.format(Locale.US, "%.0f kPa", it) } ?: "--",
                unit = telemetry.mafGps?.let { "${String.format(Locale.US, "%.2f", it)} g/s" } ?: "",
                status = if (telemetry.mapKpa != null || telemetry.mafGps != null) HealthStatus.OK else HealthStatus.UNKNOWN,
                rawValue = telemetry.mapKpa,
                minLimit = 0.0,
                maxLimit = 120.0
            )
            HealthRow(
                label = "Estimated Tank Level",
                value = derived.remainingFuelL?.let { String.format(Locale.US, "%.2f", it) } ?: "--",
                unit = "L",
                status = if (derived.remainingFuelL != null) HealthStatus.OK else HealthStatus.UNKNOWN,
                rawValue = derived.remainingFuelL,
                minLimit = 0.0,
                maxLimit = 20.0
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        val correctedVoltage = derived.correctedBatteryVoltageV ?: telemetry.batteryVoltage
        CockpitSectionHeader("Electrical & Harness Check")
        Spacer(modifier = Modifier.height(8.dp))
        CockpitCard(modifier = Modifier.fillMaxWidth()) {
            HealthRow(
                label = "Battery (Calibrated)",
                value = correctedVoltage?.let { String.format(Locale.US, "%.2f", it) } ?: "--",
                unit = "V",
                status = batteryStatus(correctedVoltage),
                rawValue = correctedVoltage,
                minLimit = 10.0,
                maxLimit = 16.0
            )
            HealthRow(
                label = "ECU Voltage (PID 0142)",
                value = derived.ecuVoltageV?.let { String.format(Locale.US, "%.2f", it) } ?: "--",
                unit = "V",
                status = batteryStatus(derived.ecuVoltageV),
                rawValue = derived.ecuVoltageV,
                minLimit = 10.0,
                maxLimit = 16.0
            )
            HealthRow(
                label = "Wiring Voltage Delta",
                value = derived.wiringVoltageDeltaV?.let { String.format(Locale.US, "%+.2f", it) } ?: "--",
                unit = "V",
                status = when {
                    derived.wiringVoltageDeltaV == null -> HealthStatus.UNKNOWN
                    abs(derived.wiringVoltageDeltaV!!) > 0.6 -> HealthStatus.WARN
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
    val colors = LocalCockpitColors.current
    val statusColor = when (status) {
        HealthStatus.OK -> colors.secondary
        HealthStatus.WARN -> colors.warn
        HealthStatus.CRITICAL -> colors.danger
        HealthStatus.UNKNOWN -> colors.dimInk
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 7.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(statusColor)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(text = label, color = colors.subInk, fontSize = 13.sp)
            }

            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = value,
                    color = statusColor,
                    style = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Bold).tabular()
                )
                if (unit.isNotEmpty()) {
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(text = unit, color = colors.dimInk, fontSize = 10.sp)
                }
            }
        }

        Spacer(modifier = Modifier.height(5.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(colors.surfaceVariant)
        ) {
            if (centerZero) {
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .width(2.dp)
                        .height(6.dp)
                        .background(colors.dimInk)
                )
            }

            if (rawValue != null) {
                val range = maxLimit - minLimit
                val fraction = if (range == 0.0) 0f else ((rawValue - minLimit) / range).toFloat().coerceIn(0f, 1f)
                if (centerZero) {
                    val fillWidth = abs(fraction - 0.5f) * 2f
                    Row(modifier = Modifier.fillMaxSize()) {
                        if (fraction < 0.5f) {
                            Box(modifier = Modifier.weight(0.5f).height(6.dp), contentAlignment = Alignment.CenterEnd) {
                                Box(modifier = Modifier.fillMaxWidth(fillWidth).height(6.dp).background(statusColor))
                            }
                            Box(modifier = Modifier.weight(0.5f).height(6.dp))
                        } else {
                            Box(modifier = Modifier.weight(0.5f).height(6.dp))
                            Box(modifier = Modifier.weight(0.5f).height(6.dp), contentAlignment = Alignment.CenterStart) {
                                Box(modifier = Modifier.fillMaxWidth(fillWidth).height(6.dp).background(statusColor))
                            }
                        }
                    }
                } else {
                    Box(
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

enum class HealthStatus { OK, WARN, CRITICAL, UNKNOWN }

private fun rpmStatus(rpm: Double?) = when {
    rpm == null -> HealthStatus.UNKNOWN
    rpm > 7500 -> HealthStatus.CRITICAL
    rpm > 5800 -> HealthStatus.WARN
    else -> HealthStatus.OK
}

private fun coolantStatus(temp: Double?) = when {
    temp == null -> HealthStatus.UNKNOWN
    temp > 105 -> HealthStatus.CRITICAL
    temp > 92 -> HealthStatus.WARN
    temp < 55 -> HealthStatus.WARN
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
