package com.motocortex.domain.metrics

import androidx.compose.runtime.Immutable
import kotlin.math.pow

/**
 * Estimates real-time shaft/brake power (kW, HP) and engine torque (Nm) from
 * fuel mass flow and load-dependent brake thermal efficiency, with exponential
 * moving-average (EMA) smoothing to damp single-cylinder RPM ripple.
 */
class PowerTorqueCalculator(
    private val smoothingAlpha: Double = DEFAULT_EMA_ALPHA
) {
    companion object {
        /** Gasoline density in kg/L matching [FuelEconomyCalculator]. */
        private const val FUEL_DENSITY_KG_PER_L = 0.710

        /** Lower heating value of gasoline in kJ/kg. */
        private const val GASOLINE_LHV_KJ_PER_KG = 44_000.0

        /** Sea-level intake air density in g/L used for volumetric airflow sanity clamping. */
        private const val STD_AIR_DENSITY_GPL = 1.165

        /** Naturally aspirated 4-stroke cylinder filling ceiling (`90%` effective trapped air). */
        private const val MAX_NA_VE_CAP = 0.90

        /** Stoichiometric gasoline AFR matching [FuelEconomyCalculator]. */
        private const val STOICH_AFR = 14.7

        /** Fuel density in g/L matching [FuelEconomyCalculator]. */
        private const val FUEL_DENSITY_GPL = 710.0

        /** Mechanical horsepower conversion from kW (`1 HP = 0.7457 kW`). */
        const val KW_TO_HP = 1.0 / 0.7457

        /** Standard rotational power identity constant: `T[Nm] = P[kW] * 9548.8 / RPM`. */
        private const val TORQUE_CONSTANT = 9548.8

        private const val DEFAULT_EMA_ALPHA = 0.30
        private const val HIGH_LOAD_THRESHOLD = 0.65
        private const val HIGH_LOAD_ENRICHMENT_TAPER = 0.06
    }

    private var smoothedKw: Double = 0.0
    private var smoothedTorqueNm: Double = 0.0
    private var initialized: Boolean = false

    /**
     * Updates power & torque estimates for the current engine state.
     *
     * Caps asynchronous OBD-II MAF fuel spikes against the physical naturally-aspirated
     * volumetric limit for [displacementCc] at [rpm] and models high-load WOT enrichment
     * losses above `65%` load so peak torque matches real engine curves cleanly.
     *
     * @param fuelFlowLhr Fuel flow rate in liters per hour (from MAF or Speed-Density).
     * @param rpm Engine speed in RPM.
     * @param engineLoadPct Calculated engine load in `0..100%` (defaults to 35% if missing).
     * @param displacementCc Active motorcycle displacement in cc (defaults to 225.9 cc).
     */
    fun update(
        fuelFlowLhr: Double,
        rpm: Double?,
        engineLoadPct: Double?,
        displacementCc: Double = 225.9
    ): PowerTorqueSnapshot {
        if (rpm == null || rpm < 200.0 || fuelFlowLhr <= 0.0) {
            reset()
            return PowerTorqueSnapshot()
        }

        // Clamp lagging slow-tier OBD MAF/fuel spikes above physical cylinder air filling
        val cleanCc = displacementCc.coerceAtLeast(50.0)
        val maxPhysicalMafGps = STD_AIR_DENSITY_GPL * (cleanCc / 1000.0) * (rpm / 120.0) * MAX_NA_VE_CAP
        val maxPhysicalFuelFlowLhr = (maxPhysicalMafGps * 3600.0) / (STOICH_AFR * FUEL_DENSITY_GPL)
        val boundedFuelFlowLhr = fuelFlowLhr.coerceAtMost(maxPhysicalFuelFlowLhr)

        val loadFraction = ((engineLoadPct ?: 35.0).coerceIn(0.0, 100.0)) / 100.0
        val excessLoad = ((loadFraction - HIGH_LOAD_THRESHOLD) / (1.0 - HIGH_LOAD_THRESHOLD))
            .coerceIn(0.0, 1.0)
        // Part-load efficiency peaks smoothly, while WOT (>65%) adds rich mixture cooling loss
        val baseThermalEfficiency = 0.06 + 0.325 * loadFraction.pow(0.65)
        val thermalEfficiency = baseThermalEfficiency * (1.0 - HIGH_LOAD_ENRICHMENT_TAPER * excessLoad.pow(1.1))

        val fuelMassKgPerSec = (boundedFuelFlowLhr * FUEL_DENSITY_KG_PER_L) / 3600.0
        val rawKw = (fuelMassKgPerSec * GASOLINE_LHV_KJ_PER_KG * thermalEfficiency).coerceAtLeast(0.0)
        val rawTorqueNm = ((rawKw * TORQUE_CONSTANT) / rpm).coerceAtLeast(0.0)

        if (!initialized) {
            smoothedKw = rawKw
            smoothedTorqueNm = rawTorqueNm
            initialized = true
        } else {
            smoothedKw = smoothingAlpha * rawKw + (1.0 - smoothingAlpha) * smoothedKw
            smoothedTorqueNm = smoothingAlpha * rawTorqueNm + (1.0 - smoothingAlpha) * smoothedTorqueNm
        }

        return PowerTorqueSnapshot(
            powerKw = smoothedKw,
            powerHp = smoothedKw * KW_TO_HP,
            torqueNm = smoothedTorqueNm
        )
    }

    fun reset() {
        smoothedKw = 0.0
        smoothedTorqueNm = 0.0
        initialized = false
    }
}

@Immutable
data class PowerTorqueSnapshot(
    val powerKw: Double = 0.0,
    val powerHp: Double = 0.0,
    val torqueNm: Double = 0.0
)
