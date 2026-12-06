package com.motocortex.domain.trip

import androidx.compose.runtime.Immutable
import com.motocortex.data.local.entity.TelemetrySampleEntity
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Multi-dimensional **Rider Rating (0–100, higher = cleaner/safer/more refined riding)**
 * evaluated across 4 balanced dimensions (each 0–25 pts):
 *
 * 1. **Smoothness (0–25)**: Progressive throttle transitions + avoidance of sudden brake stabs (>0.55g)
 * 2. **Throttle & RPM Discipline (0–25)**: Warm-up respect (`< warmUpTempC` at high RPM),
 *    redline avoidance, and disciplined shift timing relative to `shiftRpm`
 * 3. **Cornering & Lean Safety (0–25)**: Smooth lean progression without abrupt wobble spikes or harsh brake/throttle snap mid-lean
 * 4. **Efficiency & Mechanical Care (0–25)**: Fuel mileage relative to bike baseline, lugging avoidance, & safe coolant ceiling (`<= 104°C`)
 */
@Singleton
class RiderScoreCalculator @Inject constructor() {

    companion object {
        private const val DEFAULT_BASELINE_KML = 40.0
        private const val DEFAULT_SHIFT_RPM = 6500
        private const val DEFAULT_REDLINE_RPM = 8500
        private const val DEFAULT_WARMUP_TEMP_C = 65.0
    }

    fun calculateScore(
        samples: List<TelemetrySampleEntity>,
        tripAverageKmL: Double,
        baselineKmL: Double = DEFAULT_BASELINE_KML,
        shiftRpm: Int = DEFAULT_SHIFT_RPM,
        redlineRpm: Int = DEFAULT_REDLINE_RPM,
        warmUpTempC: Double = DEFAULT_WARMUP_TEMP_C
    ): RiderScore {
        if (samples.size < 10) {
            val emptyBreakdown = RiderScoreBreakdown(
                smoothnessScore = 0f,
                disciplineScore = 0f,
                corneringScore = 0f,
                efficiencyCareScore = 0f,
                band = RiderBand.BALANCED.name,
                avgShiftRpm = 0f,
                hardBrakingEvents = 0,
                coldRevEvents = 0
            )
            return RiderScore(
                score = 0f,
                band = RiderBand.BALANCED,
                maxLeanAngle = 0f,
                hardBrakingEvents = 0,
                avgShiftRpm = 0f,
                breakdown = emptyBreakdown
            )
        }

        // 1. Smoothness (0–25): penalize rapid throttle jerks + hard braking (>0.55g)
        val throttleDeltas = mutableListOf<Double>()
        val decelerationsG = mutableListOf<Float>()
        for (i in 1 until samples.size) {
            val dtSec = ((samples[i].timestampMs - samples[i - 1].timestampMs) / 1000.0).coerceAtLeast(0.1)
            val dTps = abs(samples[i].throttlePct - samples[i - 1].throttlePct) / dtSec
            throttleDeltas.add(dTps)

            val speedDropMps = (samples[i - 1].speedKmh - samples[i].speedKmh) / 3.6
            val decelG = (speedDropMps / dtSec / 9.81).toFloat()
            if (decelG > 0f) decelerationsG.add(decelG)
        }
        val avgThrottleJerk = if (throttleDeltas.isNotEmpty()) throttleDeltas.average() else 0.0
        val hardBrakingEvents = decelerationsG.count { it > 0.55f }
        val hardBrakeRate = hardBrakingEvents.toDouble() / samples.size
        // Jerk <= 4 %/s is buttery smooth; 30 %/s loses up to 15 pts; hard brakes lose up to 10 pts
        val jerkPenalty = ((avgThrottleJerk - 4.0).coerceAtLeast(0.0) / 26.0 * 15.0).coerceIn(0.0, 15.0)
        val brakePenalty = (hardBrakeRate * 200.0).coerceIn(0.0, 10.0)
        val smoothnessScore = (25.0 - jerkPenalty - brakePenalty).toFloat().coerceIn(0f, 25f)

        // 2. Throttle & RPM Discipline (0–25)
        val shiftRpms = mutableListOf<Int>()
        for (i in 1 until samples.size) {
            val rpmDrop = samples[i - 1].rpm - samples[i].rpm
            val speedDelta = abs(samples[i].speedKmh - samples[i - 1].speedKmh)
            if (rpmDrop > 900 && speedDelta <= 6) {
                shiftRpms.add(samples[i - 1].rpm)
            }
        }
        val avgShiftRpm = if (shiftRpms.isNotEmpty()) shiftRpms.average() else (shiftRpm * 0.85)
        val coldRevEvents = samples.count {
            it.coolantTempC < warmUpTempC && it.rpm > 4500 && it.speedKmh > 0
        }
        val overRevEvents = samples.count { it.rpm >= redlineRpm }
        val coldRevPenalty = (coldRevEvents.toDouble() / samples.size * 120.0).coerceIn(0.0, 12.0)
        val overRevPenalty = (overRevEvents.toDouble() / samples.size * 140.0).coerceIn(0.0, 8.0)
        val highShiftPenalty = if (avgShiftRpm > shiftRpm + 500) {
            ((avgShiftRpm - shiftRpm - 500) / 2000.0 * 5.0).coerceIn(0.0, 5.0)
        } else 0.0
        val disciplineScore = (25.0 - coldRevPenalty - overRevPenalty - highShiftPenalty).toFloat().coerceIn(0f, 25f)

        // 3. Cornering & Lean Safety (0–25)
        val leans = samples.mapNotNull { it.leanAngleDeg }
        val maxLean = leans.maxOfOrNull { abs(it) } ?: 0f
        var abruptLeanChanges = 0
        var hardBrakeInDeepLean = 0
        for (i in 1 until samples.size) {
            val l0 = samples[i - 1].leanAngleDeg ?: continue
            val l1 = samples[i].leanAngleDeg ?: continue
            val dtSec = ((samples[i].timestampMs - samples[i - 1].timestampMs) / 1000.0).coerceAtLeast(0.1)
            val rollRate = abs(l1 - l0) / dtSec
            if (rollRate > 38.0) abruptLeanChanges++

            val speedDropMps = (samples[i - 1].speedKmh - samples[i].speedKmh) / 3.6
            val decelG = (speedDropMps / dtSec / 9.81)
            if (abs(l1) >= 28f && decelG >= 0.40) hardBrakeInDeepLean++
        }
        val rollWobblePenalty = (abruptLeanChanges.toDouble() / samples.size * 80.0).coerceIn(0.0, 12.0)
        val trailBrakePenalty = (hardBrakeInDeepLean * 2.5).coerceIn(0.0, 10.0)
        val extremeAnglePenalty = if (maxLean > 48f) min(3.0, (maxLean - 48f) * 0.4) else 0.0
        val corneringScore = (25.0 - rollWobblePenalty - trailBrakePenalty - extremeAnglePenalty).toFloat().coerceIn(0f, 25f)

        // 4. Efficiency & Mechanical Care (0–25)
        val efficiencyPts = if (tripAverageKmL > 0.0 && baselineKmL > 0.0) {
            val ratio = (tripAverageKmL / baselineKmL).coerceIn(0.25, 1.1)
            ((ratio - 0.25) / 0.75 * 17.0).coerceIn(2.0, 17.0)
        } else 12.0
        val luggingSamples = samples.count {
            it.speedKmh >= 15 && it.rpm in 800..2300 && it.throttlePct >= 65f
        }
        val overheatSamples = samples.count { it.coolantTempC >= 106 }
        val lugPenalty = (luggingSamples.toDouble() / samples.size * 50.0).coerceIn(0.0, 4.0)
        val heatPenalty = (overheatSamples.toDouble() / samples.size * 60.0).coerceIn(0.0, 4.0)
        val careBonus = (8.0 - lugPenalty - heatPenalty).coerceIn(0.0, 8.0)
        val efficiencyCareScore = (efficiencyPts + careBonus).toFloat().coerceIn(0f, 25f)

        val totalScore = (smoothnessScore + disciplineScore + corneringScore + efficiencyCareScore)
            .coerceIn(0f, 100f)

        val band = when {
            totalScore >= 85f -> RiderBand.ECO // Smooth / Apex precision (green)
            totalScore >= 65f -> RiderBand.BALANCED
            else -> RiderBand.SPORT // Aggressive / needs care
        }

        val breakdown = RiderScoreBreakdown(
            smoothnessScore = smoothnessScore,
            disciplineScore = disciplineScore,
            corneringScore = corneringScore,
            efficiencyCareScore = efficiencyCareScore,
            band = band.displayName,
            avgShiftRpm = avgShiftRpm.toFloat(),
            hardBrakingEvents = hardBrakingEvents,
            coldRevEvents = coldRevEvents
        )

        return RiderScore(
            score = totalScore,
            band = band,
            maxLeanAngle = maxLean,
            hardBrakingEvents = hardBrakingEvents,
            avgShiftRpm = avgShiftRpm.toFloat(),
            breakdown = breakdown
        )
    }
}

