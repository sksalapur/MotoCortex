package com.motocortex.domain.metrics

import android.util.Log
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Detects the current gear from Speed and RPM telemetry data
 * using calibrated gear ratio ranges from the active bike profile.
 *
 * ## How it works
 * - Computes `ratio = Speed / RPM`
 * - Compares the ratio against each gear's calibrated min/max range
 * - If the ratio falls between two gears → clutch is pulled / coasting
 * - If RPM = 0 (or very low with no speed) → Neutral
 * - If no calibration data exists → Uncalibrated
 *
 * ## Calibration data format
 * Gear ratios are stored as `Map<Int, Pair<Double, Double>>` where
 * the key is gear number (1–N) and the value is (minRatio, maxRatio).
 * These ranges are populated by the gear calibration wizard (Phase 2 Prompt 8).
 */
class GearDetector {

    companion object {
        private const val TAG = "GearDetector"
        private const val MIN_RPM_FOR_GEAR = 500.0
        private const val MIN_SPEED_FOR_GEAR = 3.0
    }

    /**
     * Calibrated gear ratio ranges: gear number → (minRatio, maxRatio).
     * Empty map means uncalibrated.
     */
    private var gearRatios: Map<Int, Pair<Double, Double>> = emptyMap()
    private var gearCount: Int = 0

    private val _currentGear = MutableStateFlow<GearState>(GearState.Uncalibrated)
    /** Observable gear state. */
    val currentGear: StateFlow<GearState> = _currentGear.asStateFlow()

    /**
     * Loads gear ratio calibration data from a bike profile.
     *
     * @param ratios Map of gear number to (minRatio, maxRatio) ranges.
     * @param totalGears Total number of gears (e.g. 5 for TVS Ronin).
     */
    fun loadCalibration(ratios: Map<Int, Pair<Double, Double>>, totalGears: Int) {
        gearRatios = ratios
        gearCount = totalGears
        if (ratios.isEmpty()) {
            _currentGear.value = GearState.Uncalibrated
        }
        try {
            Log.d(TAG, "Loaded calibration: $totalGears gears, ${ratios.size} ratios")
        } catch (_: RuntimeException) { }
    }

    /**
     * Updates gear detection with new telemetry data.
     *
     * @param speedKmh Vehicle speed in km/h.
     * @param rpm Engine RPM.
     */
    fun update(speedKmh: Double?, rpm: Double?) {
        _currentGear.value = detectGear(speedKmh, rpm)
    }

    private fun detectGear(speedKmh: Double?, rpm: Double?): GearState {
        // No data → unknown
        if (speedKmh == null || rpm == null) return GearState.Uncalibrated

        // Engine off or very low RPM with no speed → Neutral
        if (rpm < MIN_RPM_FOR_GEAR && speedKmh < MIN_SPEED_FOR_GEAR) {
            return GearState.Neutral
        }

        // RPM > 0 but no speed → Neutral (in gear with clutch pulled at standstill)
        if (rpm >= MIN_RPM_FOR_GEAR && speedKmh < MIN_SPEED_FOR_GEAR) {
            return GearState.Neutral
        }

        // Avoid division by zero
        if (rpm < 1.0) return GearState.Neutral

        // No calibration data → can't determine gear
        if (gearRatios.isEmpty()) return GearState.Uncalibrated

        val ratio = speedKmh / rpm

        // Check each gear's range
        for (gear in 1..gearCount) {
            val range = gearRatios[gear] ?: continue
            if (ratio in range.first..range.second) {
                return GearState.Gear(gear)
            }
        }

        // Ratio doesn't match any gear → between gears (clutch pulled, coasting)
        return GearState.BetweenGears
    }
}

/**
 * Represents the detected gear state.
 */
@Immutable
sealed interface GearState {
    /** Engine is idle / clutch pulled at standstill. */
    data object Neutral : GearState

    /** Detected in a specific gear (1-based). */
    data class Gear(val number: Int) : GearState

    /** Speed/RPM ratio falls between two gear ranges. */
    data object BetweenGears : GearState

    /** No gear calibration data available. */
    data object Uncalibrated : GearState

    /** Display string for the HUD bottom strip. */
    fun displayText(): String = when (this) {
        is Neutral -> "N"
        is Gear -> number.toString()
        is BetweenGears -> "–"
        is Uncalibrated -> "--"
    }
}
