package com.motocortex.domain.metrics

import java.util.ArrayDeque

/**
 * Calculates fuel economy metrics from MAF and Speed telemetry data.
 *
 * ## Formulas (SAE J1979 / stoichiometric gasoline)
 * - Instant fuel flow:  `(MAF × 3600) / (14.7 × 710)` → L/hr
 *   where 14.7 = stoichiometric AFR for gasoline, 710 = gasoline density g/L
 * - Instant mileage:    `Speed / fuelFlowLhr` → km/L
 * - Trip accumulator:   `totalFuelL += (fuelFlowLhr / 3600) × sampleIntervalSec`
 * - DTE:                `(tankCapacity - totalFuelL) × tripAverageKmL`
 *
 * ## Smoothing
 * Maintains a 5-second rolling average buffer (15 samples at ~3 Hz)
 * to dampen throttle-induced spikes in the displayed mileage.
 *
 * ## Idle handling
 * When speed = 0, returns null for mileage values to avoid corrupting
 * averages. The UI should display "Idling" instead of a number.
 */
class FuelEconomyCalculator(
    private val tankCapacityL: Double
) {
    companion object {
        /** Stoichiometric air-fuel ratio for gasoline. */
        private const val STOICH_AFR = 14.7

        /** Gasoline density in grams per liter. */
        private const val FUEL_DENSITY_GPL = 710.0

        /** Rolling average buffer size: 15 samples ≈ 5 seconds at 3 Hz. */
        private const val ROLLING_BUFFER_SIZE = 15
    }

    // ── Rolling average buffer ──────────────────────────────────────

    private val rollingBuffer = ArrayDeque<Double>(ROLLING_BUFFER_SIZE)

    // ── Trip accumulators ───────────────────────────────────────────

    private var tripTotalFuelL: Double = 0.0
    private var tripTotalDistanceKm: Double = 0.0
    private var lastSampleTimeMs: Long = 0L

    // ── Exposed values ──────────────────────────────────────────────

    /**
     * Latest computed fuel economy snapshot.
     * Updated on each call to [update].
     */
    var currentSnapshot: FuelEconomySnapshot = FuelEconomySnapshot()
        private set

    /**
     * Updates fuel economy calculations with new telemetry data.
     *
     * @param mafGps MAF sensor reading in grams per second. Null if unavailable.
     * @param speedKmh Vehicle speed in km/h.
     * @param timestampMs Current timestamp in milliseconds.
     * @return The updated [FuelEconomySnapshot], or snapshot with null mileage if idling.
     */
    fun update(mafGps: Double?, speedKmh: Double?, timestampMs: Long): FuelEconomySnapshot {
        // If MAF is unavailable, can't compute anything
        if (mafGps == null || mafGps <= 0.0) {
            currentSnapshot = currentSnapshot.copy(
                instantKmL = null,
                rollingAverageKmL = null,
                isIdling = speedKmh == null || speedKmh < 1.0
            )
            return currentSnapshot
        }

        // Calculate instant fuel flow rate
        val fuelFlowLhr = (mafGps * 3600.0) / (STOICH_AFR * FUEL_DENSITY_GPL)

        // Accumulate trip fuel consumption
        if (lastSampleTimeMs > 0L) {
            val intervalSec = (timestampMs - lastSampleTimeMs) / 1000.0
            if (intervalSec in 0.01..5.0) { // Guard against stale/bad timestamps
                tripTotalFuelL += (fuelFlowLhr / 3600.0) * intervalSec

                // Accumulate distance
                val speed = speedKmh ?: 0.0
                tripTotalDistanceKm += (speed / 3600.0) * intervalSec
            }
        }
        lastSampleTimeMs = timestampMs

        // When speed = 0: return null mileage (UI shows "Idling")
        if (speedKmh == null || speedKmh < 1.0) {
            currentSnapshot = currentSnapshot.copy(
                instantKmL = null,
                rollingAverageKmL = null,
                fuelFlowLhr = fuelFlowLhr,
                tripTotalFuelL = tripTotalFuelL,
                tripAverageKmL = computeTripAverage(),
                dteKm = computeDte(),
                isIdling = true
            )
            return currentSnapshot
        }

        // Calculate instant mileage
        val instantKmL = if (fuelFlowLhr > 0.001) speedKmh / fuelFlowLhr else null

        // Update rolling buffer
        if (instantKmL != null && instantKmL > 0.0 && instantKmL < 200.0) {
            rollingBuffer.addLast(instantKmL)
            if (rollingBuffer.size > ROLLING_BUFFER_SIZE) {
                rollingBuffer.removeFirst()
            }
        }

        // Compute rolling average
        val rollingAvg = if (rollingBuffer.isNotEmpty()) {
            rollingBuffer.average()
        } else null

        val tripAvg = computeTripAverage()
        val dte = computeDte()

        currentSnapshot = FuelEconomySnapshot(
            instantKmL = instantKmL,
            rollingAverageKmL = rollingAvg,
            fuelFlowLhr = fuelFlowLhr,
            tripAverageKmL = tripAvg,
            tripTotalFuelL = tripTotalFuelL,
            dteKm = dte,
            isIdling = false
        )
        return currentSnapshot
    }

    /**
     * Resets the trip accumulators. Called when a new trip begins.
     */
    fun resetTrip() {
        tripTotalFuelL = 0.0
        tripTotalDistanceKm = 0.0
        lastSampleTimeMs = 0L
        rollingBuffer.clear()
        currentSnapshot = FuelEconomySnapshot()
    }

    private fun computeTripAverage(): Double? {
        return if (tripTotalFuelL > 0.001 && tripTotalDistanceKm > 0.01) {
            tripTotalDistanceKm / tripTotalFuelL
        } else null
    }

    private fun computeDte(): Double? {
        val avgKmL = computeTripAverage() ?: return null
        val remainingFuel = tankCapacityL - tripTotalFuelL
        return if (remainingFuel > 0) remainingFuel * avgKmL else 0.0
    }
}

/**
 * Immutable snapshot of all fuel economy metrics at a point in time.
 */
data class FuelEconomySnapshot(
    /** Instantaneous mileage in km/L. Null when idling or MAF unavailable. */
    val instantKmL: Double? = null,

    /** 5-second rolling average mileage in km/L. Null when insufficient data. */
    val rollingAverageKmL: Double? = null,

    /** Current fuel flow rate in liters per hour. */
    val fuelFlowLhr: Double = 0.0,

    /** Trip-accumulated average mileage in km/L. Null before first movement. */
    val tripAverageKmL: Double? = null,

    /** Total fuel consumed this trip in liters. */
    val tripTotalFuelL: Double = 0.0,

    /** Distance to empty in km. Null if average unavailable. */
    val dteKm: Double? = null,

    /** Whether the vehicle is currently idling (speed ≈ 0). */
    val isIdling: Boolean = false
)
