package com.motocortex.domain.performance

import kotlin.math.max

/**
 * Pure-Kotlin state machine for high-precision acceleration, braking, 1/4 mile,
 * and top-speed telemetry timing using OBD-II high-speed polling (010D+010C)
 * fused with 50 Hz longitudinal IMU acceleration.
 */
enum class PerformanceRunType(
    val code: String,
    val title: String,
    val subtitle: String,
    val isLowerBetter: Boolean
) {
    ZERO_TO_60("0_60", "0–60 km/h", "Standstill sprint", true),
    ZERO_TO_100("0_100", "0–100 km/h", "Full throttle pull", true),
    SIXTY_TO_ZERO("60_0_BRAKE", "60–0 km/h Brake", "Stopping distance & time", true),
    QUARTER_MILE("QUARTER_MILE", "1/4 Mile", "402.3 m run & trap speed", true),
    TOP_SPEED("TOP_SPEED", "Top Speed", "Max captured velocity", false);

    companion object {
        fun fromCode(code: String): PerformanceRunType =
            entries.firstOrNull { it.code == code } ?: ZERO_TO_60
    }
}

data class PerformanceResult(
    val runType: PerformanceRunType,
    val timeSec: Double,
    val distanceMeters: Double,
    val peakSpeedKmh: Double,
    val peakRpm: Int,
    val peakPowerKw: Double,
    val peakTorqueNm: Double
)

sealed interface PerformancePhase {
    data object Idle : PerformancePhase
    data class Armed(val message: String, val waitingForStop: Boolean = false) : PerformancePhase
    data class ReadyToBrake(val message: String) : PerformancePhase
    data class Running(
        val runType: PerformanceRunType,
        val elapsedSec: Double,
        val currentSpeedKmh: Double,
        val distanceMeters: Double,
        val peakSpeedKmh: Double,
        val peakRpm: Int,
        val peakPowerKw: Double,
        val peakTorqueNm: Double
    ) : PerformancePhase

    data class Completed(val result: PerformanceResult) : PerformancePhase
}

class PerformanceCalculator {

    companion object {
        const val QUARTER_MILE_METERS = 402.336
        private const val LAUNCH_SPEED_THRESHOLD_KMH = 3.0
        private const val STOP_COMPLETE_SPEED_KMH = 2.0
        private const val BRAKE_ARM_SPEED_KMH = 60.0
    }

    var activeType: PerformanceRunType = PerformanceRunType.ZERO_TO_60
        private set

    var phase: PerformancePhase = PerformancePhase.Idle
        private set

    private var standstillConfirmed = false
    private var startMs: Long = 0L
    private var lastStepMs: Long = 0L
    private var lastObdSpeedUpdatedMs: Long = -1L
    private var lastObdSpeedKmh: Double = 0.0
    private var fusedSpeedKmh: Double = 0.0
    private var prevSpeedKmh: Double = 0.0
    private var prevStepMs: Long = 0L
    private var distanceMeters: Double = 0.0
    private var peakSpeedKmh: Double = 0.0
    private var peakRpm: Int = 0
    private var peakPowerKw: Double = 0.0
    private var peakTorqueNm: Double = 0.0

    fun arm(type: PerformanceRunType, initialSpeedKmh: Double = 0.0) {
        activeType = type
        startMs = 0L
        lastStepMs = 0L
        lastObdSpeedUpdatedMs = -1L
        lastObdSpeedKmh = initialSpeedKmh
        fusedSpeedKmh = initialSpeedKmh
        prevSpeedKmh = initialSpeedKmh
        prevStepMs = 0L
        distanceMeters = 0.0
        peakSpeedKmh = initialSpeedKmh
        peakRpm = 0
        peakPowerKw = 0.0
        peakTorqueNm = 0.0
        standstillConfirmed = initialSpeedKmh <= LAUNCH_SPEED_THRESHOLD_KMH

        phase = when (type) {
            PerformanceRunType.ZERO_TO_60,
            PerformanceRunType.ZERO_TO_100,
            PerformanceRunType.QUARTER_MILE -> {
                if (standstillConfirmed) {
                    PerformancePhase.Armed("Armed — Launch whenever ready")
                } else {
                    PerformancePhase.Armed("Come to a stop (≤ 3 km/h) to arm launch", waitingForStop = true)
                }
            }
            PerformanceRunType.SIXTY_TO_ZERO -> {
                if (initialSpeedKmh >= BRAKE_ARM_SPEED_KMH) {
                    PerformancePhase.ReadyToBrake("At speed — brake firmly to standstill!")
                } else {
                    PerformancePhase.Armed("Accelerate past 60 km/h to arm braking timer")
                }
            }
            PerformanceRunType.TOP_SPEED -> {
                PerformancePhase.Armed("Armed — Ride to capture peak velocity")
            }
        }
    }

