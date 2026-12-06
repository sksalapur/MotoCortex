package com.motocortex.domain.metrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class BatteryHealthAnalyzerTest {

    @Test
    fun `cranking verdict classifies CRITICAL below 9_6V after harness offset`() {
        val analyzer = BatteryHealthAnalyzer(voltageOffsetV = 0.3f)

        analyzer.update(voltage = 12.1, rpm = 0.0, timestampMs = 0L)
        analyzer.update(voltage = 9.1, rpm = 950.0, timestampMs = 500L)  // min raw 9.1 + 0.3 = 9.4 < 9.6
        assertNull(analyzer.crankingVerdict) // < 3000ms window

        analyzer.update(voltage = 11.4, rpm = 1400.0, timestampMs = 3600L)
        val verdict = analyzer.crankingVerdict as? BatteryVerdict.Cranking
        assertNotNull(verdict)
        assertEquals(CrankingResult.BATTERY_CRITICAL, verdict!!.result)
        assertEquals(9.1, verdict.rawVoltage, 0.001)
        assertEquals(9.4, verdict.adjustedVoltage, 0.01)
    }

    @Test
    fun `cranking verdict distinguishes ADEQUATE and HEALTHY across 10_5V boundary`() {
        val adequateAnalyzer = BatteryHealthAnalyzer(voltageOffsetV = 0.2f)
        adequateAnalyzer.update(12.2, 0.0, 0L)
        adequateAnalyzer.update(9.8, 1000.0, 1000L) // 10.0 adjusted -> ADEQUATE
        adequateAnalyzer.update(13.2, 1400.0, 4100L)
        assertEquals(
            CrankingResult.BATTERY_ADEQUATE,
            (adequateAnalyzer.crankingVerdict as BatteryVerdict.Cranking).result
        )

        val healthyAnalyzer = BatteryHealthAnalyzer(voltageOffsetV = 0.4f)
        healthyAnalyzer.update(12.6, 0.0, 0L)
        healthyAnalyzer.update(10.4, 1000.0, 1000L) // 10.8 adjusted -> HEALTHY
        healthyAnalyzer.update(13.8, 1500.0, 4100L)
        assertEquals(
            CrankingResult.BATTERY_HEALTHY,
            (healthyAnalyzer.crankingVerdict as BatteryVerdict.Cranking).result
        )
    }

    @Test
    fun `charging test requires 5s sustained RPM above 3000 and flags CHARGING_FAILURE`() {
        val analyzer = BatteryHealthAnalyzer(voltageOffsetV = 0.3f)

        analyzer.update(voltage = 12.2, rpm = 3200.0, timestampMs = 1000L)
        analyzer.update(voltage = 12.4, rpm = 3500.0, timestampMs = 5900L)
        assertNull(analyzer.chargingVerdict) // 4.9s < 5.0s

        // 12.5 + 0.3 = 12.8V < 13.0V -> CHARGING_FAILURE
        analyzer.update(voltage = 12.5, rpm = 3600.0, timestampMs = 6100L)
        val verdict = analyzer.chargingVerdict as? BatteryVerdict.Charging
        assertNotNull(verdict)
        assertEquals(ChargingResult.CHARGING_FAILURE, verdict!!.result)
    }

    @Test
    fun `charging test resets sustain timer when RPM drops below 3000`() {
        val analyzer = BatteryHealthAnalyzer(voltageOffsetV = 0.3f)

        analyzer.update(13.8, 3500.0, 1000L)
        analyzer.update(13.8, 2500.0, 4000L) // Drop below 3000 resets timer
        analyzer.update(13.8, 3500.0, 6500L)
        assertNull(analyzer.chargingVerdict) // Start of restarted 5s sustain window

        analyzer.update(13.9, 4000.0, 11600L) // 11600 - 6500 = 5100ms >= 5000ms
        assertEquals(
            ChargingResult.CHARGING_OK,
            (analyzer.chargingVerdict as BatteryVerdict.Charging).result
        )
    }

    @Test
    fun `charging test detects OVERCHARGING above 14_8V with updated offset`() {
        val analyzer = BatteryHealthAnalyzer(voltageOffsetV = 0.0f)
        analyzer.updateVoltageOffset(0.5f)

        analyzer.update(14.5, 4200.0, 1000L)
        analyzer.update(14.5, 4500.0, 6200L) // 14.5 + 0.5 = 15.0 > 14.8 -> OVERCHARGING

        val verdict = analyzer.chargingVerdict as? BatteryVerdict.Charging
        assertNotNull(verdict)
        assertEquals(ChargingResult.OVERCHARGING, verdict!!.result)
        assertEquals(0.5f, verdict.voltageOffset, 0.001f)
    }

    @Test
    fun `reset clears both cranking and charging verdicts`() {
        val analyzer = BatteryHealthAnalyzer()
        analyzer.update(10.8, 900.0, 1000L)
        analyzer.update(13.9, 3500.0, 4500L)
        analyzer.update(13.9, 3500.0, 9600L)
        assertNotNull(analyzer.crankingVerdict)
        assertNotNull(analyzer.chargingVerdict)

        analyzer.reset()
        assertNull(analyzer.crankingVerdict)
        assertNull(analyzer.chargingVerdict)
    }
}
