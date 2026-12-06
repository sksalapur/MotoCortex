package com.motocortex.feature.hud

import androidx.lifecycle.ViewModel
import com.motocortex.core.bluetooth.ConnectionState
import com.motocortex.core.bluetooth.Elm327Service
import com.motocortex.core.model.AlertEvent
import com.motocortex.core.model.TelemetryState
import com.motocortex.data.preferences.CockpitPreferences
import com.motocortex.data.preferences.CockpitUiConfig
import com.motocortex.domain.alerts.AlertEngine
import com.motocortex.domain.metrics.DerivedMetrics
import com.motocortex.domain.metrics.DerivedMetricsEngine
import com.motocortex.domain.trip.AutoStopPrompt
import com.motocortex.domain.trip.DailyPeaks
import com.motocortex.domain.trip.SensorData
import com.motocortex.domain.trip.SensorFusionManager
import com.motocortex.domain.trip.TripManager
import com.motocortex.domain.trip.TripState
import com.motocortex.ui.theme.HudLayout
import com.motocortex.ui.theme.HudPalette
import com.motocortex.ui.theme.LiquidGlassMode
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

/**
 * ViewModel for the HUD cockpit screen.
 */
@HiltViewModel
class HudViewModel @Inject constructor(
    private val elm327Service: Elm327Service,
    private val derivedMetricsEngine: DerivedMetricsEngine,
    private val alertEngine: AlertEngine,
    private val tripManager: TripManager,
    private val sensorFusionManager: SensorFusionManager,
    private val cockpitPreferences: CockpitPreferences
) : ViewModel() {

    val connectionState: StateFlow<ConnectionState> = elm327Service.connectionState
    val telemetryState: StateFlow<TelemetryState> = elm327Service.telemetryState
    val derivedMetrics: StateFlow<DerivedMetrics> = derivedMetricsEngine.derivedMetrics
    val alerts: SharedFlow<AlertEvent> = alertEngine.alerts
    val tripState: StateFlow<TripState> = tripManager.tripState
    val autoStopPrompt: SharedFlow<AutoStopPrompt> = tripManager.autoStopPrompt
    val sensorData: StateFlow<SensorData> = sensorFusionManager.sensorData
    val dailyPeaks: StateFlow<DailyPeaks> = sensorFusionManager.dailyPeaks
    val uiConfig: StateFlow<CockpitUiConfig> = cockpitPreferences.config

    fun startTrip() = tripManager.startTrip()
    fun stopTrip() = tripManager.stopTrip()
    fun keepRecording() = tripManager.keepRecording()
    fun resetDailyPeaks() = sensorFusionManager.resetDailyPeaks()

    fun setHudLayout(layout: HudLayout) = cockpitPreferences.setHudLayout(layout)
    fun setHudPalette(palette: HudPalette) = cockpitPreferences.setHudPalette(palette)
    fun setShiftLightEnabled(enabled: Boolean) = cockpitPreferences.setShiftLightEnabled(enabled)
    fun setShowGForcePod(show: Boolean) = cockpitPreferences.setShowGForcePod(show)
    fun setRideModeEnabled(enabled: Boolean) = cockpitPreferences.setRideModeEnabled(enabled)
    fun setLiquidGlassMode(mode: LiquidGlassMode) = cockpitPreferences.setLiquidGlassMode(mode)
    fun togglePowerUnit() = cockpitPreferences.setPowerUnitKw(!uiConfig.value.powerUnitKw)
}