    fun disarm() {
        phase = PerformancePhase.Idle
    }

    fun finishTopSpeed(): PerformancePhase {
        val current = phase
        if (activeType == PerformanceRunType.TOP_SPEED && current is PerformancePhase.Running) {
            val result = PerformanceResult(
                runType = PerformanceRunType.TOP_SPEED,
                timeSec = current.elapsedSec.coerceAtLeast(0.1),
                distanceMeters = current.distanceMeters,
                peakSpeedKmh = peakSpeedKmh,
                peakRpm = peakRpm,
                peakPowerKw = peakPowerKw,
                peakTorqueNm = peakTorqueNm
            )
            phase = PerformancePhase.Completed(result)
        }
        return phase
    }

    /**
     * Advances the state machine with either a high-speed OBD update or 50 Hz IMU tick.
     */
    fun step(
        timestampMs: Long,
        obdSpeedKmh: Double,
        speedUpdatedMs: Long = 0L,
        rpm: Int = 0,
        powerKw: Double = 0.0,
        torqueNm: Double = 0.0,
        longitudinalG: Float = 0f
    ): PerformancePhase {
        val current = phase
        if (current is PerformancePhase.Idle || current is PerformancePhase.Completed) {
            return current
        }

        val dtSec = if (lastStepMs > 0L && timestampMs > lastStepMs) {
            ((timestampMs - lastStepMs) / 1000.0).coerceIn(0.001, 2.0)
        } else {
            0.0
        }

        // Fuse OBD speed updates with short-window 50 Hz IMU accel dead-reckoning
        val isNewObdFrame = speedUpdatedMs == 0L || speedUpdatedMs != lastObdSpeedUpdatedMs
        if (isNewObdFrame) {
            lastObdSpeedUpdatedMs = speedUpdatedMs
            lastObdSpeedKmh = obdSpeedKmh
            fusedSpeedKmh = obdSpeedKmh
        } else if (dtSec > 0.0) {
            val deltaKmh = longitudinalG.toDouble() * 9.80665 * dtSec * 3.6
            val minBound = (lastObdSpeedKmh - 14.0).coerceAtLeast(0.0)
            val maxBound = lastObdSpeedKmh + 14.0
            fusedSpeedKmh = (fusedSpeedKmh + deltaKmh).coerceIn(minBound, maxBound)
        }

        when (activeType) {
            PerformanceRunType.ZERO_TO_60 -> stepSprint(timestampMs, dtSec, obdSpeedKmh, fusedSpeedKmh, rpm, powerKw, torqueNm, longitudinalG, 60.0)
            PerformanceRunType.ZERO_TO_100 -> stepSprint(timestampMs, dtSec, obdSpeedKmh, fusedSpeedKmh, rpm, powerKw, torqueNm, longitudinalG, 100.0)
            PerformanceRunType.QUARTER_MILE -> stepQuarterMile(timestampMs, dtSec, obdSpeedKmh, fusedSpeedKmh, rpm, powerKw, torqueNm, longitudinalG)
            PerformanceRunType.SIXTY_TO_ZERO -> stepBraking(timestampMs, dtSec, fusedSpeedKmh, rpm, powerKw, torqueNm, longitudinalG)
            PerformanceRunType.TOP_SPEED -> stepTopSpeed(timestampMs, dtSec, fusedSpeedKmh, rpm, powerKw, torqueNm)
        }

        prevSpeedKmh = fusedSpeedKmh
        prevStepMs = timestampMs
        lastStepMs = timestampMs
        return phase
    }

