package com.motocortex.data.preferences

import android.content.Context
import android.content.SharedPreferences
import com.motocortex.ui.theme.HudLayout
import com.motocortex.ui.theme.HudPalette
import com.motocortex.ui.theme.LiquidGlassMode
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

enum class RouteMapPreference(val id: String) {
    AUTO("auto"),
    OSM_MAP("osm_map"),
    SPEED_TRACE("speed_trace");

    companion object {
        fun fromId(id: String?): RouteMapPreference? =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) }
    }
}

@androidx.compose.runtime.Immutable
data class CockpitUiConfig(
    val hudLayout: HudLayout = HudLayout.NEO,
    val hudPalette: HudPalette = HudPalette.OLED_CYAN,
    val shiftLightEnabled: Boolean = true,
    val showGForcePod: Boolean = true,
    val rideModeEnabled: Boolean = false,
    val powerUnitKw: Boolean = true,
    val externalImuEnabled: Boolean = false,
    val externalImuPort: Int = 49155,
    val liquidGlassMode: LiquidGlassMode = LiquidGlassMode.FULL,
    val routeMapPreference: RouteMapPreference = RouteMapPreference.AUTO
)

/**
 * Persisted preferences for the Cockpit HUD layout, color palette, overlays,
 * RIDE mode simplification, unit toggles, and optional external IMU listener.
 */
@Singleton
class CockpitPreferences @Inject constructor(
    @ApplicationContext context: Context
) {
    companion object {
        private const val PREFS_NAME = "cockpit_prefs"
        private const val KEY_LAYOUT = "hud_layout"
        private const val KEY_PALETTE = "hud_palette"
        private const val KEY_SHIFT_LIGHT = "shift_light_enabled"
        private const val KEY_GFORCE_POD = "show_gforce_pod"
        private const val KEY_RIDE_MODE = "ride_mode_enabled"
        private const val KEY_POWER_KW = "power_unit_kw"
        private const val KEY_EXTERNAL_IMU = "external_imu_enabled"
        private const val KEY_LIQUID_GLASS = "liquid_glass_mode"
        private const val KEY_ROUTE_MAP_MODE = "route_map_mode"
    }

    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _config = MutableStateFlow(loadConfig())
    val config: StateFlow<CockpitUiConfig> = _config.asStateFlow()

    private fun loadConfig(): CockpitUiConfig {
        return CockpitUiConfig(
            hudLayout = HudLayout.fromId(prefs.getString(KEY_LAYOUT, HudLayout.NEO.id)) ?: HudLayout.NEO,
            hudPalette = HudPalette.fromId(prefs.getString(KEY_PALETTE, HudPalette.OLED_CYAN.id))
                ?: HudPalette.OLED_CYAN,
            shiftLightEnabled = prefs.getBoolean(KEY_SHIFT_LIGHT, true),
            showGForcePod = prefs.getBoolean(KEY_GFORCE_POD, true),
            rideModeEnabled = prefs.getBoolean(KEY_RIDE_MODE, false),
            powerUnitKw = prefs.getBoolean(KEY_POWER_KW, true),
            externalImuEnabled = prefs.getBoolean(KEY_EXTERNAL_IMU, false),
            liquidGlassMode = LiquidGlassMode.fromId(
                prefs.getString(KEY_LIQUID_GLASS, LiquidGlassMode.FULL.id)
            ) ?: LiquidGlassMode.FULL,
            routeMapPreference = RouteMapPreference.fromId(
                prefs.getString(KEY_ROUTE_MAP_MODE, RouteMapPreference.AUTO.id)
            ) ?: RouteMapPreference.AUTO
        )
    }

    fun setHudLayout(layout: HudLayout) {
        prefs.edit().putString(KEY_LAYOUT, layout.id).apply()
        _config.value = _config.value.copy(hudLayout = layout)
    }

    fun setHudPalette(palette: HudPalette) {
        prefs.edit().putString(KEY_PALETTE, palette.id).apply()
        _config.value = _config.value.copy(hudPalette = palette)
    }

    fun setShiftLightEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SHIFT_LIGHT, enabled).apply()
        _config.value = _config.value.copy(shiftLightEnabled = enabled)
    }

    fun setShowGForcePod(show: Boolean) {
        prefs.edit().putBoolean(KEY_GFORCE_POD, show).apply()
        _config.value = _config.value.copy(showGForcePod = show)
    }

    fun setRideModeEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_RIDE_MODE, enabled).apply()
        _config.value = _config.value.copy(rideModeEnabled = enabled)
    }

    fun setPowerUnitKw(useKw: Boolean) {
        prefs.edit().putBoolean(KEY_POWER_KW, useKw).apply()
        _config.value = _config.value.copy(powerUnitKw = useKw)
    }

    fun setExternalImuEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_EXTERNAL_IMU, enabled).apply()
        _config.value = _config.value.copy(externalImuEnabled = enabled)
    }

    fun setLiquidGlassMode(mode: LiquidGlassMode) {
        prefs.edit().putString(KEY_LIQUID_GLASS, mode.id).apply()
        _config.value = _config.value.copy(liquidGlassMode = mode)
    }

    fun setRouteMapPreference(mode: RouteMapPreference) {
        prefs.edit().putString(KEY_ROUTE_MAP_MODE, mode.id).apply()
        _config.value = _config.value.copy(routeMapPreference = mode)
    }

    /** Reloads config from disk after a backup restore commits new SharedPreferences values. */
    fun reload() {
        _config.value = loadConfig()
    }

    /**
     * Applies debug intent extra (`debug_hud_theme`) cleanly without overwriting disk defaults.
     * Supports single layout IDs ("neo", "apex", "fighter", "track"), palette IDs ("daylight",
     * "racing_amber", "avionics_green", "oled_cyan"), or `<layout>_<palette>` / `<layout>_daylight`.
     */
    fun applyDebugThemeOverride(rawTheme: String?) {
        if (rawTheme.isNullOrBlank()) return
        val tokens = rawTheme.lowercase().split("_", ",", "+", ":")
        var updated = _config.value

        HudLayout.fromId(rawTheme)?.let { updated = updated.copy(hudLayout = it) }
        HudPalette.fromId(rawTheme)?.let { updated = updated.copy(hudPalette = it) }

        for (token in tokens) {
            HudLayout.fromId(token)?.let { updated = updated.copy(hudLayout = it) }
            HudPalette.fromId(token)?.let { updated = updated.copy(hudPalette = it) }
            if (token == "ridemode" || token == "ride") {
                updated = updated.copy(rideModeEnabled = true)
            }
            if (token == "glasslite" || token == "lite") {
                updated = updated.copy(liquidGlassMode = LiquidGlassMode.LITE)
            } else if (token == "glassoff" || token == "noglass") {
                updated = updated.copy(liquidGlassMode = LiquidGlassMode.OFF)
            } else if (token == "glassfull") {
                updated = updated.copy(liquidGlassMode = LiquidGlassMode.FULL)
            } else if (token == "camellia") {
                updated = updated.copy(externalImuEnabled = true)
            }
        }
        _config.value = updated
    }
}
