package com.motocortex.domain.performance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PerformanceCalculatorTest {

    @Test
    fun `0 to 60 kmh sprint arms from standstill, launches above 3 kmh, and interpolates finish time`() {
        val calc = PerformanceCalculator()
        calc.arm(PerformanceRunType.ZERO_TO_60, initialSpeedKmh = 0.0)
        assertTrue(calc.phase is PerformancePhase.Armed)

        // Idle sample
        calc.step(1_000L, obdSpeedKmh = 0.0, rpm = 1400)
        assertTrue(calc.phase is PerformancePhase.Armed)

        // Launch crossing 3 km/h smoothly: 0 -> 10 km/h between 1000..1500ms -> 3 km/h crossed at 1150ms
        calc.step(1_500L, obdSpeedKmh = 10.0, rpm = 4800, longitudinalG = 0.45f)
        assertTrue(calc.phase is PerformancePhase.Running)

        calc.step(3_500L, obdSpeedKmh = 45.0, rpm = 7200, powerKw = 14.5, torqueNm = 19.5)
        assertTrue(calc.phase is PerformancePhase.Running)

        // Crosses 60 km/h midpoint between 45 (3500ms) and 75 (5500ms) -> 60 km/h at 4500ms
        val done = calc.step(5_500L, obdSpeedKmh = 75.0, rpm = 8100, powerKw = 15.2, torqueNm = 19.8)
        assertTrue(done is PerformancePhase.Completed)
        val result = (done as PerformancePhase.Completed).result
        assertEquals(PerformanceRunType.ZERO_TO_60, result.runType)
        // start ~1150ms, end ~4500ms -> ~3.35s
        assertEquals(3.35, result.timeSec, 0.05)
        assertEquals(8100, result.peakRpm)
        assertEquals(15.2, result.peakPowerKw, 0.01)
    }

    @Test
    fun `60 to 0 braking run requires exceeding 60 kmh then measures decel stopping distance`() {
        val calc = PerformanceCalculator()
        calc.arm(PerformanceRunType.SIXTY_TO_ZERO, initialSpeedKmh = 40.0)
        assertTrue(calc.phase is PerformancePhase.Armed)

        // Reach 62 km/h -> ReadyToBrake
        val ready = calc.step(1_000L, obdSpeedKmh = 62.0)
        assertTrue(ready is PerformancePhase.ReadyToBrake)

        // Start braking hard below 60 km/h
        val running = calc.step(1_200L, obdSpeedKmh = 52.0, longitudinalG = -0.8f)
        assertTrue(running is PerformancePhase.Running)

        calc.step(2_200L, obdSpeedKmh = 24.0, longitudinalG = -0.82f)
        val done = calc.step(3_100L, obdSpeedKmh = 0.0, longitudinalG = -0.6f)
        assertTrue(done is PerformancePhase.Completed)
        val res = (done as PerformancePhase.Completed).result
        assertTrue(res.timeSec > 1.5 && res.timeSec < 2.5)
        assertTrue(res.distanceMeters > 10.0)
    }

    @Test
    fun `quarter mile captures 402m crossing distance cleanly`() {
        val calc = PerformanceCalculator()
        calc.arm(PerformanceRunType.QUARTER_MILE, initialSpeedKmh = 0.0)
        calc.step(0L, obdSpeedKmh = 0.0)
        calc.step(500L, obdSpeedKmh = 20.0)

        var t = 500L
        var speed = 20.0
        while (calc.phase !is PerformancePhase.Completed && t < 30_000L) {
            t += 500L
            speed = (speed + 12.0).coerceAtMost(120.0)
            calc.step(t, obdSpeedKmh = speed, rpm = 7800, powerKw = 15.0)
        }

        assertTrue(calc.phase is PerformancePhase.Completed)
        val result = (calc.phase as PerformancePhase.Completed).result
        assertEquals(PerformanceCalculator.QUARTER_MILE_METERS, result.distanceMeters, 0.01)
        assertTrue(result.timeSec in 12.0..20.0)
    }

    @Test
    fun `arming sprint while moving waits for full standstill`() {
        val calc = PerformanceCalculator()
        calc.arm(PerformanceRunType.ZERO_TO_60, initialSpeedKmh = 25.0)
        val armed = calc.phase as PerformancePhase.Armed
        assertTrue(armed.waitingForStop)

        calc.step(1_000L, obdSpeedKmh = 22.0)
        assertTrue((calc.phase as PerformancePhase.Armed).waitingForStop)

        calc.step(2_000L, obdSpeedKmh = 2.0)
        assertTrue(!(calc.phase as PerformancePhase.Armed).waitingForStop)
    }
}
