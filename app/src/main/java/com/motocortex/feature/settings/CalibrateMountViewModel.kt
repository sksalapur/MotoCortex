package com.motocortex.feature.settings

import androidx.lifecycle.ViewModel
import com.motocortex.domain.trip.CalibrationState
import com.motocortex.domain.trip.SensorFusionManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

@HiltViewModel
class CalibrateMountViewModel @Inject constructor(
    private val sensorFusionManager: SensorFusionManager
) : ViewModel() {

    val rawAccel: StateFlow<FloatArray> = sensorFusionManager.rawAccel
    val calibrationState: StateFlow<CalibrationState> = sensorFusionManager.calibrationState
    val isCalibrated: StateFlow<Boolean> = sensorFusionManager.isCalibrated

    fun startListening() = sensorFusionManager.startListening()
    fun stopListening() = sensorFusionManager.stopListening()
    fun calibrate() = sensorFusionManager.calibrateMount()
}
