package com.motocortex.feature.hud

import androidx.lifecycle.ViewModel
import com.motocortex.core.bluetooth.ConnectionState
import com.motocortex.core.bluetooth.Elm327Service
import com.motocortex.core.model.AlertEvent
import com.motocortex.core.model.TelemetryState
import com.motocortex.domain.alerts.AlertEngine
import com.motocortex.domain.metrics.DerivedMetrics
import com.motocortex.domain.metrics.DerivedMetricsEngine
import com.motocortex.domain.trip.AutoStopPrompt
import com.motocortex.domain.trip.TripManager
import com.motocortex.domain.trip.TripState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

/**
 * ViewModel for the HUD screen.
 *
 * Exposes connection state, live telemetry data, derived metrics,
 * alert events, and trip recording state for the riding-mode HUD.
 */
@HiltViewModel
class HudViewModel @Inject constructor(
    private val elm327Service: Elm327Service,
    private val derivedMetricsEngine: DerivedMetricsEngine,
    private val alertEngine: AlertEngine,
    private val tripManager: TripManager
) : ViewModel() {

    /** Observable connection lifecycle state. */
    val connectionState: StateFlow<ConnectionState> = elm327Service.connectionState

    /** Live telemetry values for all PIDs with per-field timestamps. */
    val telemetryState: StateFlow<TelemetryState> = elm327Service.telemetryState

    /** Derived metrics: fuel economy, gear, battery health, clutch slip. */
    val derivedMetrics: StateFlow<DerivedMetrics> = derivedMetricsEngine.derivedMetrics

    /** Alert events from the alert engine. */
    val alerts: SharedFlow<AlertEvent> = alertEngine.alerts

    /** Trip recording state. */
    val tripState: StateFlow<TripState> = tripManager.tripState

    /** Auto-stop prompts. */
    val autoStopPrompt: SharedFlow<AutoStopPrompt> = tripManager.autoStopPrompt

    fun startTrip() = tripManager.startTrip()
    fun stopTrip() = tripManager.stopTrip()
    fun keepRecording() = tripManager.keepRecording()
}
