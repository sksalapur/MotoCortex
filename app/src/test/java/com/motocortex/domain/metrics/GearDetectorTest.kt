package com.motocortex.domain.metrics

import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class GearDetectorTest {

    private lateinit var detector: GearDetector

    // Representative TVS Ronin 225 calibrated speedKmh / rpm bands
    private val roninRatios = mapOf(
        1 to (0.0042 to 0.0062),
        2 to (0.0072 to 0.0094),
        3 to (0.0102 to 0.0124),
        4 to (0.0130 to 0.0156),
        5 to (0.0162 to 0.0195)
    )

    @Before
    fun setup() {
        detector = GearDetector()
    }

    @Test
    fun `returns Uncalibrated when calibration map is empty or telemetry is null`() {
        detector.update(speedKmh = 45.0, rpm = 4000.0)
        assertEquals(GearState.Uncalibrated, detector.currentGear.value)
        assertEquals("--", detector.currentGear.value.displayText())

        detector.loadCalibration(roninRatios, totalGears = 5)
        detector.update(speedKmh = null, rpm = 4000.0)
        assertEquals(GearState.Uncalibrated, detector.currentGear.value)

        detector.update(speedKmh = 40.0, rpm = null)
        assertEquals(GearState.Uncalibrated, detector.currentGear.value)
    }

    @Test
    fun `returns Neutral at standstill even when engine is revved with clutch pulled`() {
        detector.loadCalibration(roninRatios, totalGears = 5)

        detector.update(speedKmh = 0.0, rpm = 0.0)
        assertEquals(GearState.Neutral, detector.currentGear.value)
        assertEquals("N", detector.currentGear.value.displayText())

        detector.update(speedKmh = 2.4, rpm = 3200.0)
        assertEquals(GearState.Neutral, detector.currentGear.value)
    }

    @Test
    fun `detects all 5 gears cleanly using speedKmh divided by rpm convention`() {
        detector.loadCalibration(roninRatios, totalGears = 5)

        // 1st: 20 / 4000 = 0.0050
        detector.update(speedKmh = 20.0, rpm = 4000.0)
        assertEquals(GearState.Gear(1), detector.currentGear.value)

        // 2nd: 32 / 3900 = 0.0082
        detector.update(speedKmh = 32.0, rpm = 3900.0)
        assertEquals(GearState.Gear(2), detector.currentGear.value)

        // 3rd: 45 / 4000 = 0.01125
        detector.update(speedKmh = 45.0, rpm = 4000.0)
        assertEquals(GearState.Gear(3), detector.currentGear.value)

        // 4th: 72 / 4850 = 0.01484
        detector.update(speedKmh = 72.0, rpm = 4850.0)
        assertEquals(GearState.Gear(4), detector.currentGear.value)
        assertEquals("4", detector.currentGear.value.displayText())

        // 5th: 90 / 5000 = 0.0180
        detector.update(speedKmh = 90.0, rpm = 5000.0)
        assertEquals(GearState.Gear(5), detector.currentGear.value)
    }

    @Test
    fun `returns BetweenGears when ratio falls in gap between calibrated bands`() {
        detector.loadCalibration(roninRatios, totalGears = 5)

        // 39.2 / 4000 = 0.0098 sits between Gear 2 max (0.0094) and Gear 3 min (0.0102)
        detector.update(speedKmh = 39.2, rpm = 4000.0)
        assertEquals(GearState.BetweenGears, detector.currentGear.value)
        assertEquals("–", detector.currentGear.value.displayText())
    }

    @Test
    fun `guards against near-zero rpm division at moving speed`() {
        detector.loadCalibration(roninRatios, totalGears = 5)
        detector.update(speedKmh = 15.0, rpm = 0.4)
        assertEquals(GearState.Neutral, detector.currentGear.value)
    }
}
