package com.motocortex.domain.metrics

import androidx.compose.runtime.Immutable
import kotlin.math.roundToInt

/**
 * Pure Kotlin evaluator for engine mechanical safety conditions:
 * - Cold revving (excessive RPM before coolant reaches `warmUpTempC`)
 * - Over-rev & closed-throttle downshift over-rev (`rpm > redlineRpm && throttle < 5%`)
 * - Engine lugging (sustained high load/throttle at low RPM in gear >= 2)
 */
class EngineProtectionEvaluator(
    private val coldRevRpmThreshold: Double = DEFAULT_COLD_REV_RPM,
    private val luggingMaxRpm: Double = DEFAULT_LUGGING_MAX_RPM,
    private val luggingMinSpeedKmh: Double = DEFAULT_LUGGING_MIN_SPEED_KMH,
    private val luggingSustainMs: Long = DEFAULT_LUGGING_SUSTAIN_MS
) {
    companion object {
        const val DEFAULT_COLD_REV_RPM = 4500.0
        const val DEFAULT_LUGGING_MAX_RPM = 2200.0
        const val DEFAULT_LUGGING_MIN_SPEED_KMH = 12.0
        const val DEFAULT_LUGGING_SUSTAIN_MS = 1500L
        const val CLOSED_THROTTLE_DOWNSHIFT_PCT = 5.0
    }

    private var luggingConditionStartMs: Long = 0L

    fun evaluate(
        rpm: Double?,
        speedKmh: Double?,
        coolantTempC: Double?,
        throttlePct: Double?,
        engineLoadPct: Double?,
        currentGear: GearState,
        warmUpTempC: Double,
        redlineRpm: Int,
        timestampMs: Long
    ): EngineProtectionStatus {
        val isColdEngine = coolantTempC != null && coolantTempC < warmUpTempC
        val isColdRevving = isColdEngine && rpm != null && rpm > coldRevRpmThreshold

        val isOverRev = rpm != null && rpm > redlineRpm.toDouble()
        val isDownshiftOverRev = isOverRev && throttlePct != null && throttlePct < CLOSED_THROTTLE_DOWNSHIFT_PCT

        val luggingRaw = currentGear is GearState.Gear &&
            currentGear.number >= 2 &&
            speedKmh != null && speedKmh >= luggingMinSpeedKmh &&
            rpm != null && rpm in 600.0..luggingMaxRpm &&
            ((throttlePct != null && throttlePct >= 55.0) || (engineLoadPct != null && engineLoadPct >= 75.0))

        val isEngineLugging = if (luggingRaw) {
            if (luggingConditionStartMs == 0L) {
                luggingConditionStartMs = timestampMs
            }
            (timestampMs - luggingConditionStartMs) >= luggingSustainMs
        } else {
            luggingConditionStartMs = 0L
            false
        }

        return EngineProtectionStatus(
            isColdEngine = isColdEngine,
            isColdRevving = isColdRevving,
            isOverRev = isOverRev,
            isDownshiftOverRev = isDownshiftOverRev,
            isEngineLugging = isEngineLugging,
            coolantTempC = coolantTempC?.roundToInt(),
            rpm = rpm?.roundToInt(),
            gearNumber = (currentGear as? GearState.Gear)?.number
        )
    }

    fun reset() {
        luggingConditionStartMs = 0L
    }
}

@Immutable
data class EngineProtectionStatus(
    val isColdEngine: Boolean = false,
    val isColdRevving: Boolean = false,
    val isOverRev: Boolean = false,
    val isDownshiftOverRev: Boolean = false,
    val isEngineLugging: Boolean = false,
    val coolantTempC: Int? = null,
    val rpm: Int? = null,
    val gearNumber: Int? = null
)
