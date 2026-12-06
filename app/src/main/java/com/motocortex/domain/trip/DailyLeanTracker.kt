package com.motocortex.domain.trip

import android.content.SharedPreferences
import androidx.compose.runtime.Immutable
import androidx.core.content.edit
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.max

/**
 * Abstraction for key-value persistence so [DailyLeanTracker] can be unit tested
 * on the JVM without Android framework dependencies.
 */
interface DailyPeakStorage {
    fun getString(key: String, default: String): String
    fun getFloat(key: String, default: Float): Float
    fun save(dateKey: String, maxLeft: Float, maxRight: Float, peakBrakingG: Float, peakLateralG: Float)
}

class SharedPrefsDailyPeakStorage(
    private val prefs: SharedPreferences
) : DailyPeakStorage {
    companion object {
        private const val KEY_DATE = "daily_peaks_date"
        private const val KEY_MAX_LEFT = "daily_max_left_lean_deg"
        private const val KEY_MAX_RIGHT = "daily_max_right_lean_deg"
        private const val KEY_PEAK_BRAKING_G = "daily_peak_braking_g"
        private const val KEY_PEAK_LATERAL_G = "daily_peak_lateral_g"
    }

    override fun getString(key: String, default: String): String =
        prefs.getString(key, default) ?: default

    override fun getFloat(key: String, default: Float): Float =
        prefs.getFloat(key, default)

    fun loadDateKey(default: String): String = getString(KEY_DATE, default)
    fun loadMaxLeft(): Float = getFloat(KEY_MAX_LEFT, 0f)
    fun loadMaxRight(): Float = getFloat(KEY_MAX_RIGHT, 0f)
    fun loadPeakBrakingG(): Float = getFloat(KEY_PEAK_BRAKING_G, 0f)
    fun loadPeakLateralG(): Float = getFloat(KEY_PEAK_LATERAL_G, 0f)

    override fun save(
        dateKey: String,
        maxLeft: Float,
        maxRight: Float,
        peakBrakingG: Float,
        peakLateralG: Float
    ) {
        prefs.edit {
            putString(KEY_DATE, dateKey)
            putFloat(KEY_MAX_LEFT, maxLeft)
            putFloat(KEY_MAX_RIGHT, maxRight)
            putFloat(KEY_PEAK_BRAKING_G, peakBrakingG)
            putFloat(KEY_PEAK_LATERAL_G, peakLateralG)
        }
    }
}

/**
 * Tracks daily peak lean angles (Left / Right) and peak G-forces keyed by
 * local calendar date (`YYYY-MM-DD`). Automatically rolls over at midnight
 * and persists across app restarts.
 */
class DailyLeanTracker(
    private val storage: DailyPeakStorage,
    private val dateProvider: () -> String = { LocalDate.now().toString() }
) {
    companion object {
        private const val KEY_DATE = "daily_peaks_date"
        private const val KEY_MAX_LEFT = "daily_max_left_lean_deg"
        private const val KEY_MAX_RIGHT = "daily_max_right_lean_deg"
        private const val KEY_PEAK_BRAKING_G = "daily_peak_braking_g"
        private const val KEY_PEAK_LATERAL_G = "daily_peak_lateral_g"
        private const val LEAN_NOISE_FLOOR_DEG = 0.5f
    }

    private var currentPeaks: DailyPeaks

    init {
        val today = dateProvider()
        val storedDate = storage.getString(KEY_DATE, "")
        currentPeaks = if (storedDate == today) {
            DailyPeaks(
                dateKey = today,
                maxLeftLeanDeg = storage.getFloat(KEY_MAX_LEFT, 0f),
                maxRightLeanDeg = storage.getFloat(KEY_MAX_RIGHT, 0f),
                peakBrakingG = storage.getFloat(KEY_PEAK_BRAKING_G, 0f),
                peakLateralG = storage.getFloat(KEY_PEAK_LATERAL_G, 0f)
            )
        } else {
            DailyPeaks(dateKey = today).also {
                storage.save(today, 0f, 0f, 0f, 0f)
            }
        }
    }

    fun snapshot(): DailyPeaks {
        rolloverIfNewDay()
        return currentPeaks
    }

    /**
     * Records a live sample of lean angle (negative = left, positive = right),
     * braking deceleration G (>= 0), and lateral G magnitude.
     */
    fun recordSample(
        leanAngleDeg: Float,
        brakingG: Float,
        lateralG: Float
    ): DailyPeaks {
        rolloverIfNewDay()

        var changed = false
        var left = currentPeaks.maxLeftLeanDeg
        var right = currentPeaks.maxRightLeanDeg
        var maxBrake = currentPeaks.peakBrakingG
        var maxLat = currentPeaks.peakLateralG

        if (leanAngleDeg < -LEAN_NOISE_FLOOR_DEG) {
            val mag = abs(leanAngleDeg).coerceAtMost(85f)
            if (mag > left) {
                left = mag
                changed = true
            }
        } else if (leanAngleDeg > LEAN_NOISE_FLOOR_DEG) {
            val mag = abs(leanAngleDeg).coerceAtMost(85f)
            if (mag > right) {
                right = mag
                changed = true
            }
        }

        val cleanBraking = brakingG.coerceIn(0f, 2.5f)
        if (cleanBraking > maxBrake) {
            maxBrake = cleanBraking
            changed = true
        }

        val cleanLat = abs(lateralG).coerceIn(0f, 2.5f)
        if (cleanLat > maxLat) {
            maxLat = cleanLat
            changed = true
        }

        if (changed) {
            currentPeaks = currentPeaks.copy(
                maxLeftLeanDeg = left,
                maxRightLeanDeg = right,
                peakBrakingG = maxBrake,
                peakLateralG = maxLat
            )
            storage.save(currentPeaks.dateKey, left, right, maxBrake, maxLat)
        }

        return currentPeaks
    }

    fun reset(): DailyPeaks {
        val today = dateProvider()
        currentPeaks = DailyPeaks(dateKey = today)
        storage.save(today, 0f, 0f, 0f, 0f)
        return currentPeaks
    }

    private fun rolloverIfNewDay() {
        val today = dateProvider()
        if (today != currentPeaks.dateKey) {
            currentPeaks = DailyPeaks(dateKey = today)
            storage.save(today, 0f, 0f, 0f, 0f)
        }
    }
}

@Immutable
data class DailyPeaks(
    val dateKey: String = "",
    val maxLeftLeanDeg: Float = 0f,
    val maxRightLeanDeg: Float = 0f,
    val peakBrakingG: Float = 0f,
    val peakLateralG: Float = 0f
)
