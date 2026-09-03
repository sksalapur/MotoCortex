package com.motocortex.core.model

import com.motocortex.domain.alerts.AlertPriority

/**
 * Represents a rider-facing alert event triggered by the [AlertEngine].
 *
 * Each event carries a human-readable title and message that
 * translates raw telemetry anomalies into actionable rider insights.
 */
data class AlertEvent(
    val type: AlertType,
    val priority: AlertPriority,
    val title: String,
    val message: String,
    val timestamp: Long = System.currentTimeMillis()
)

/**
 * Types of alerts the engine can generate.
 *
 * Each type maps to a specific telemetry condition and has a
 * default priority, but the [AlertEngine] may override priority
 * based on severity thresholds.
 */
enum class AlertType {
    /** Coolant > 105°C — immediate risk of engine damage. */
    OVERHEAT,

    /** Battery cranking voltage critically low. */
    BATTERY_WEAK,

    /** Charging system not producing adequate voltage at RPM. */
    CHARGING_FAILURE,

    /** Regulator/rectifier overcharging — battery damage risk. */
    OVERCHARGING,

    /** Sustained clutch slip detected — clutch wear warning. */
    CLUTCH_SLIP,

    /** Long-term fuel trim indicates persistent lean condition. */
    LEAN_CONDITION,

    /** Coolant has reached normal operating temperature. */
    WARM_UP_COMPLETE,

    /** Trip average mileage exceeds eco threshold. */
    ECO_ACHIEVED
}
