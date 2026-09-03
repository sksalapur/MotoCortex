package com.motocortex.domain.trip

import com.motocortex.data.local.entity.TelemetrySampleEntity
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Computes a rider aggression score (0–100) from a completed trip's telemetry.
 *
 * ## Scoring dimensions (each 0–25, summed to 0–100)
 *
 * 1. **Throttle volatility**: Std dev of throttlePct — erratic throttle = higher score
 * 2. **Shift behavior**: Avg RPM at gear-change points (RPM drops with constant speed)
 *    Higher shift RPM = more aggressive
 * 3. **Braking intensity**: 90th percentile of braking G-force samples
 *    Harder braking = more aggressive
 * 4. **Fuel efficiency**: Trip average km/L relative to a baseline (default 40 km/L for Ronin)
 *    Worse mileage = more aggressive
 *
 * ## Score bands
 * - 0–30: **Eco** (green) — smooth, fuel-efficient riding
 * - 31–60: **Balanced** (amber) — moderate spirited riding
 * - 61–100: **Sport** (red) — aggressive riding style
 */
@Singleton
class RiderScoreCalculator @Inject constructor() {

    companion object {
        private const val DEFAULT_BASELINE_KML = 40.0 // Ronin 225 best-case
    }

    /**
     * Calculates the aggression score from trip telemetry samples.
     *
     * @param samples List of telemetry samples from the trip
     * @param tripAverageKmL Average fuel economy for the trip
     * @param baselineKmL Theoretical best fuel economy for the bike
     * @return Aggression score 0–100
     */
    fun calculateScore(
        samples: List<TelemetrySampleEntity>,
        tripAverageKmL: Double,
        baselineKmL: Double = DEFAULT_BASELINE_KML
    ): RiderScore {
        if (samples.size < 10) {
            return RiderScore(0f, RiderBand.ECO, 0f, 0, 0f)
        }

        // 1. Throttle volatility (0–25)
        val throttleValues = samples.map { it.throttlePct.toDouble() }
        val throttleStdDev = stdDev(throttleValues)
        // Normalize: 0 stddev = 0 points, 30+ stddev = 25 points
        val throttleScore = min(25f, (throttleStdDev / 30.0 * 25.0).toFloat())

        // 2. Shift behavior — detect gear changes (RPM drops > 1000 with speed delta < 5 km/h)
        val shiftRpms = mutableListOf<Int>()
        for (i in 1 until samples.size) {
            val rpmDrop = samples[i - 1].rpm - samples[i].rpm
            val speedDelta = abs(samples[i].speedKmh - samples[i - 1].speedKmh)
            if (rpmDrop > 1000 && speedDelta < 5) {
                shiftRpms.add(samples[i - 1].rpm) // RPM before the shift
            }
        }
        val avgShiftRpm = if (shiftRpms.isNotEmpty()) shiftRpms.average() else 3000.0
        // Normalize: 3000 RPM = 0 pts, 8000+ RPM = 25 pts
        val shiftScore = min(25f, ((avgShiftRpm - 3000.0) / 5000.0 * 25.0).toFloat().coerceAtLeast(0f))

        // 3. Braking intensity — 90th percentile of braking G values
        val brakingValues = samples.mapNotNull { it.leanAngleDeg } // Lean data exists = sensor active
        // Since we don't have braking G stored directly, use speed deceleration as proxy
        val decelerations = mutableListOf<Float>()
        for (i in 1 until samples.size) {
            val timeDelta = (samples[i].timestampMs - samples[i - 1].timestampMs) / 1000.0
            if (timeDelta > 0) {
                val speedDeltaMs = (samples[i - 1].speedKmh - samples[i].speedKmh) / 3.6 // m/s
                val gForce = (speedDeltaMs / timeDelta / 9.81).toFloat()
                if (gForce > 0) decelerations.add(gForce)
            }
        }
        val p90Braking = if (decelerations.size >= 10) {
            decelerations.sorted()[(decelerations.size * 0.9).toInt()]
        } else 0f
        // Normalize: 0 G = 0 pts, 0.8 G+ = 25 pts
        val brakingScore = min(25f, (p90Braking / 0.8f * 25f))

        // 4. Fuel efficiency — ratio to baseline
        val fuelScore = if (tripAverageKmL > 0 && baselineKmL > 0) {
            val ratio = tripAverageKmL / baselineKmL // 1.0 = perfect, 0.5 = twice as much fuel
            // Lower ratio = more aggressive; ratio 1.0 = 0 pts, ratio 0.25 = 25 pts
            min(25f, ((1.0 - ratio.coerceAtMost(1.0)) * 33.3).toFloat())
        } else 0f

        val totalScore = (throttleScore + shiftScore + brakingScore + fuelScore).coerceIn(0f, 100f)

        val band = when {
            totalScore <= 30f -> RiderBand.ECO
            totalScore <= 60f -> RiderBand.BALANCED
            else -> RiderBand.SPORT
        }

        // Max lean angle from trip
        val maxLean = samples.mapNotNull { it.leanAngleDeg }.maxOfOrNull { abs(it) } ?: 0f

        // Hard braking events (> 0.5G)
        val hardBrakingCount = decelerations.count { it > 0.5f }

        return RiderScore(
            score = totalScore,
            band = band,
            maxLeanAngle = maxLean,
            hardBrakingEvents = hardBrakingCount,
            avgShiftRpm = avgShiftRpm.toFloat()
        )
    }

    private fun stdDev(values: List<Double>): Double {
        if (values.size < 2) return 0.0
        val mean = values.average()
        val sumSquares = values.sumOf { (it - mean) * (it - mean) }
        return sqrt(sumSquares / (values.size - 1))
    }
}

data class RiderScore(
    val score: Float,
    val band: RiderBand,
    val maxLeanAngle: Float,
    val hardBrakingEvents: Int,
    val avgShiftRpm: Float
)

enum class RiderBand {
    ECO, BALANCED, SPORT
}
