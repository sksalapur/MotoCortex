package com.motocortex.core.model

import androidx.compose.runtime.Immutable
import com.motocortex.domain.alerts.AlertPriority

/**
 * Represents a rider-facing alert event triggered by the [AlertEngine].
 */
@Immutable
data class AlertEvent(
    val type: AlertType,
    val priority: AlertPriority,
    val title: String,
    val message: String,
    val timestamp: Long = System.currentTimeMillis()
)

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
    ECO_ACHIEVED,

    /** High RPM (> 4500 RPM) while coolant is still below warmUpTempC. */
    COLD_REVVING,

    /** Engine exceeded redline or closed-throttle downshift over-rev (`rpm > redlineRpm && throttle < 5%`). */
    OVER_REV,

    /** Sustained high load / throttle at low RPM in higher gears. */
    ENGINE_LUGGING
}
