package com.motocortex.domain.trip

import org.junit.Assert.assertEquals
import org.junit.Test

private class InMemoryPeakStorage : DailyPeakStorage {
    private val strings = mutableMapOf<String, String>()
    private val floats = mutableMapOf<String, Float>()

    override fun getString(key: String, default: String): String = strings[key] ?: default
    override fun getFloat(key: String, default: Float): Float = floats[key] ?: default

    override fun save(
        dateKey: String,
        maxLeft: Float,
        maxRight: Float,
        peakBrakingG: Float,
        peakLateralG: Float
    ) {
        strings["daily_peaks_date"] = dateKey
        floats["daily_max_left_lean_deg"] = maxLeft
        floats["daily_max_right_lean_deg"] = maxRight
        floats["daily_peak_braking_g"] = peakBrakingG
        floats["daily_peak_lateral_g"] = peakLateralG
    }
}

class DailyLeanTrackerTest {

    @Test
    fun `tracks left and right max lean independently and persists across restarts`() {
        var today = "2026-12-07"
        val storage = InMemoryPeakStorage()
        val tracker1 = DailyLeanTracker(storage) { today }

        tracker1.recordSample(leanAngleDeg = -28.4f, brakingG = 0.45f, lateralG = -0.52f)
        tracker1.recordSample(leanAngleDeg = 31.7f, brakingG = 0.62f, lateralG = 0.59f)
        tracker1.recordSample(leanAngleDeg = -14.0f, brakingG = 0.15f, lateralG = -0.20f)

        // Simulate app restart on same day
        val tracker2 = DailyLeanTracker(storage) { today }
        val snap = tracker2.snapshot()
        assertEquals("2026-12-07", snap.dateKey)
        assertEquals(28.4f, snap.maxLeftLeanDeg, 0.01f)
        assertEquals(31.7f, snap.maxRightLeanDeg, 0.01f)
        assertEquals(0.62f, snap.peakBrakingG, 0.01f)
        assertEquals(0.59f, snap.peakLateralG, 0.01f)
    }

    @Test
    fun `auto resets peaks when local calendar date rolls over at midnight`() {
        var today = "2026-12-07"
        val storage = InMemoryPeakStorage()
        val tracker = DailyLeanTracker(storage) { today }

        tracker.recordSample(leanAngleDeg = -34.0f, brakingG = 0.70f, lateralG = 0.68f)
        assertEquals(34.0f, tracker.snapshot().maxLeftLeanDeg, 0.01f)

        // Midnight rollover
        today = "2026-12-08"
        val nextDay = tracker.snapshot()
        assertEquals("2026-12-08", nextDay.dateKey)
        assertEquals(0f, nextDay.maxLeftLeanDeg, 0.01f)
        assertEquals(0f, nextDay.maxRightLeanDeg, 0.01f)
        assertEquals(0f, nextDay.peakBrakingG, 0.01f)
        assertEquals(0f, nextDay.peakLateralG, 0.01f)
    }

    @Test
    fun `manual reset zeroes peaks immediately`() {
        val storage = InMemoryPeakStorage()
        val tracker = DailyLeanTracker(storage) { "2026-12-07" }
        tracker.recordSample(leanAngleDeg = 22.0f, brakingG = 0.4f, lateralG = 0.35f)
        val after = tracker.reset()
        assertEquals(0f, after.maxRightLeanDeg, 0.01f)
        assertEquals(0f, after.peakBrakingG, 0.01f)
    }
}
