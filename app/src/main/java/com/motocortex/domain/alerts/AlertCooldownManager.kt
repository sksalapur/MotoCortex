package com.motocortex.domain.alerts

import com.motocortex.core.model.AlertType

/**
 * Manages alert cooldown timers to prevent alert fatigue.
 *
 * Rules:
 * - CRITICAL and ADVISORY alerts: 5-minute cooldown between re-fires
 * - INFORMATIONAL alerts: fire once per ride (reset on app restart)
 *
 * The cooldown map is in-memory only — resets when the process dies,
 * which aligns with "once per ride" semantics for INFO alerts.
 */
class AlertCooldownManager {

    companion object {
        /** 5 minutes in milliseconds. */
        private const val STANDARD_COOLDOWN_MS = 5 * 60 * 1000L
    }

    /** Map of alert type → last-fired timestamp. */
    private val lastFired = mutableMapOf<AlertType, Long>()

    /** Set of informational alerts that have already fired this session. */
    private val firedOnce = mutableSetOf<AlertType>()

    /**
     * Returns true if the given alert type is allowed to fire at the given time.
     *
     * @param type The alert type to check.
     * @param priority The priority level of the alert.
     * @param now Current timestamp in milliseconds.
     */
    fun shouldFire(type: AlertType, priority: AlertPriority, now: Long): Boolean {
        return when (priority) {
            AlertPriority.CRITICAL,
            AlertPriority.ADVISORY -> {
                val lastTime = lastFired[type] ?: 0L
                (now - lastTime) >= STANDARD_COOLDOWN_MS
            }
            AlertPriority.INFORMATIONAL -> {
                type !in firedOnce
            }
        }
    }

    /**
     * Records that the given alert type has been fired at the given time.
     */
    fun recordFired(type: AlertType, priority: AlertPriority, now: Long) {
        lastFired[type] = now
        if (priority == AlertPriority.INFORMATIONAL) {
            firedOnce.add(type)
        }
    }

    /**
     * Resets all cooldowns. Called on new ride session or app restart.
     */
    fun reset() {
        lastFired.clear()
        firedOnce.clear()
    }
}