    private fun stepSprint(
        timestampMs: Long,
        dtSec: Double,
        obdSpeedKmh: Double,
        speedKmh: Double,
        rpm: Int,
        powerKw: Double,
        torqueNm: Double,
        longitudinalG: Float,
        targetSpeedKmh: Double
    ) {
        when (phase) {
            is PerformancePhase.Armed -> {
                if (!standstillConfirmed) {
                    if (obdSpeedKmh <= LAUNCH_SPEED_THRESHOLD_KMH) {
                        standstillConfirmed = true
                        phase = PerformancePhase.Armed("Armed — Launch whenever ready")
                    }
                    return
                }

                val imuLaunch = longitudinalG >= 0.25f && rpm >= 2000 && speedKmh >= 1.0
                if (speedKmh > LAUNCH_SPEED_THRESHOLD_KMH || imuLaunch) {
                    startMs = if (prevStepMs > 0L && prevSpeedKmh < speedKmh && speedKmh > LAUNCH_SPEED_THRESHOLD_KMH) {
                        interpolateTimestamp(prevStepMs, prevSpeedKmh, timestampMs, speedKmh, LAUNCH_SPEED_THRESHOLD_KMH)
                    } else {
                        timestampMs
                    }
                    distanceMeters = 0.0
                    peakSpeedKmh = speedKmh
                    peakRpm = rpm
                    peakPowerKw = powerKw
                    peakTorqueNm = torqueNm
                    phase = buildRunning(timestampMs, speedKmh)
                }
            }

            is PerformancePhase.Running -> {
                val prevDist = distanceMeters
                if (dtSec > 0.0) {
                    distanceMeters += ((prevSpeedKmh + speedKmh) * 0.5 / 3.6) * dtSec
                }
                peakSpeedKmh = max(peakSpeedKmh, speedKmh)
                peakRpm = max(peakRpm, rpm)
                peakPowerKw = max(peakPowerKw, powerKw)
                peakTorqueNm = max(peakTorqueNm, torqueNm)

                if (speedKmh >= targetSpeedKmh) {
                    val finishMs = if (prevStepMs > 0L && speedKmh > prevSpeedKmh) {
                        interpolateTimestamp(prevStepMs, prevSpeedKmh, timestampMs, speedKmh, targetSpeedKmh)
                    } else {
                        timestampMs
                    }
                    val totalTimeSec = ((finishMs - startMs) / 1000.0).coerceAtLeast(0.05)
                    // Interpolate distance back to target crossing if needed
                    val frac = if (timestampMs > prevStepMs) {
                        ((finishMs - prevStepMs).toDouble() / (timestampMs - prevStepMs)).coerceIn(0.0, 1.0)
                    } else 1.0
                    val exactDist = prevDist + (distanceMeters - prevDist) * frac
                    phase = PerformancePhase.Completed(
                        PerformanceResult(
                            runType = activeType,
                            timeSec = totalTimeSec,
                            distanceMeters = exactDist,
                            peakSpeedKmh = peakSpeedKmh,
                            peakRpm = peakRpm,
                            peakPowerKw = peakPowerKw,
                            peakTorqueNm = peakTorqueNm
                        )
                    )
                } else {
                    phase = buildRunning(timestampMs, speedKmh)
                }
            }

            else -> Unit
        }
    }

