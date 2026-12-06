package com.motocortex.domain.metrics

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ClutchSlipDetectorTest {

    private val fourthGearBand = 0.0130 to 0.0156 // midpoint 0.0143

    @Test
    fun `does not trigger before 2 second sustain window completes`() = runTest {
        val detector = ClutchSlipDetector()
        val events = mutableListOf<ClutchSlipEvent>()
        val job = launch(UnconfinedTestDispatcher()) {
            detector.slipEvents.collect { events.add(it) }
        }

        // Start baseline at t=0
        detector.update(throttlePct = 65.0, rpm = 3000.0, speedKmh = 35.0, calibratedRatio = fourthGearBand, timestampMs = 1000L)
        // t=2000 (+1s): rpm jumps +800 RPM/s, actual ratio 35/3800 = 0.0092 (35% deviated)
        detector.update(throttlePct = 70.0, rpm = 3800.0, speedKmh = 35.0, calibratedRatio = fourthGearBand, timestampMs = 2000L)
        // t=3500 (only 1.5s elapsed since slip start at 2000L)
        detector.update(throttlePct = 75.0, rpm = 4900.0, speedKmh = 36.0, calibratedRatio = fourthGearBand, timestampMs = 3500L)

        assertFalse(detector.isSlipDetected)
        assertEquals(0, events.size)
        job.cancel()
    }

    @Test
    fun `emits MODERATE slip event after 2s sustained condition with 500-1000 rpm rate`() = runTest {
        val detector = ClutchSlipDetector()
        val events = mutableListOf<ClutchSlipEvent>()
        val job = launch(UnconfinedTestDispatcher()) {
            detector.slipEvents.collect { events.add(it) }
        }

        detector.update(60.0, 3000.0, 35.0, fourthGearBand, 1000L)
        detector.update(65.0, 3750.0, 35.0, fourthGearBand, 2000L) // +750 RPM/s, slip starts
        detector.update(70.0, 4500.0, 35.0, fourthGearBand, 3000L)
        detector.update(72.0, 5250.0, 35.5, fourthGearBand, 4050L) // +714 RPM/s, >= 2000ms sustained

        assertTrue(detector.isSlipDetected)
        assertEquals(1, events.size)
        assertEquals(ClutchSlipSeverity.MODERATE, events.first().severity)
        job.cancel()
    }

    @Test
    fun `emits HIGH severity slip event when rpm climbs above 1000 rpm per sec`() = runTest {
        val detector = ClutchSlipDetector()
        val events = mutableListOf<ClutchSlipEvent>()
        val job = launch(UnconfinedTestDispatcher()) {
            detector.slipEvents.collect { events.add(it) }
        }

        detector.update(80.0, 3000.0, 36.0, fourthGearBand, 1000L)
        detector.update(85.0, 4300.0, 36.0, fourthGearBand, 2000L) // +1300 RPM/s
        detector.update(85.0, 5600.0, 36.0, fourthGearBand, 3000L)
        detector.update(88.0, 6900.0, 36.0, fourthGearBand, 4100L)

        assertEquals(1, events.size)
        assertEquals(ClutchSlipSeverity.HIGH, events.first().severity)
        job.cancel()
    }

    @Test
    fun `rate limits repeat triggers until all three conditions clear then re-arms`() = runTest {
        val detector = ClutchSlipDetector()
        val events = mutableListOf<ClutchSlipEvent>()
        val job = launch(UnconfinedTestDispatcher()) {
            detector.slipEvents.collect { events.add(it) }
        }

        // First trigger
        detector.update(75.0, 3000.0, 35.0, fourthGearBand, 1000L)
        detector.update(75.0, 4200.0, 35.0, fourthGearBand, 2000L)
        detector.update(75.0, 6600.0, 35.0, fourthGearBand, 4100L)
        assertEquals(1, events.size)

        // Continued slip should NOT fire duplicate events
        detector.update(75.0, 7900.0, 35.0, fourthGearBand, 5200L)
        assertEquals(1, events.size)

        // Partial clear (throttle drops, RPM still deviating) -> still latched
        detector.update(20.0, 5500.0, 45.0, fourthGearBand, 6200L)
        // Full clear: low throttle, falling RPM, ratio aligned (57.2 / 4000 = 0.0143)
        detector.update(10.0, 4000.0, 57.2, fourthGearBand, 7200L)
        assertFalse(detector.isSlipDetected)

        // Second genuine slip event after clearing re-arms
        detector.update(70.0, 5100.0, 40.0, fourthGearBand, 8200L)
        detector.update(70.0, 7400.0, 40.0, fourthGearBand, 10300L)
        assertEquals(2, events.size)
        job.cancel()
    }

    @Test
    fun `reset clears latched slip state and ignores null calibrated ratio`() = runTest {
        val detector = ClutchSlipDetector()
        val events = mutableListOf<ClutchSlipEvent>()
        val job = launch(UnconfinedTestDispatcher()) {
            detector.slipEvents.collect { events.add(it) }
        }

        detector.update(75.0, 3000.0, 35.0, null, 1000L)
        detector.update(75.0, 6500.0, 35.0, null, 3500L)
        assertEquals(0, events.size)

        detector.update(75.0, 3000.0, 35.0, fourthGearBand, 4000L)
        detector.update(75.0, 4200.0, 35.0, fourthGearBand, 5000L)
        detector.update(75.0, 6800.0, 35.0, fourthGearBand, 7200L)
        assertTrue(detector.isSlipDetected)

        detector.reset()
        assertFalse(detector.isSlipDetected)
        job.cancel()
    }
}
