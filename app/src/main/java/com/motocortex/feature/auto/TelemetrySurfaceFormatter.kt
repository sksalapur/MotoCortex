package com.motocortex.feature.auto

import com.motocortex.core.bluetooth.ConnectionState
import com.motocortex.core.model.TelemetryState
import com.motocortex.data.local.entity.BikeProfileEntity
import com.motocortex.data.preferences.TelemetrySurfaceMetric
import com.motocortex.domain.metrics.DerivedMetrics
import com.motocortex.domain.trip.DailyPeaks
import com.motocortex.domain.trip.TripState
import java.util.Locale
import kotlin.math.max

enum class SurfaceAccentTone {
    CYAN,
    GREEN,
    AMBER,
    RED,
    MUTED
}

data class SurfaceMetricItem(
    val metric: TelemetrySurfaceMetric,
    val title: String,
    val widgetLabel: String,
    val primaryValue: String,
    val secondarySubtitle: String,
    val tone: SurfaceAccentTone
)

/**
 * Shared pure-Kotlin formatter feeding both Android Auto (`MotoCortexCarAppService`)
 * and the Home/Split-Screen Glance widget (`MotoCortexCarWidget`), enforcing strict
 * disconnect gating (`--` when OBD-II is not Live/Reconnecting).
 */
object TelemetrySurfaceFormatter {

    fun formatAll(
        metrics: List<TelemetrySurfaceMetric>,
        connectionState: ConnectionState,
        telemetry: TelemetryState,
        derived: DerivedMetrics,
        peaks: DailyPeaks,
        tripState: TripState,
        storedProfile: BikeProfileEntity?,
        activeDtcCount: Int,
        powerUnitKw: Boolean
    ): List<SurfaceMetricItem> {
        val isOnline = connectionState is ConnectionState.Live ||
            connectionState is ConnectionState.Reconnecting
        return metrics.map { metric ->
            formatOne(
                metric = metric,
                isOnline = isOnline,
                connectionState = connectionState,
                telemetry = telemetry,
                derived = derived,
                peaks = peaks,
                tripState = tripState,
                storedProfile = storedProfile,
                activeDtcCount = activeDtcCount,
                powerUnitKw = powerUnitKw
            )
        }
    }

