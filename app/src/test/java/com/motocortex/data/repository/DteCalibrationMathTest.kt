package com.motocortex.data.repository

import com.motocortex.domain.metrics.FuelEconomyCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DteCalibrationMathTest {

    @Test
    fun `calibrating 30 km target DTE on 40 km per L sets 0_75 L remaining fuel`() {
        val result = DteCalibrationMath.computeFromTargetDte(
            targetDteKm = 30.0,
            baselineMileageKmL = 40.0,
            tankCapacityL = 14.0
        )

        assertEquals(0.75, result.remainingFuelL, 1e-6)
        assertEquals(40.0, result.baselineMileageKmL, 1e-6)
        assertEquals(30.0, result.resultingDteKm, 1e-4)
        assertFalse(result.wasClampedToTank)
    }

    @Test
    fun `calibrating target DTE above tank capacity clamps cleanly to full tank`() {
        val result = DteCalibrationMath.computeFromTargetDte(
            targetDteKm = 700.0,
            baselineMileageKmL = 40.0,
            tankCapacityL = 14.0
        )

        assertEquals(14.0, result.remainingFuelL, 1e-6)
        assertEquals(560.0, result.resultingDteKm, 1e-4)
        assertTrue(result.wasClampedToTank)
    }

    @Test
    fun `calculator syncs calibrated DTE and scales smoothly on partial refuel`() {
        val calc = FuelEconomyCalculator(
            tankCapacityL = 14.0,
            initialRemainingFuelL = 13.84,
            baselineMileageKmL = 40.0
        )

        // Match bike cluster 30 km @ 40 km/L
        calc.calibrateFuelAndBaseline(remainingLitres = 0.75, newBaselineMileageKmL = 40.0)
        assertEquals(0.75, calc.currentSnapshot.remainingFuelL, 1e-6)
        assertEquals(30.0, calc.currentSnapshot.dteKm ?: 0.0, 1e-4)

        // Simulate logging +4.0 L partial refill
        calc.setRemainingFuel(0.75 + 4.0)
        assertEquals(4.75, calc.currentSnapshot.remainingFuelL, 1e-6)
        assertEquals(190.0, calc.currentSnapshot.dteKm ?: 0.0, 1e-4)
    }
}
