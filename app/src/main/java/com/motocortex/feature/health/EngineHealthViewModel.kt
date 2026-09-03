package com.motocortex.feature.health

import androidx.lifecycle.ViewModel
import com.motocortex.core.bluetooth.Elm327Service
import com.motocortex.core.model.TelemetryState
import com.motocortex.domain.metrics.DerivedMetrics
import com.motocortex.domain.metrics.DerivedMetricsEngine
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

@HiltViewModel
class EngineHealthViewModel @Inject constructor(
    private val elm327Service: Elm327Service,
    private val derivedMetricsEngine: DerivedMetricsEngine
) : ViewModel() {
    val telemetryState: StateFlow<TelemetryState> = elm327Service.telemetryState
    val derivedMetrics: StateFlow<DerivedMetrics> = derivedMetricsEngine.derivedMetrics
}
