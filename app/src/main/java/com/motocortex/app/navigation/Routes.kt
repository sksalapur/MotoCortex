package com.motocortex.app.navigation

/**
 * Centralized route definitions for the Compose NavHost.
 * Using string constants avoids typos and makes refactoring safe.
 */
object Routes {
    const val HUD = "hud"
    const val HEALTH = "health"
    const val DIAGNOSTICS = "diagnostics"
    const val TRIP = "trip"
    const val PROFILE = "profile"
    const val SETTINGS = "settings"
    const val DEVICE_PICKER = "device_picker"
    const val PROFILE_SETUP = "profile_setup"
    const val GEAR_CALIBRATION = "gear_calibration"
    const val CALIBRATE_MOUNT = "calibrate_mount"
    const val PERFORMANCE_LAB = "performance_lab"
    const val SERVICE_LOG = "service_log"
    const val RIDER_SCORE = "rider_score"
    const val POST_RIDE_SUMMARY = "post_ride_summary/{tripId}"

    fun postRideSummary(tripId: String) = "post_ride_summary/$tripId"
}
