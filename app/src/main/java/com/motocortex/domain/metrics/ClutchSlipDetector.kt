package com.motocortex.domain.metrics

import android.util.Log
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * Detects clutch slip conditions by monitoring throttle position,
 * RPM rate-of-change, and Speed/RPM ratio deviation from the
 * calibrated gear ratio.
 *
 * ## Detection conditions (ALL must be true for >2 continuous seconds):
 * 1. Throttle > 40%
 * 2. RPM increasing at > 500 RPM/second
 * 3. Speed/RPM ratio deviates > 15% from the calibrated gear ratio
 *
 * ## Rate limiting
 * Only one detection per ride, unless conditions fully clear (all three
 * go false) and then re-trigger.
 */
class ClutchSlipDetector {

    companion object {
        private const val TAG = "ClutchSlipDetector"

        private const val THROTTLE_THRESHOLD_PCT = 40.0
        private const val RPM_RATE_THRESHOLD = 500.0    // RPM/second
        private const val RATIO_DEVIATION_PCT = 15.0    // Percentage
        private const val SUSTAIN_DURATION_MS = 2000L   // 2 seconds
    }

    // ── Detection state ─────────────────────────────────────────────

    private var conditionMetStartMs: Long = 0L
    private var lastRpm: Double = 0.0
    private var lastTimestampMs: Long = 0L
    private var hasTriggered: Boolean = false
    private var conditionsWereCleared: Boolean = true

    // ── Event flow ──────────────────────────────────────────────────

    private val _slipEvents = MutableSharedFlow<ClutchSlipEvent>(replay = 0)
    /** Emits a [ClutchSlipEvent] when clutch slip is detected. */
    val slipEvents: SharedFlow<ClutchSlipEvent> = _slipEvents.asSharedFlow()

    /** Whether clutch slip is currently detected. */
    var isSlipDetected: Boolean = false
        private set

    /**
     * Updates the detector with new telemetry data.
     *
     * @param throttlePct Throttle position (0–100%).
     * @param rpm Current engine RPM.
     * @param speedKmh Vehicle speed in km/h.
     * @param calibratedRatio Expected Speed/RPM ratio for the current gear. Null if uncalibrated.
     * @param timestampMs Current time in millis.
     */
    suspend fun update(
        throttlePct: Double?,
        rpm: Double?,
        speedKmh: Double?,
        calibratedRatio: Pair<Double, Double>?,
        timestampMs: Long
    ) {
        if (throttlePct == null || rpm == null || speedKmh == null) {
            resetConditionTimer()
            return
        }

        // Calculate RPM rate of change
        val rpmRate = if (lastTimestampMs > 0L && timestampMs > lastTimestampMs) {
            val dtSec = (timestampMs - lastTimestampMs) / 1000.0
            if (dtSec > 0.01) (rpm - lastRpm) / dtSec else 0.0
        } else 0.0

        lastRpm = rpm
        lastTimestampMs = timestampMs

        // Check all three conditions
        val throttleHigh = throttlePct > THROTTLE_THRESHOLD_PCT
        val rpmRising = rpmRate > RPM_RATE_THRESHOLD

        val ratioDeviated = if (calibratedRatio != null && rpm > 500.0 && speedKmh > 3.0) {
            val actualRatio = speedKmh / rpm
            val expectedMid = (calibratedRatio.first + calibratedRatio.second) / 2.0
            if (expectedMid > 0.0001) {
                val deviationPct = kotlin.math.abs(actualRatio - expectedMid) / expectedMid * 100.0
                deviationPct > RATIO_DEVIATION_PCT
            } else false
        } else false

        val allConditionsMet = throttleHigh && rpmRising && ratioDeviated

        if (allConditionsMet) {
            if (conditionMetStartMs == 0L) {
                conditionMetStartMs = timestampMs
            }

            // Check if sustained for required duration
            if (timestampMs - conditionMetStartMs >= SUSTAIN_DURATION_MS) {
                if (!hasTriggered || conditionsWereCleared) {
                    isSlipDetected = true
                    hasTriggered = true
                    conditionsWereCleared = false

                    val event = ClutchSlipEvent(
                        timestampMs = timestampMs,
                        throttlePct = throttlePct,
                        rpmRate = rpmRate,
                        severity = if (rpmRate > 1000.0) ClutchSlipSeverity.HIGH
                                   else ClutchSlipSeverity.MODERATE
                    )
                    _slipEvents.emit(event)
                    try {
                        Log.w(TAG, "Clutch slip detected: $event")
                    } catch (_: RuntimeException) { }
                }
            }
        } else {
            resetConditionTimer()

            // Track if all conditions have fully cleared
            if (!throttleHigh && !rpmRising && !ratioDeviated) {
                if (hasTriggered) {
                    conditionsWereCleared = true
                    isSlipDetected = false
                }
            }
        }
    }

    /**
     * Resets detection state. Called on new ride session.
     */
    fun reset() {
        conditionMetStartMs = 0L
        lastRpm = 0.0
        lastTimestampMs = 0L
        hasTriggered = false
        conditionsWereCleared = true
        isSlipDetected = false
    }

    private fun resetConditionTimer() {
        conditionMetStartMs = 0L
    }
}

/**
 * Event emitted when clutch slip is detected.
 */
data class ClutchSlipEvent(
    val timestampMs: Long,
    val throttlePct: Double,
    val rpmRate: Double,
    val severity: ClutchSlipSeverity
)

enum class ClutchSlipSeverity {
    /** RPM rate 500–1000 RPM/s — moderate slip. */
    MODERATE,
    /** RPM rate > 1000 RPM/s — heavy slip, clutch may be burning. */
    HIGH
}
