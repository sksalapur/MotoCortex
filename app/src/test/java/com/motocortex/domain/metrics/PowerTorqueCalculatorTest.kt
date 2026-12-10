package com.motocortex.domain.metrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PowerTorqueCalculatorTest {

    @Test
    fun `computes plausible TVS Ronin 225 peak torque around 3750 RPM WOT`() {
        val fuelCalc = FuelEconomyCalculator(tankCapacityL = 14.0, displacementCc = 225.9)
        val pwrCalc = PowerTorqueCalculator(smoothingAlpha = 1.0) // unsmoothed step response

        val fuel = fuelCalc.update(
            mafGps = null,
            speedKmh = 45.0,
            timestampMs = 1000L,
            mapKpa = 98.0,
            intakeAirTempC = 30.0,
            rpm = 3750.0
        )

        val out = pwrCalc.update(
            fuelFlowLhr = fuel.fuelFlowLhr,
            rpm = 3750.0,
            engineLoadPct = 100.0
        )

        // Ronin 225 spec peak torque ~19.9 Nm @ 3750 RPM
        assertTrue("Expected ~17..22 Nm, got ${out.torqueNm}", out.torqueNm in 17.0..22.5)
        assertTrue("Expected ~7..9 kW, got ${out.powerKw}", out.powerKw in 6.5..9.5)
    }

    @Test
    fun `computes plausible TVS Ronin 225 peak power around 7750 RPM WOT`() {
        val fuelCalc = FuelEconomyCalculator(tankCapacityL = 14.0, displacementCc = 225.9)
        val pwrCalc = PowerTorqueCalculator(smoothingAlpha = 1.0)

        val fuel = fuelCalc.update(
            mafGps = null,
            speedKmh = 110.0,
            timestampMs = 1000L,
            mapKpa = 95.0,
            intakeAirTempC = 30.0,
            rpm = 7750.0
        )

        val out = pwrCalc.update(
            fuelFlowLhr = fuel.fuelFlowLhr,
            rpm = 7750.0,
            engineLoadPct = 100.0
        )

        // Ronin 225 spec peak power ~15.0 kW / ~20.1 HP @ 7750 RPM
        assertTrue("Expected ~13..17 kW, got ${out.powerKw}", out.powerKw in 13.0..17.0)
        assertTrue("Expected ~17.5..22.5 HP, got ${out.powerHp}", out.powerHp in 17.5..22.8)
    }

    @Test
    fun `EMA smoothing damps sudden RPM spikes`() {
        val calc = PowerTorqueCalculator(smoothingAlpha = 0.3)
        val first = calc.update(fuelFlowLhr = 2.0, rpm = 4000.0, engineLoadPct = 60.0)
        val spike = calc.update(fuelFlowLhr = 4.0, rpm = 4000.0, engineLoadPct = 95.0)
        assertTrue(spike.powerKw > first.powerKw)
        assertTrue("Smoothed step should stay well below full step jump", spike.powerKw < first.powerKw * 1.9)
    }

    @Test
    fun `bounds lagging high-load MAF spikes so Ronin peak torque stays realistic around 19_9 Nm`() {
        val pwrCalc = PowerTorqueCalculator(smoothingAlpha = 0.3)
        // Simulate asynchronous 5 Hz OBD polling where 0110 MAF stays at 3.03 L/h at 3920 RPM & 86.3% load
        var latest = PowerTorqueSnapshot()
        repeat(10) {
            latest = pwrCalc.update(
                fuelFlowLhr = 3.03,
                rpm = 3920.0,
                engineLoadPct = 86.3,
                displacementCc = 225.9
            )
        }
        assertTrue(
            "Expected ~18.5..20.5 Nm instead of >22 Nm spike, got ${latest.torqueNm}",
            latest.torqueNm in 18.5..20.5
        )
        assertTrue("Expected ~7.5..8.8 kW at 3920 RPM, got ${latest.powerKw}", latest.powerKw in 7.5..8.8)
    }

    @Test
    fun `returns zeroes when engine is off`() {
        val calc = PowerTorqueCalculator()
        calc.update(fuelFlowLhr = 2.0, rpm = 4000.0, engineLoadPct = 60.0)
        val off = calc.update(fuelFlowLhr = 0.0, rpm = 0.0, engineLoadPct = 0.0)
        assertEquals(0.0, off.powerKw, 0.0001)
        assertEquals(0.0, off.torqueNm, 0.0001)
    }
}
