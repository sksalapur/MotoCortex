package com.motocortex.domain.metrics

import androidx.compose.runtime.Immutable
import java.util.ArrayDeque

enum class AirflowSource {
    SENSOR_MAF,
    SPEED_DENSITY,
    UNAVAILABLE
}

/**
 * Calculates fuel economy, persistent tank level, and Distance-to-Empty (DTE)
 * from MAF sensor telemetry or Speed-Density airflow fallback (MAP + IAT + RPM
 * + displacement + RPM-dependent Volumetric Efficiency + STFT/LTFT fuel trims).
 */
class FuelEconomyCalculator(
    private var tankCapacityL: Double,
    private var displacementCc: Double = 225.9,
    private var veCorrectionFactor: Double = 1.0,
    initialRemainingFuelL: Double = tankCapacityL,
    private var baselineMileageKmL: Double = 40.0
) {
    companion object {
        private const val STOICH_AFR = 14.7
        private const val FUEL_DENSITY_GPL = 710.0
        private const val R_SPECIFIC_AIR = 0.287058 // kPa * L / (g * K)
        private const val DEFAULT_IAT_C = 30.0
        private const val ROLLING_BUFFER_SIZE = 15

        /**
         * RPM-indexed volumetric efficiency curve for single-cylinder 4-stroke air/oil-cooled motorcycle.
         */
        fun volumetricEfficiency(rpm: Double): Double {
            return when {
                rpm <= 0.0 -> 0.0
                rpm <= 1500.0 -> 0.68
                rpm <= 3000.0 -> 0.68 + ((rpm - 1500.0) / 1500.0) * (0.78 - 0.68)
                rpm <= 5500.0 -> 0.78 + ((rpm - 3000.0) / 2500.0) * (0.88 - 0.78)
                rpm <= 7500.0 -> 0.88 - ((rpm - 5500.0) / 2000.0) * (0.88 - 0.84)
                else -> (0.84 - ((rpm - 7500.0) / 1500.0) * (0.84 - 0.76)).coerceAtLeast(0.72)
            }
        }
    }

    private val rollingBuffer = ArrayDeque<Double>(ROLLING_BUFFER_SIZE)

    private var tripTotalFuelL: Double = 0.0
    private var tripTotalDistanceKm: Double = 0.0
    private var lastSampleTimeMs: Long = 0L
    private var remainingFuelL: Double = initialRemainingFuelL.coerceIn(0.0, tankCapacityL)

    var currentSnapshot: FuelEconomySnapshot = FuelEconomySnapshot(remainingFuelL = remainingFuelL)
        private set

    fun updateProfileParameters(
        tankCapacityL: Double,
        displacementCc: Double,
        veCorrectionFactor: Double,
        baselineMileageKmL: Double,
        remainingFuelL: Double? = null
    ) {
        this.tankCapacityL = tankCapacityL.coerceAtLeast(1.0)
        this.displacementCc = displacementCc.coerceAtLeast(50.0)
        this.veCorrectionFactor = veCorrectionFactor.coerceIn(0.5, 1.5)
        this.baselineMileageKmL = baselineMileageKmL.coerceAtLeast(5.0)
        if (remainingFuelL != null) {
            this.remainingFuelL = remainingFuelL.coerceIn(0.0, this.tankCapacityL)
        } else {
            this.remainingFuelL = this.remainingFuelL.coerceIn(0.0, this.tankCapacityL)
        }
    }

    fun setRemainingFuel(litres: Double) {
        remainingFuelL = litres.coerceIn(0.0, tankCapacityL)
        currentSnapshot = currentSnapshot.copy(
            remainingFuelL = remainingFuelL,
            dteKm = computeDte()
        )
    }

    /**
     * Synchronizes both remaining fuel volume and baseline economy (e.g. after DTE cluster
     * calibration or full-tank refuel), updating live DTE immediately.
     */
    fun calibrateFuelAndBaseline(remainingLitres: Double, newBaselineMileageKmL: Double) {
        this.baselineMileageKmL = newBaselineMileageKmL.coerceIn(5.0, 120.0)
        this.remainingFuelL = remainingLitres.coerceIn(0.0, tankCapacityL)
        currentSnapshot = currentSnapshot.copy(
            remainingFuelL = this.remainingFuelL,
            dteKm = computeDte()
        )
    }

    fun update(
        mafGps: Double?,
        speedKmh: Double?,
        timestampMs: Long,
        mapKpa: Double? = null,
        intakeAirTempC: Double? = null,
        rpm: Double? = null,
        stftPct: Double? = null,
        ltftPct: Double? = null
    ): FuelEconomySnapshot {
        val airflow = resolveAirflowAndFuelRate(
            mafGps = mafGps,
            mapKpa = mapKpa,
            intakeAirTempC = intakeAirTempC,
            rpm = rpm,
            stftPct = stftPct,
            ltftPct = ltftPct
        )

        if (airflow.source == AirflowSource.UNAVAILABLE || airflow.fuelFlowLhr <= 0.0) {
            currentSnapshot = currentSnapshot.copy(
                instantKmL = null,
                rollingAverageKmL = null,
                fuelFlowLhr = 0.0,
                airflowSource = AirflowSource.UNAVAILABLE,
                estimatedMafGps = 0.0,
                remainingFuelL = remainingFuelL,
                dteKm = computeDte(),
                isIdling = speedKmh != null && speedKmh < 1.0 && (rpm != null && rpm > 200.0)
            )
            return currentSnapshot
        }

        val fuelFlowLhr = airflow.fuelFlowLhr

        if (lastSampleTimeMs > 0L) {
            val intervalSec = (timestampMs - lastSampleTimeMs) / 1000.0
            if (intervalSec in 0.01..5.0) {
                val deltaFuel = (fuelFlowLhr / 3600.0) * intervalSec
                tripTotalFuelL += deltaFuel
                remainingFuelL = (remainingFuelL - deltaFuel).coerceAtLeast(0.0)

                val speed = speedKmh ?: 0.0
                tripTotalDistanceKm += (speed / 3600.0) * intervalSec
            }
        }
        lastSampleTimeMs = timestampMs

        if (speedKmh == null || speedKmh < 1.0) {
            currentSnapshot = currentSnapshot.copy(
                instantKmL = null,
                rollingAverageKmL = null,
                fuelFlowLhr = fuelFlowLhr,
                tripTotalFuelL = tripTotalFuelL,
                tripAverageKmL = computeTripAverage(),
                remainingFuelL = remainingFuelL,
                dteKm = computeDte(),
                isIdling = true,
                airflowSource = airflow.source,
                estimatedMafGps = airflow.effectiveMafGps
            )
            return currentSnapshot
        }

        val instantKmL = if (fuelFlowLhr > 0.001) speedKmh / fuelFlowLhr else null

        if (instantKmL != null && instantKmL > 0.0 && instantKmL < 200.0) {
            rollingBuffer.addLast(instantKmL)
            if (rollingBuffer.size > ROLLING_BUFFER_SIZE) {
                rollingBuffer.removeFirst()
            }
        }

        val rollingAvg = if (rollingBuffer.isNotEmpty()) rollingBuffer.average() else null
        val tripAvg = computeTripAverage()
        val dte = computeDte()

        currentSnapshot = FuelEconomySnapshot(
            instantKmL = instantKmL,
            rollingAverageKmL = rollingAvg,
            fuelFlowLhr = fuelFlowLhr,
            tripAverageKmL = tripAvg,
            tripTotalFuelL = tripTotalFuelL,
            remainingFuelL = remainingFuelL,
            dteKm = dte,
            isIdling = false,
            airflowSource = airflow.source,
            estimatedMafGps = airflow.effectiveMafGps
        )
        return currentSnapshot
    }

    private data class ResolvedAirflow(
        val effectiveMafGps: Double,
        val fuelFlowLhr: Double,
        val source: AirflowSource
    )

    private fun resolveAirflowAndFuelRate(
        mafGps: Double?,
        mapKpa: Double?,
        intakeAirTempC: Double?,
        rpm: Double?,
        stftPct: Double?,
        ltftPct: Double?
    ): ResolvedAirflow {
        if (mafGps != null && mafGps > 0.0) {
            val fuelFlow = (mafGps * 3600.0) / (STOICH_AFR * FUEL_DENSITY_GPL)
            return ResolvedAirflow(mafGps, fuelFlow, AirflowSource.SENSOR_MAF)
        }

        if (mapKpa != null && mapKpa > 0.0 && rpm != null && rpm > 0.0) {
            val displacementL = displacementCc / 1000.0
            val tempK = ((intakeAirTempC ?: DEFAULT_IAT_C) + 273.15).coerceAtLeast(200.0)
            val airDensityGpL = mapKpa / (R_SPECIFIC_AIR * tempK)
            val theoreticalVolFlowLps = displacementL * (rpm / 120.0)
            val ve = volumetricEfficiency(rpm) * veCorrectionFactor
            val mafEst = (airDensityGpL * theoreticalVolFlowLps * ve).coerceAtLeast(0.0)

            val trimMultiplier = (1.0 + ((stftPct ?: 0.0) + (ltftPct ?: 0.0)) / 100.0)
                .coerceIn(0.75, 1.35)
            val fuelFlow = ((mafEst * 3600.0) / (STOICH_AFR * FUEL_DENSITY_GPL)) * trimMultiplier

            return ResolvedAirflow(mafEst, fuelFlow, AirflowSource.SPEED_DENSITY)
        }

        return ResolvedAirflow(0.0, 0.0, AirflowSource.UNAVAILABLE)
    }

    fun resetTrip() {
        tripTotalFuelL = 0.0
        tripTotalDistanceKm = 0.0
        lastSampleTimeMs = 0L
        rollingBuffer.clear()
        currentSnapshot = FuelEconomySnapshot(
            remainingFuelL = remainingFuelL,
            dteKm = computeDte()
        )
    }

    private fun computeTripAverage(): Double? {
        return if (tripTotalFuelL > 0.001 && tripTotalDistanceKm > 0.01) {
            tripTotalDistanceKm / tripTotalFuelL
        } else null
    }

    private fun computeDte(): Double {
        val tripAvg = computeTripAverage()
        val smoothedAvgKmL = if (tripAvg != null && tripTotalDistanceKm > 0.25) {
            val tripWeight = (tripTotalDistanceKm / 3.0).coerceIn(0.25, 1.0)
            tripWeight * tripAvg + (1.0 - tripWeight) * baselineMileageKmL
        } else {
            baselineMileageKmL
        }
        return (remainingFuelL * smoothedAvgKmL).coerceAtLeast(0.0)
    }
}

@Immutable
data class FuelEconomySnapshot(
    val instantKmL: Double? = null,
    val rollingAverageKmL: Double? = null,
    val fuelFlowLhr: Double = 0.0,
    val tripAverageKmL: Double? = null,
    val tripTotalFuelL: Double = 0.0,
    val remainingFuelL: Double = 0.0,
    val dteKm: Double? = null,
    val isIdling: Boolean = false,
    val airflowSource: AirflowSource = AirflowSource.UNAVAILABLE,
    val estimatedMafGps: Double = 0.0
)
