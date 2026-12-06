package com.motocortex.domain.metrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FuelEconomyCalculatorTest {

    @Test
    fun `speed density fallback computes realistic TVS Ronin cruise mileage when MAF is null`() {
        val calc = FuelEconomyCalculator(
            tankCapacityL = 14.0,
            displacementCc = 225.9,
            veCorrectionFactor = 1.0,
            initialRemainingFuelL = 14.0,
            baselineMileageKmL = 40.0
        )

        var snap = calc.update(
            mafGps = null,
            speedKmh = 72.0,
            timestampMs = 1000L,
            mapKpa = 60.0,
            intakeAirTempC = 32.0,
            rpm = 4850.0,
            stftPct = 0.0,
            ltftPct = 0.0
        )
        snap = calc.update(
            mafGps = null,
            speedKmh = 72.0,
            timestampMs = 2000L,
            mapKpa = 60.0,
            intakeAirTempC = 32.0,
            rpm = 4850.0,
            stftPct = 0.0,
            ltftPct = 0.0
        )

        assertEquals(AirflowSource.SPEED_DENSITY, snap.airflowSource)
        assertNotNull(snap.instantKmL)
        assertTrue("Expected Ronin cruise mileage 30..55 km/L, got ${snap.instantKmL}", snap.instantKmL!! in 30.0..55.0)
        assertTrue(snap.remainingFuelL < 14.0)
        assertFalse(snap.isIdling)
    }

    @Test
    fun `uses direct MAF sensor when available and ignores speed density fallback`() {
        val calc = FuelEconomyCalculator(tankCapacityL = 14.0)
        val snap = calc.update(
            mafGps = 4.85,
            speedKmh = 72.0,
            timestampMs = 1000L,
            mapKpa = 99.0,
            rpm = 8000.0
        )
        assertEquals(AirflowSource.SENSOR_MAF, snap.airflowSource)
        val expectedFlow = (4.85 * 3600.0) / (14.7 * 710.0)
        assertEquals(expectedFlow, snap.fuelFlowLhr, 0.01)
    }

    @Test
    fun `setRemainingFuel updates DTE accurately`() {
        val calc = FuelEconomyCalculator(
            tankCapacityL = 14.0,
            initialRemainingFuelL = 2.0,
            baselineMileageKmL = 40.0
        )
        calc.setRemainingFuel(10.0)
        assertEquals(10.0, calc.currentSnapshot.remainingFuelL, 0.001)
        assertEquals(400.0, calc.currentSnapshot.dteKm!!, 0.5)
    }

    @Test
    fun `idling reports isIdling true and null instant mileage`() {
        val calc = FuelEconomyCalculator(tankCapacityL = 14.0)
        val snap = calc.update(
            mafGps = null,
            speedKmh = 0.0,
            timestampMs = 1000L,
            mapKpa = 34.0,
            intakeAirTempC = 35.0,
            rpm = 1350.0
        )
        assertTrue(snap.isIdling)
        assertNull(snap.instantKmL)
    }
}