@Immutable
data class RiderScoreBreakdown(
    val smoothnessScore: Float,
    val disciplineScore: Float,
    val corneringScore: Float,
    val efficiencyCareScore: Float,
    val band: String,
    val avgShiftRpm: Float,
    val hardBrakingEvents: Int,
    val coldRevEvents: Int
) {
    fun toJson(): String = JSONObject().apply {
        put("smoothness", smoothnessScore.toDouble())
        put("discipline", disciplineScore.toDouble())
        put("cornering", corneringScore.toDouble())
        put("efficiency", efficiencyCareScore.toDouble())
        put("band", band)
        put("avgShiftRpm", avgShiftRpm.toDouble())
        put("hardBrakingEvents", hardBrakingEvents)
        put("coldRevEvents", coldRevEvents)
    }.toString()

    companion object {
        fun fromJson(json: String?): RiderScoreBreakdown? {
            if (json.isNullOrBlank() || json == "{}") return null
            return try {
                val obj = JSONObject(json)
                if (!obj.has("smoothness")) return null
                RiderScoreBreakdown(
                    smoothnessScore = obj.optDouble("smoothness", 0.0).toFloat(),
                    disciplineScore = obj.optDouble("discipline", 0.0).toFloat(),
                    corneringScore = obj.optDouble("cornering", 0.0).toFloat(),
                    efficiencyCareScore = obj.optDouble("efficiency", 0.0).toFloat(),
                    band = obj.optString("band", "Balanced"),
                    avgShiftRpm = obj.optDouble("avgShiftRpm", 0.0).toFloat(),
                    hardBrakingEvents = obj.optInt("hardBrakingEvents", 0),
                    coldRevEvents = obj.optInt("coldRevEvents", 0)
                )
            } catch (_: Exception) {
                null
            }
        }
    }
}

@Immutable
data class RiderScore(
    val score: Float,
    val band: RiderBand,
    val maxLeanAngle: Float,
    val hardBrakingEvents: Int,
    val avgShiftRpm: Float,
    val breakdown: RiderScoreBreakdown
)

enum class RiderBand(val displayName: String) {
    ECO("Precision"),
    BALANCED("Balanced"),
    SPORT("Spirited")
}
