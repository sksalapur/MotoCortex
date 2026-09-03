package com.motocortex.domain.alerts

/**
 * Priority levels for rider alerts.
 *
 * Determines visual presentation (color, persistence) and
 * audio feedback (tone type) on the HUD.
 */
enum class AlertPriority {
    /** Red banner, stays until dismissed, plays beep. Engine/safety critical. */
    CRITICAL,

    /** Amber pill, auto-dismisses after 10 seconds. Maintenance/wear advisory. */
    ADVISORY,

    /** Green badge, auto-dismisses after 3 seconds. Positive status updates. */
    INFORMATIONAL
}