    private fun stepQuarterMile(
        timestampMs: Long,
        dtSec: Double,
        obdSpeedKmh: Double,
        speedKmh: Double,
        rpm: Int,
        powerKw: Double,
        torqueNm: Double,
        longitudinalG: Float
    ) {
        when (phase) {
            is PerformancePhase.Armed -> {
                if (!standstillConfirmed) {
                    if (obdSpeedKmh <= LAUNCH_SPEED_THRESHOLD_KMH) {
                        standstillConfirmed = true
                        phase = PerformancePhase.Armed("Armed — Launch for 1/4 mile run")
                    }
                    return
                }
                val imuLaunch = longitudinalG >= 0.25f && rpm >= 2000 && speedKmh >= 1.0
                if (speedKmh > LAUNCH_SPEED_THRESHOLD_KMH || imuLaunch) {
                    startMs = if (prevStepMs > 0L && prevSpeedKmh < speedKmh && speedKmh > LAUNCH_SPEED_THRESHOLD_KMH) {
                        interpolateTimestamp(prevStepMs, prevSpeedKmh, timestampMs, speedKmh, LAUNCH_SPEED_THRESHOLD_KMH)
                    } else {
                        timestampMs
                    }
                    distanceMeters = 0.0
                    peakSpeedKmh = speedKmh
                    peakRpm = rpm
                    peakPowerKw = powerKw
                    peakTorqueNm = torqueNm
                    phase = buildRunning(timestampMs, speedKmh)
                }
            }

            is PerformancePhase.Running -> {
                val prevDist = distanceMeters
                if (dtSec > 0.0) {
                    distanceMeters += ((prevSpeedKmh + speedKmh) * 0.5 / 3.6) * dtSec
                }
                peakSpeedKmh = max(peakSpeedKmh, speedKmh)
                peakRpm = max(peakRpm, rpm)
                peakPowerKw = max(peakPowerKw, powerKw)
                peakTorqueNm = max(peakTorqueNm, torqueNm)

                if (distanceMeters >= QUARTER_MILE_METERS && distanceMeters > prevDist) {
                    val finishMs = if (prevStepMs > 0L) {
                        interpolateTimestamp(prevStepMs, prevDist, timestampMs, distanceMeters, QUARTER_MILE_METERS)
                    } else {
                        timestampMs
                    }
                    val totalTimeSec = ((finishMs - startMs) / 1000.0).coerceAtLeast(0.1)
                    phase = PerformancePhase.Completed(
                        PerformanceResult(
                            runType = PerformanceRunType.QUARTER_MILE,
                            timeSec = totalTimeSec,
                            distanceMeters = QUARTER_MILE_METERS,
                            peakSpeedKmh = peakSpeedKmh,
                            peakRpm = peakRpm,
                            peakPowerKw = peakPowerKw,
                            peakTorqueNm = peakTorqueNm
                        )
                    )
                } else {
                    phase = buildRunning(timestampMs, speedKmh)
                }
            }

            else -> Unit
        }
    }

