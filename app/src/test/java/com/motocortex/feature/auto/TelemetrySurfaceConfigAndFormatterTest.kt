package com.motocortex.feature.auto

import com.motocortex.core.bluetooth.ConnectionState
import com.motocortex.core.model.TelemetryState
import com.motocortex.data.local.entity.BikeProfileEntity
import com.motocortex.data.preferences.TelemetrySurfaceMetric
import com.motocortex.data.preferences.TelemetrySurfaceSelectionMath
import com.motocortex.domain.metrics.DerivedMetrics
import com.motocortex.domain.metrics.GearState
import com.motocortex.domain.trip.DailyPeaks
import com.motocortex.domain.trip.TripState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TelemetrySurfaceConfigAndFormatterTest {

    @Test
    fun `auto metric removal prunes dependent widget metric cleanly while keeping non-empty sets`() {
        val auto = listOf(
            TelemetrySurfaceMetric.SPEED,
            TelemetrySurfaceMetric.RPM_GEAR,
            TelemetrySurfaceMetric.COOLANT
        )
        val widget = listOf(TelemetrySurfaceMetric.COOLANT, TelemetrySurfaceMetric.SPEED)

        val (nextAuto, nextWidget) = TelemetrySurfaceSelectionMath.toggleAutoMetric(
            currentAuto = auto,
            currentWidget = widget,
            target = TelemetrySurfaceMetric.COOLANT
        )
        assertEquals(listOf(TelemetrySurfaceMetric.SPEED, TelemetrySurfaceMetric.RPM_GEAR), nextAuto)
        assertEquals(listOf(TelemetrySurfaceMetric.SPEED), nextWidget)

        // Cannot deselect the very last auto metric
        val (oneAuto, _) = TelemetrySurfaceSelectionMath.toggleAutoMetric(
            currentAuto = listOf(TelemetrySurfaceMetric.SPEED),
            currentWidget = listOf(TelemetrySurfaceMetric.SPEED),
            target = TelemetrySurfaceMetric.SPEED
        )
        assertEquals(listOf(TelemetrySurfaceMetric.SPEED), oneAuto)
    }

    @Test
    fun `widget metric enforces max 4 subset of active auto metrics`() {
        val auto = TelemetrySurfaceMetric.entries.toList()
        val fullWidget = listOf(
            TelemetrySurfaceMetric.SPEED,
            TelemetrySurfaceMetric.COOLANT,
            TelemetrySurfaceMetric.DTE_FUEL,
            TelemetrySurfaceMetric.LEAN_PEAKS
        )

        val (unchanged, addedFifth) = TelemetrySurfaceSelectionMath.toggleWidgetMetric(
            currentAuto = auto,
            currentWidget = fullWidget,
            target = TelemetrySurfaceMetric.BATTERY
        )
        assertFalse(addedFifth)
        assertEquals(4, unchanged.size)

        // Replacing after removing one succeeds cleanly
        val (reduced, removedOne) = TelemetrySurfaceSelectionMath.toggleWidgetMetric(
            currentAuto = auto,
            currentWidget = fullWidget,
            target = TelemetrySurfaceMetric.SPEED
        )
        assertTrue(removedOne)
        val (added, ok) = TelemetrySurfaceSelectionMath.toggleWidgetMetric(
            currentAuto = auto,
            currentWidget = reduced,
            target = TelemetrySurfaceMetric.BATTERY
        )
        assertTrue(ok)
        assertEquals(4, added.size)
        assertTrue(TelemetrySurfaceMetric.BATTERY in added)
    }

    @Test
    fun `formatter respects disconnect gating, kW vs HP unit toggle, and stored DTE`() {
        val profile = BikeProfileEntity(
            profileId = "p1",
            bikeName = "TVS Ronin 225",
            fuelTankCapacityL = 14.0,
            gearCount = 5,
            remainingFuelL = 0.75,
            baselineMileageKmL = 40.0
        )

        val offline = TelemetrySurfaceFormatter.formatAll(
            metrics = listOf(TelemetrySurfaceMetric.SPEED, TelemetrySurfaceMetric.POWER_TORQUE, TelemetrySurfaceMetric.DTE_FUEL),
            connectionState = ConnectionState.Disconnected,
            telemetry = TelemetryState(speedKmh = 60.0),
            derived = DerivedMetrics(powerKw = 9.0, powerHp = 12.1, torqueNm = 19.5),
            peaks = DailyPeaks(),
            tripState = TripState.Idle,
            storedProfile = profile,
            activeDtcCount = 0,
            powerUnitKw = false
        )
        assertEquals("-- km/h", offline[0].primaryValue)
        assertEquals("-- HP", offline[1].primaryValue)
        assertEquals("30 km est", offline[2].primaryValue)

        val live = TelemetrySurfaceFormatter.formatAll(
            metrics = listOf(TelemetrySurfaceMetric.SPEED, TelemetrySurfaceMetric.POWER_TORQUE, TelemetrySurfaceMetric.RPM_GEAR),
            connectionState = ConnectionState.Live("ISO 15765-4 CAN", "ELM327 v1.5"),
            telemetry = TelemetryState(speedKmh = 72.0, rpm = 4850.0),
            derived = DerivedMetrics(
                powerKw = 7.7,
                powerHp = 10.3,
                torqueNm = 15.2,
                currentGear = GearState.Gear(4)
            ),
            peaks = DailyPeaks(),
            tripState = TripState.Idle,
            storedProfile = profile,
            activeDtcCount = 0,
            powerUnitKw = false
        )
        assertEquals("72 km/h", live[0].primaryValue)
        assertEquals("10.3 HP", live[1].primaryValue)
        assertEquals("15.2 Nm", live[1].secondarySubtitle)
        assertEquals("4850 RPM", live[2].primaryValue)
        assertEquals("Gear 4", live[2].secondarySubtitle)
    }
}
