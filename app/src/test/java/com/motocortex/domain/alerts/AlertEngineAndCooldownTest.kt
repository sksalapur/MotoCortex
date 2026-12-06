package com.motocortex.domain.alerts

import com.motocortex.core.model.AlertType
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AlertEngineAndCooldownTest {

    @Test
    fun `CRITICAL alert enforces exact 5 minute cooldown window`() {
        val manager = AlertCooldownManager()
        val t0 = 1_000_000L

        assertTrue(manager.shouldFire(AlertType.OVERHEAT, AlertPriority.CRITICAL, t0))
        manager.recordFired(AlertType.OVERHEAT, AlertPriority.CRITICAL, t0)

        // Blocked within < 300_000ms
        assertFalse(manager.shouldFire(AlertType.OVERHEAT, AlertPriority.CRITICAL, t0 + 60_000L))
        assertFalse(manager.shouldFire(AlertType.OVERHEAT, AlertPriority.CRITICAL, t0 + 299_999L))

        // Allowed again at >= 300_000ms
        assertTrue(manager.shouldFire(AlertType.OVERHEAT, AlertPriority.CRITICAL, t0 + 300_000L))
    }

    @Test
    fun `ADVISORY alerts track independent per-type 5 minute cooldowns`() {
        val manager = AlertCooldownManager()
        val t0 = 5_000_000L

        manager.recordFired(AlertType.COLD_REVVING, AlertPriority.ADVISORY, t0)
        assertFalse(manager.shouldFire(AlertType.COLD_REVVING, AlertPriority.ADVISORY, t0 + 120_000L))

        // Different advisory type remains allowed immediately
        assertTrue(manager.shouldFire(AlertType.ENGINE_LUGGING, AlertPriority.ADVISORY, t0 + 120_000L))
    }

    @Test
    fun `INFORMATIONAL alerts fire once per session even past 5 minute mark`() {
        val manager = AlertCooldownManager()
        val t0 = 1_000_000L

        assertTrue(manager.shouldFire(AlertType.WARM_UP_COMPLETE, AlertPriority.INFORMATIONAL, t0))
        manager.recordFired(AlertType.WARM_UP_COMPLETE, AlertPriority.INFORMATIONAL, t0)

        // Even hours later in the same session, INFO alerts stay suppressed
        assertFalse(manager.shouldFire(AlertType.WARM_UP_COMPLETE, AlertPriority.INFORMATIONAL, t0 + 3_600_000L))
    }

    @Test
    fun `reset clears both cooldown map and informational firedOnce set`() {
        val manager = AlertCooldownManager()
        val t0 = 1_000_000L

        manager.recordFired(AlertType.OVER_REV, AlertPriority.CRITICAL, t0)
        manager.recordFired(AlertType.WARM_UP_COMPLETE, AlertPriority.INFORMATIONAL, t0)
        assertFalse(manager.shouldFire(AlertType.OVER_REV, AlertPriority.CRITICAL, t0 + 1000L))
        assertFalse(manager.shouldFire(AlertType.WARM_UP_COMPLETE, AlertPriority.INFORMATIONAL, t0 + 1000L))

        manager.reset()
        assertTrue(manager.shouldFire(AlertType.OVER_REV, AlertPriority.CRITICAL, t0 + 1000L))
        assertTrue(manager.shouldFire(AlertType.WARM_UP_COMPLETE, AlertPriority.INFORMATIONAL, t0 + 1000L))
    }

    @Test
    fun `downshift over-rev AlertType and priorities are distinct and ordered`() {
        assertTrue(AlertType.entries.contains(AlertType.COLD_REVVING))
        assertTrue(AlertType.entries.contains(AlertType.OVER_REV))
        assertTrue(AlertType.entries.contains(AlertType.ENGINE_LUGGING))
        assertTrue(AlertPriority.CRITICAL.ordinal < AlertPriority.ADVISORY.ordinal)
        assertTrue(AlertPriority.ADVISORY.ordinal < AlertPriority.INFORMATIONAL.ordinal)
    }
}