    private fun stepBraking(
        timestampMs: Long,
        dtSec: Double,
        speedKmh: Double,
        rpm: Int,
        powerKw: Double,
        torqueNm: Double,
        longitudinalG: Float
    ) {
        when (phase) {
            is PerformancePhase.Armed -> {
                if (speedKmh >= BRAKE_ARM_SPEED_KMH) {
                    phase = PerformancePhase.ReadyToBrake("At speed — brake firmly to standstill!")
                }
            }

            is PerformancePhase.ReadyToBrake -> {
                val decelTriggered = speedKmh < BRAKE_ARM_SPEED_KMH &&
                    (longitudinalG <= -0.15f || speedKmh <= 58.0)
                if (decelTriggered) {
                    startMs = if (prevStepMs > 0L && prevSpeedKmh >= BRAKE_ARM_SPEED_KMH && speedKmh < prevSpeedKmh) {
                        interpolateTimestamp(prevStepMs, prevSpeedKmh, timestampMs, speedKmh, BRAKE_ARM_SPEED_KMH)
                    } else {
                        timestampMs
                    }
                    val postCrossSec = ((timestampMs - startMs).coerceAtLeast(0L)) / 1000.0
                    distanceMeters = ((BRAKE_ARM_SPEED_KMH + speedKmh) * 0.5 / 3.6) * postCrossSec
                    peakSpeedKmh = max(prevSpeedKmh, BRAKE_ARM_SPEED_KMH)
                    peakRpm = rpm
                    peakPowerKw = powerKw
                    peakTorqueNm = torqueNm
                    phase = buildRunning(timestampMs, speedKmh)
                }
            }

            is PerformancePhase.Running -> {
                if (speedKmh > BRAKE_ARM_SPEED_KMH + 3.0) {
                    distanceMeters = 0.0
                    phase = PerformancePhase.ReadyToBrake("At speed — brake firmly to standstill!")
                    return
                }
                if (dtSec > 0.0) {
                    distanceMeters += ((prevSpeedKmh + speedKmh) * 0.5 / 3.6) * dtSec
                }
                peakSpeedKmh = max(peakSpeedKmh, speedKmh)
                peakRpm = max(peakRpm, rpm)
                peakPowerKw = max(peakPowerKw, powerKw)
                peakTorqueNm = max(peakTorqueNm, torqueNm)

                if (speedKmh <= STOP_COMPLETE_SPEED_KMH) {
                    val finishMs = if (prevStepMs > 0L && prevSpeedKmh > speedKmh) {
                        interpolateTimestamp(prevStepMs, prevSpeedKmh, timestampMs, speedKmh, 0.0)
                    } else {
                        timestampMs
                    }
                    val totalTimeSec = ((finishMs - startMs) / 1000.0).coerceAtLeast(0.1)
                    phase = PerformancePhase.Completed(
                        PerformanceResult(
                            runType = PerformanceRunType.SIXTY_TO_ZERO,
                            timeSec = totalTimeSec,
                            distanceMeters = distanceMeters,
                            peakSpeedKmh = peakSpeedKmh,
                            peakRpm = peakRpm,
                            peakPowerKw = peakPowerKw,
                            peakTorqueNm = peakTorqueNm
                        )
                    )
                } else {
                    phase = buildRunning(timestampMs, speedKmh)
                }
            }

            else -> Unit
        }
    }

    private fun stepTopSpeed(
        timestampMs: Long,
        dtSec: Double,
        speedKmh: Double,
        rpm: Int,
        powerKw: Double,
        torqueNm: Double
    ) {
        when (phase) {
            is PerformancePhase.Armed -> {
                if (speedKmh > 5.0) {
                    startMs = timestampMs
                    distanceMeters = 0.0
                    peakSpeedKmh = speedKmh
                    peakRpm = rpm
                    peakPowerKw = powerKw
                    peakTorqueNm = torqueNm
                    phase = buildRunning(timestampMs, speedKmh)
                }
            }
            is PerformancePhase.Running -> {
                if (dtSec > 0.0) {
                    distanceMeters += ((prevSpeedKmh + speedKmh) * 0.5 / 3.6) * dtSec
                }
                peakSpeedKmh = max(peakSpeedKmh, speedKmh)
                peakRpm = max(peakRpm, rpm)
                peakPowerKw = max(peakPowerKw, powerKw)
                peakTorqueNm = max(peakTorqueNm, torqueNm)
                phase = buildRunning(timestampMs, speedKmh)
            }
            else -> Unit
        }
    }

    private fun buildRunning(timestampMs: Long, speedKmh: Double): PerformancePhase.Running {
        return PerformancePhase.Running(
            runType = activeType,
            elapsedSec = ((timestampMs - startMs).coerceAtLeast(0L)) / 1000.0,
            currentSpeedKmh = speedKmh,
            distanceMeters = distanceMeters,
            peakSpeedKmh = peakSpeedKmh,
            peakRpm = peakRpm,
            peakPowerKw = peakPowerKw,
            peakTorqueNm = peakTorqueNm
        )
    }

    private fun interpolateTimestamp(
        t0: Long,
        v0: Double,
        t1: Long,
        v1: Double,
        targetV: Double
    ): Long {
        if (t1 <= t0 || v1 == v0) return t1
        val ratio = ((targetV - v0) / (v1 - v0)).coerceIn(0.0, 1.0)
        return t0 + ((t1 - t0) * ratio).toLong()
    }
}