    fun formatOne(
        metric: TelemetrySurfaceMetric,
        isOnline: Boolean,
        connectionState: ConnectionState,
        telemetry: TelemetryState,
        derived: DerivedMetrics,
        peaks: DailyPeaks,
        tripState: TripState,
        storedProfile: BikeProfileEntity?,
        activeDtcCount: Int,
        powerUnitKw: Boolean
    ): SurfaceMetricItem {
        return when (metric) {
            TelemetrySurfaceMetric.SPEED -> SurfaceMetricItem(
                metric = metric,
                title = metric.shortLabel,
                widgetLabel = metric.widgetLabel,
                primaryValue = if (isOnline && telemetry.speedKmh != null) {
                    "${telemetry.speedKmh.toInt()} km/h"
                } else {
                    "-- km/h"
                },
                secondarySubtitle = if (isOnline) "Live OBD Speed" else "Adapter Offline",
                tone = if (isOnline) SurfaceAccentTone.CYAN else SurfaceAccentTone.MUTED
            )

            TelemetrySurfaceMetric.RPM_GEAR -> SurfaceMetricItem(
                metric = metric,
                title = metric.shortLabel,
                widgetLabel = metric.widgetLabel,
                primaryValue = if (isOnline && telemetry.rpm != null) {
                    "${telemetry.rpm.toInt()} RPM"
                } else {
                    "-- RPM"
                },
                secondarySubtitle = if (isOnline) {
                    "Gear ${derived.currentGear.displayText()}"
                } else {
                    "Gear --"
                },
                tone = if (isOnline) {
                    if ((telemetry.rpm ?: 0.0) >= derived.shiftRpm) SurfaceAccentTone.AMBER else SurfaceAccentTone.CYAN
                } else {
                    SurfaceAccentTone.MUTED
                }
            )

            TelemetrySurfaceMetric.COOLANT -> {
                val isWarmUp = isOnline && derived.isColdEngine
                val temp = telemetry.coolantTempC?.toInt()
                SurfaceMetricItem(
                    metric = metric,
                    title = metric.shortLabel,
                    widgetLabel = metric.widgetLabel,
                    primaryValue = if (isOnline && temp != null) "${temp}°C" else "--°C",
                    secondarySubtitle = when {
                        !isOnline -> "Sensor Offline"
                        isWarmUp -> "WARM-UP (<${derived.warmUpTempC.toInt()}°C)"
                        temp != null && temp > 102 -> "HIGH TEMP"
                        else -> "Operating Temp"
                    },
                    tone = when {
                        !isOnline -> SurfaceAccentTone.MUTED
                        temp != null && temp > 102 -> SurfaceAccentTone.RED
                        isWarmUp -> SurfaceAccentTone.AMBER
                        else -> SurfaceAccentTone.GREEN
                    }
                )
            }

            TelemetrySurfaceMetric.POWER_TORQUE -> SurfaceMetricItem(
                metric = metric,
                title = metric.shortLabel,
                widgetLabel = metric.widgetLabel,
                primaryValue = if (isOnline) {
                    if (powerUnitKw) {
                        String.format(Locale.US, "%.1f kW", derived.powerKw)
                    } else {
                        String.format(Locale.US, "%.1f HP", derived.powerHp)
                    }
                } else {
                    if (powerUnitKw) "-- kW" else "-- HP"
                },
                secondarySubtitle = if (isOnline) {
                    String.format(Locale.US, "%.1f Nm", derived.torqueNm)
                } else {
                    "-- Nm"
                },
                tone = if (isOnline) SurfaceAccentTone.CYAN else SurfaceAccentTone.MUTED
            )

            TelemetrySurfaceMetric.ECONOMY -> SurfaceMetricItem(
                metric = metric,
                title = metric.shortLabel,
                widgetLabel = metric.widgetLabel,
                primaryValue = if (isOnline && derived.rollingKmL != null) {
                    String.format(Locale.US, "%.1f km/L", derived.rollingKmL)
                } else {
                    "-- km/L"
                },
                secondarySubtitle = if (isOnline && derived.tripKmL != null) {
                    String.format(Locale.US, "Trip %.1f km/L", derived.tripKmL)
                } else if (isOnline && derived.isIdling) {
                    "Idling"
                } else {
                    storedProfile?.let {
                        String.format(Locale.US, "Base %.1f km/L", it.baselineMileageKmL)
                    } ?: "--"
                },
                tone = if (isOnline) SurfaceAccentTone.GREEN else SurfaceAccentTone.MUTED
            )

            TelemetrySurfaceMetric.DTE_FUEL -> {
                val primary = when {
                    isOnline && derived.dteKm != null -> String.format(Locale.US, "%.0f km", derived.dteKm)
                    derived.storedDteKm != null -> String.format(Locale.US, "%.0f km est", derived.storedDteKm)
                    storedProfile != null && storedProfile.baselineMileageKmL > 0.0 ->
                        String.format(Locale.US, "%.0f km est", storedProfile.remainingFuelL * storedProfile.baselineMileageKmL)
                    else -> "-- km"
                }
                val remL = if (isOnline) derived.remainingFuelL else (derived.storedRemainingFuelL ?: storedProfile?.remainingFuelL)
                val tankL = storedProfile?.fuelTankCapacityL ?: 14.0
                val sub = if (remL != null) {
                    String.format(Locale.US, "%.2f / %.1f L", remL, tankL)
                } else {
                    "Tank --"
                }
                SurfaceMetricItem(
                    metric = metric,
                    title = metric.shortLabel,
                    widgetLabel = metric.widgetLabel,
                    primaryValue = primary,
                    secondarySubtitle = sub,
                    tone = SurfaceAccentTone.CYAN
                )
            }

            TelemetrySurfaceMetric.BATTERY -> {
                val volts = derived.correctedBatteryVoltageV
                SurfaceMetricItem(
                    metric = metric,
                    title = metric.shortLabel,
                    widgetLabel = metric.widgetLabel,
                    primaryValue = if (isOnline && volts != null) {
                        String.format(Locale.US, "%.1f V", volts)
                    } else {
                        "-- V"
                    },
                    secondarySubtitle = when {
                        !isOnline -> "Offset +${String.format(Locale.US, "%.1f", derived.voltageOffsetV)}V"
                        derived.ecuVoltageV != null -> String.format(Locale.US, "ECU %.1f V", derived.ecuVoltageV)
                        else -> "Adapter Bus"
                    },
                    tone = when {
                        !isOnline -> SurfaceAccentTone.MUTED
                        volts != null && volts < 12.2 -> SurfaceAccentTone.RED
                        volts != null && volts >= 13.4 -> SurfaceAccentTone.GREEN
                        else -> SurfaceAccentTone.AMBER
                    }
                )
            }

            TelemetrySurfaceMetric.LEAN_PEAKS -> SurfaceMetricItem(
                metric = metric,
                title = metric.shortLabel,
                widgetLabel = metric.widgetLabel,
                primaryValue = String.format(
                    Locale.US,
                    "L %.0f° · R %.0f°",
                    peaks.maxLeftLeanDeg,
                    peaks.maxRightLeanDeg
                ),
                secondarySubtitle = String.format(
                    Locale.US,
                    "Peak %.2fg",
                    max(peaks.peakBrakingG, peaks.peakLateralG)
                ),
                tone = SurfaceAccentTone.CYAN
            )

            TelemetrySurfaceMetric.DTC_HEALTH -> SurfaceMetricItem(
                metric = metric,
                title = metric.shortLabel,
                widgetLabel = metric.widgetLabel,
                primaryValue = if (activeDtcCount > 0) "$activeDtcCount ACTIVE DTC" else "ECU OK",
                secondarySubtitle = if (activeDtcCount > 0) "Open Diagnostics" else "0 Fault Codes",
                tone = if (activeDtcCount > 0) SurfaceAccentTone.RED else SurfaceAccentTone.GREEN
            )

            TelemetrySurfaceMetric.TRIP_STATUS -> {
                val primary = if (tripState is TripState.Recording) {
                    String.format(Locale.US, "%.1f km", tripState.distanceKm)
                } else {
                    when (connectionState) {
                        is ConnectionState.Live -> "OBD Live"
                        is ConnectionState.Reconnecting -> "Reconnecting"
                        is ConnectionState.Connecting -> "Connecting"
                        else -> "Standby"
                    }
                }
                val sub = if (tripState is TripState.Recording) {
                    "Recording Ride"
                } else {
                    storedProfile?.bikeName ?: "MotoCortex Ready"
                }
                SurfaceMetricItem(
                    metric = metric,
                    title = metric.shortLabel,
                    widgetLabel = metric.widgetLabel,
                    primaryValue = primary,
                    secondarySubtitle = sub,
                    tone = if (tripState is TripState.Recording) SurfaceAccentTone.GREEN else SurfaceAccentTone.CYAN
                )
            }
        }
    }
}
