package com.motocortex.feature.hud

import com.motocortex.core.bluetooth.ConnectionState
import com.motocortex.core.model.TelemetryState
import com.motocortex.data.preferences.CockpitUiConfig
import com.motocortex.domain.metrics.DerivedMetrics
import com.motocortex.domain.metrics.GearState
import com.motocortex.domain.metrics.IgnitionState
import com.motocortex.domain.trip.DailyPeaks
import com.motocortex.domain.trip.SensorData
import com.motocortex.domain.trip.TripState

/**
 * Normalized snapshot passed into each pluggable HUD theme so disconnect gating,
 * calibrated offsets, RIDE-mode clutter simplification, and sensor data stay identical across themes.
 */
@androidx.compose.runtime.Immutable
data class HudSnapshot(
    val connectionState: ConnectionState,
    val hasActiveStream: Boolean,
    val telemetry: TelemetryState,
    val derived: DerivedMetrics,
    val sensorData: SensorData,
    val dailyPeaks: DailyPeaks,
    val tripState: TripState,
    val config: CockpitUiConfig
) {
    val rpm: Double? get() = if (hasActiveStream && derived.ignitionState != IgnitionState.OFF) telemetry.rpm else null
    val speedKmh: Double? get() = if (hasActiveStream) telemetry.speedKmh else null
    val coolantTempC: Double? get() = if (hasActiveStream) telemetry.coolantTempC else null
    val throttlePct: Double? get() = if (hasActiveStream) telemetry.throttlePct else null
    val voltageV: Double? get() = if (hasActiveStream) (derived.correctedBatteryVoltageV ?: telemetry.batteryVoltage) else null
    val rollingKmL: Double? get() = if (hasActiveStream) derived.rollingKmL else null
    val isIdling: Boolean get() = hasActiveStream && derived.isIdling
    val ignitionState: IgnitionState get() = if (hasActiveStream) derived.ignitionState else IgnitionState.UNKNOWN
    val dteKm: Double? get() = if (hasActiveStream) derived.dteKm else null
    val storedDteKm: Double? get() = if (!hasActiveStream) derived.storedDteKm else null
    val gearState: GearState get() = if (hasActiveStream) derived.currentGear else GearState.Uncalibrated

    val isRideModeSimplified: Boolean
        get() = config.rideModeEnabled && (speedKmh ?: 0.0) > 30.0
}
