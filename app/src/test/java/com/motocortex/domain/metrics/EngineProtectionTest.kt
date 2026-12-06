package com.motocortex.domain.metrics

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EngineProtectionTest {

    @Test
    fun `detects cold revving only when coolant below warmUpTempC and RPM above 4500`() {
        val eval = EngineProtectionEvaluator()

        val coldHighRpm = eval.evaluate(
            rpm = 5200.0,
            speedKmh = 35.0,
            coolantTempC = 42.0,
            throttlePct = 40.0,
            engineLoadPct = 55.0,
            currentGear = GearState.Gear(2),
            warmUpTempC = 60.0,
            redlineRpm = 8500,
            timestampMs = 1000L
        )
        assertTrue(coldHighRpm.isColdEngine)
        assertTrue(coldHighRpm.isColdRevving)

        val warmedHighRpm = eval.evaluate(
            rpm = 5200.0,
            speedKmh = 55.0,
            coolantTempC = 72.0,
            throttlePct = 40.0,
            engineLoadPct = 55.0,
            currentGear = GearState.Gear(3),
            warmUpTempC = 60.0,
            redlineRpm = 8500,
            timestampMs = 2000L
        )
        assertFalse(warmedHighRpm.isColdEngine)
        assertFalse(warmedHighRpm.isColdRevving)
    }

    @Test
    fun `distinguishes closed-throttle downshift overRev from WOT redline`() {
        val eval = EngineProtectionEvaluator()

        val downshiftOverRev = eval.evaluate(
            rpm = 8850.0,
            speedKmh = 82.0,
            coolantTempC = 85.0,
            throttlePct = 1.5,
            engineLoadPct = 15.0,
            currentGear = GearState.Gear(3),
            warmUpTempC = 60.0,
            redlineRpm = 8500,
            timestampMs = 1000L
        )
        assertTrue(downshiftOverRev.isOverRev)
        assertTrue(downshiftOverRev.isDownshiftOverRev)

        val wotOverRev = eval.evaluate(
            rpm = 8700.0,
            speedKmh = 105.0,
            coolantTempC = 85.0,
            throttlePct = 95.0,
            engineLoadPct = 98.0,
            currentGear = GearState.Gear(4),
            warmUpTempC = 60.0,
            redlineRpm = 8500,
            timestampMs = 2000L
        )
        assertTrue(wotOverRev.isOverRev)
        assertFalse(wotOverRev.isDownshiftOverRev)
    }

    @Test
    fun `engine lugging requires sustained high load at low RPM in higher gear`() {
        val eval = EngineProtectionEvaluator(luggingSustainMs = 1500L)

        val t0 = eval.evaluate(
            rpm = 1800.0,
            speedKmh = 28.0,
            coolantTempC = 82.0,
            throttlePct = 72.0,
            engineLoadPct = 85.0,
            currentGear = GearState.Gear(4),
            warmUpTempC = 60.0,
            redlineRpm = 8500,
            timestampMs = 1000L
        )
        assertFalse("Transient lugging below sustain window should not fire", t0.isEngineLugging)

        val t2 = eval.evaluate(
            rpm = 1850.0,
            speedKmh = 28.0,
            coolantTempC = 82.0,
            throttlePct = 75.0,
            engineLoadPct = 88.0,
            currentGear = GearState.Gear(4),
            warmUpTempC = 60.0,
            redlineRpm = 8500,
            timestampMs = 2700L
        )
        assertTrue("Sustained lugging >= 1500ms must trigger", t2.isEngineLugging)
    }
}
