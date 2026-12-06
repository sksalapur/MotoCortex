package com.motocortex.domain.trip

import com.motocortex.data.local.entity.TelemetrySampleEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sin

class RiderScoreCalculatorTest {

    private val calculator = RiderScoreCalculator()

    @Test
    fun `smooth warmed-up ride scores high precision rating and serializes breakdown`() {
        val samples = (0 until 40).map { i ->
            TelemetrySampleEntity(
                tripId = "smooth",
                timestampMs = i * 1000L,
                speedKmh = 58 + (sin(i * 0.2) * 4).toInt(),
                rpm = 4800 + (sin(i * 0.2) * 300).toInt(),
                coolantTempC = 82,
                throttlePct = 36f + sin(i * 0.2f) * 2f,
                engineLoadPct = 42f,
                leanAngleDeg = sin(i * 0.25f) * 18f
            )
        }

        val result = calculator.calculateScore(
            samples = samples,
            tripAverageKmL = 42.0,
            baselineKmL = 40.0,
            shiftRpm = 6500,
            redlineRpm = 8500,
            warmUpTempC = 65.0
        )

        assertTrue("Expected >= 85 score but got ${result.score}", result.score >= 85f)
        assertEquals(RiderBand.ECO, result.band)

        val restored = RiderScoreBreakdown.fromJson(result.breakdown.toJson())
        assertNotNull(restored)
        assertEquals(result.breakdown.smoothnessScore, restored!!.smoothnessScore, 0.05f)
        assertEquals(0, restored.coldRevEvents)
    }

    @Test
    fun `cold revving, throttle spikes, and hard braking lower discipline and smoothness scores`() {
        val samples = (0 until 30).map { i ->
            val coldRev = i < 15
            val spikeSpeed = if (i % 2 == 0) 80 else 35
            val tps = if (i % 2 == 0) 90f else 10f
            TelemetrySampleEntity(
                tripId = "rough",
                timestampMs = i * 1000L,
                speedKmh = spikeSpeed,
                rpm = if (coldRev) 7200 else 8600,
                coolantTempC = if (coldRev) 38 else 88,
                throttlePct = tps,
                engineLoadPct = 85f,
                leanAngleDeg = if (i % 3 == 0) 35f else -25f
            )
        }

        val result = calculator.calculateScore(
            samples = samples,
            tripAverageKmL = 22.0,
            baselineKmL = 40.0,
            shiftRpm = 6500,
            redlineRpm = 8500,
            warmUpTempC = 65.0
        )

        assertTrue("Expected < 65 score but got ${result.score}", result.score < 65f)
        assertTrue(result.breakdown.coldRevEvents >= 10)
        assertTrue(result.breakdown.smoothnessScore < 15f)
        assertTrue(result.breakdown.disciplineScore < 15f)
    }

    @Test
    fun `short trip below 10 samples safely returns zeroed score without NaN`() {
        val shortSamples = (0 until 5).map { i ->
            TelemetrySampleEntity(
                tripId = "short",
                timestampMs = i * 1000L,
                speedKmh = 20,
                rpm = 2000,
                coolantTempC = 70,
                throttlePct = 20f,
                engineLoadPct = 25f
            )
        }

        val result = calculator.calculateScore(shortSamples, tripAverageKmL = 35.0)
        assertEquals(0f, result.score, 0.001f)
    }
}
