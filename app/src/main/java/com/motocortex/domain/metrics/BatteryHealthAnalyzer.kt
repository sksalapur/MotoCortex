package com.motocortex.domain.metrics

import android.util.Log

/**
 * Analyzes battery and charging system health by monitoring ATRV voltage
 * and RPM transitions from [TelemetryState].
 *
 * ## Cranking test
 * When RPM transitions from 0 → >800 (engine start), records the minimum
 * ATRV voltage during a 3-second window. Applies the bike profile's
 * [voltageOffsetV] to compensate for harness voltage drop.
 *
 * ## Charging test
 * When RPM sustains >3000 for ≥5 seconds, samples ATRV to evaluate
 * the alternator/stator and regulator/rectifier output.
 */
class BatteryHealthAnalyzer(
    private val voltageOffsetV: Float = 0.3f
) {
    companion object {
        private const val TAG = "BatteryHealthAnalyzer"

        // Cranking thresholds (voltage with offset applied)
        private const val CRANKING_CRITICAL_V = 9.6
        private const val CRANKING_ADEQUATE_V = 10.5

        // Charging thresholds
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

    // ── Cranking test state ─────────────────────────────────────────

    private var wasEngineOff = true
    private var crankingStartMs: Long = 0L
    private var crankingMinVoltage: Double = Double.MAX_VALUE
    private var crankingTestComplete = false

    // ── Charging test state ─────────────────────────────────────────

    private var highRpmStartMs: Long = 0L
    private var chargingTestComplete = false

    // ── Latest verdicts ─────────────────────────────────────────────

    /** Most recent cranking test verdict. Null until first engine start. */
    var crankingVerdict: BatteryVerdict? = null
        private set

    /** Most recent charging test verdict. Null until sustained high RPM. */
    var chargingVerdict: BatteryVerdict? = null
        private set

    /**
     * Updates the analyzer with new telemetry data.
     *
     * @param voltage ATRV voltage reading. Null if unavailable.
     * @param rpm Current engine RPM. Null if unavailable.
     * @param timestampMs Current time in millis.
     */
    fun update(voltage: Double?, rpm: Double?, timestampMs: Long) {
        if (voltage == null || rpm == null) return

        updateCrankingTest(voltage, rpm, timestampMs)
        updateChargingTest(voltage, rpm, timestampMs)
    }

    /**
     * Resets all test states. Called on new trip or reconnection.
     */
    fun reset() {
        wasEngineOff = true
        crankingStartMs = 0L
        crankingMinVoltage = Double.MAX_VALUE
        crankingTestComplete = false
        highRpmStartMs = 0L
        chargingTestComplete = false
        crankingVerdict = null
        chargingVerdict = null
    }

    // ── Cranking Test ───────────────────────────────────────────────

    private fun updateCrankingTest(voltage: Double, rpm: Double, timestampMs: Long) {
        if (crankingTestComplete) return

        if (rpm < 100.0) {
            // Engine is off — reset for next start
            wasEngineOff = true
            crankingStartMs = 0L
            crankingMinVoltage = Double.MAX_VALUE
            return
        }

        if (wasEngineOff && rpm > RPM_ENGINE_RUNNING) {
            // Engine just started — begin cranking window
            if (crankingStartMs == 0L) {
                crankingStartMs = timestampMs
                Log.d(TAG, "Cranking test started")
            }

            wasEngineOff = false

            // Track minimum voltage during cranking window
            if (voltage < crankingMinVoltage) {
                crankingMinVoltage = voltage
            }

            // Check if cranking window has elapsed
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

                Log.i(TAG, "Cranking test: min=${crankingMinVoltage}V, " +
                        "adjusted=${adjustedVoltage}V → $verdict")
            }
        }
    }

    // ── Charging Test ───────────────────────────────────────────────

    private fun updateChargingTest(voltage: Double, rpm: Double, timestampMs: Long) {
        if (chargingTestComplete) return

        if (rpm >= RPM_CHARGING_TEST) {
            if (highRpmStartMs == 0L) {
                highRpmStartMs = timestampMs
            }

            // Check if sustained for required duration
            if (timestampMs - highRpmStartMs >= CHARGING_SUSTAIN_MS) {
                val result = when {
                    voltage < CHARGING_LOW_V -> ChargingResult.CHARGING_FAILURE
                    voltage <= CHARGING_HIGH_V -> ChargingResult.CHARGING_OK
                    voltage > CHARGING_OVER_V -> ChargingResult.OVERCHARGING
                    else -> ChargingResult.CHARGING_OK
                }

                chargingVerdict = BatteryVerdict.Charging(
                    result = result,
                    rawVoltage = voltage,
                    adjustedVoltage = voltage + voltageOffsetV,
                    voltageOffset = voltageOffsetV
                )
                chargingTestComplete = true

                Log.i(TAG, "Charging test: ${voltage}V @ ${rpm.toInt()} RPM → $result")
            }
        } else {
            // RPM dropped below threshold — reset sustain timer
            highRpmStartMs = 0L
        }
    }
}

// ── Verdict Types ───────────────────────────────────────────────────

/**
 * Sealed class representing battery/charging test results.
 */
sealed class BatteryVerdict {

    abstract val rawVoltage: Double
    abstract val adjustedVoltage: Double
    abstract val voltageOffset: Float

    /**
     * Cranking test result — measures battery health during engine start.
     */
    data class Cranking(
        val result: CrankingResult,
        override val rawVoltage: Double,
        override val adjustedVoltage: Double,
        override val voltageOffset: Float
    ) : BatteryVerdict()

    /**
     * Charging test result — measures stator/rectifier output at high RPM.
     */
    data class Charging(
        val result: ChargingResult,
        override val rawVoltage: Double,
        override val adjustedVoltage: Double,
        override val voltageOffset: Float
    ) : BatteryVerdict()
}

enum class CrankingResult {
    /** < 9.6V — Battery needs immediate replacement. */
    BATTERY_CRITICAL,
    /** 9.6–10.5V — Battery is marginal, may fail in cold weather. */
    BATTERY_ADEQUATE,
    /** > 10.5V — Battery is healthy. */
    BATTERY_HEALTHY
}

enum class ChargingResult {
    /** < 13.0V — Stator/rectifier is not charging. */
    CHARGING_FAILURE,
    /** 13.0–14.5V — Charging system is normal. */
    CHARGING_OK,
    /** > 14.8V — Regulator/rectifier is failing, overcharging. */
    OVERCHARGING
}
