package com.motocortex.domain.metrics

import android.util.Log
import androidx.compose.runtime.Immutable

/**
 * Analyzes battery and charging system health by monitoring ATRV voltage
 * and RPM transitions from [TelemetryState], applying the bike profile's
 * [voltageOffsetV] harness compensation to both cranking and charging tests.
 */
class BatteryHealthAnalyzer(
    private var voltageOffsetV: Float = 0.3f
) {
    companion object {
        private const val TAG = "BatteryHealthAnalyzer"

        // Cranking thresholds (voltage with offset applied)
        private const val CRANKING_CRITICAL_V = 9.6
        private const val CRANKING_ADEQUATE_V = 10.5

        // Charging thresholds (voltage with offset applied)
        private const val CHARGING_LOW_V = 13.0
        private const val CHARGING_HIGH_V = 14.5
        private const val CHARGING_OVER_V = 14.8

        // RPM thresholds
        private const val RPM_ENGINE_RUNNING = 800.0
        private const val RPM_CHARGING_TEST = 3000.0

        // Timing
        private const val CRANKING_WINDOW_MS = 3000L
        private const val CHARGING_SUSTAIN_MS = 5000L
    }

    private var wasEngineOff = true
    private var crankingInProgress = false
    private var crankingStartMs: Long = 0L
    private var crankingMinVoltage: Double = Double.MAX_VALUE
    private var crankingTestComplete = false

    private var highRpmStartMs: Long = 0L
    private var chargingTestComplete = false

    var crankingVerdict: BatteryVerdict? = null
        private set

    var chargingVerdict: BatteryVerdict? = null
        private set

    fun updateVoltageOffset(offset: Float) {
        voltageOffsetV = offset
    }

    fun update(voltage: Double?, rpm: Double?, timestampMs: Long) {
        if (voltage == null || rpm == null) return

        updateCrankingTest(voltage, rpm, timestampMs)
        updateChargingTest(voltage, rpm, timestampMs)
    }

    fun reset() {
        wasEngineOff = true
        crankingInProgress = false
        crankingStartMs = 0L
        crankingMinVoltage = Double.MAX_VALUE
        crankingTestComplete = false
        highRpmStartMs = 0L
        chargingTestComplete = false
        crankingVerdict = null
        chargingVerdict = null
    }

    private fun updateCrankingTest(voltage: Double, rpm: Double, timestampMs: Long) {
        if (crankingTestComplete) return

        if (rpm < 100.0) {
            wasEngineOff = true
            crankingInProgress = false
            crankingStartMs = 0L
            crankingMinVoltage = Double.MAX_VALUE
            return
        }

        if (!crankingInProgress && wasEngineOff && rpm > RPM_ENGINE_RUNNING) {
            crankingInProgress = true
            wasEngineOff = false
            crankingStartMs = timestampMs
            crankingMinVoltage = voltage
            logDebug("Cranking test started")
        }

        if (crankingInProgress) {
            if (voltage < crankingMinVoltage) {
                crankingMinVoltage = voltage
            }

            if (timestampMs - crankingStartMs >= CRANKING_WINDOW_MS) {
                val adjustedVoltage = crankingMinVoltage + voltageOffsetV

                val verdict = when {
                    adjustedVoltage < CRANKING_CRITICAL_V -> CrankingResult.BATTERY_CRITICAL
                    adjustedVoltage < CRANKING_ADEQUATE_V -> CrankingResult.BATTERY_ADEQUATE
                    else -> CrankingResult.BATTERY_HEALTHY
                }

                crankingVerdict = BatteryVerdict.Cranking(
                    result = verdict,
                    rawVoltage = crankingMinVoltage,
                    adjustedVoltage = adjustedVoltage,
                    voltageOffset = voltageOffsetV
                )
                crankingTestComplete = true
                crankingInProgress = false

                logInfo("Cranking test: min=${crankingMinVoltage}V, adjusted=${adjustedVoltage}V -> $verdict")
            }
        }
    }

    private fun updateChargingTest(voltage: Double, rpm: Double, timestampMs: Long) {
        if (chargingTestComplete) return

        if (rpm >= RPM_CHARGING_TEST) {
            if (highRpmStartMs == 0L) {
                highRpmStartMs = timestampMs
            }

            if (timestampMs - highRpmStartMs >= CHARGING_SUSTAIN_MS) {
                val adjustedVoltage = voltage + voltageOffsetV
                val result = when {
                    adjustedVoltage < CHARGING_LOW_V -> ChargingResult.CHARGING_FAILURE
                    adjustedVoltage > CHARGING_OVER_V -> ChargingResult.OVERCHARGING
                    adjustedVoltage <= CHARGING_HIGH_V -> ChargingResult.CHARGING_OK
                    else -> ChargingResult.CHARGING_OK
                }

                chargingVerdict = BatteryVerdict.Charging(
                    result = result,
                    rawVoltage = voltage,
                    adjustedVoltage = adjustedVoltage,
                    voltageOffset = voltageOffsetV
                )
                chargingTestComplete = true

                logInfo("Charging test: raw=${voltage}V, adj=${adjustedVoltage}V @ ${rpm.toInt()} RPM -> $result")
            }
        } else {
            highRpmStartMs = 0L
        }
    }

    private fun logDebug(msg: String) {
        try {
            Log.d(TAG, msg)
        } catch (_: RuntimeException) { }
    }

    private fun logInfo(msg: String) {
        try {
            Log.i(TAG, msg)
        } catch (_: RuntimeException) { }
    }
}

@Immutable
sealed class BatteryVerdict {

    abstract val rawVoltage: Double
    abstract val adjustedVoltage: Double
    abstract val voltageOffset: Float

    data class Cranking(
        val result: CrankingResult,
        override val rawVoltage: Double,
        override val adjustedVoltage: Double,
        override val voltageOffset: Float
    ) : BatteryVerdict()

    data class Charging(
        val result: ChargingResult,
        override val rawVoltage: Double,
        override val adjustedVoltage: Double,
        override val voltageOffset: Float
    ) : BatteryVerdict()
}

enum class CrankingResult {
    BATTERY_CRITICAL,
    BATTERY_ADEQUATE,
    BATTERY_HEALTHY
}

enum class ChargingResult {
    CHARGING_FAILURE,
    CHARGING_OK,
    OVERCHARGING
}
