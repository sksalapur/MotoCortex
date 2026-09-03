package com.motocortex.feature.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.motocortex.core.bluetooth.ConnectionState
import com.motocortex.core.bluetooth.Elm327Service
import com.motocortex.data.repository.BikeProfileRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class GearCalibrationViewModel @Inject constructor(
    private val elm327Service: Elm327Service,
    private val bikeProfileRepository: BikeProfileRepository
) : ViewModel() {

    val connectionState: StateFlow<ConnectionState> = elm327Service.connectionState
    val telemetryState = elm327Service.telemetryState

    // ── Calibration state ───────────────────────────────────────────

    private val _totalGears = MutableStateFlow(5)
    val totalGears: StateFlow<Int> = _totalGears.asStateFlow()

    private val _currentGear = MutableStateFlow(1)
    val currentGear: StateFlow<Int> = _currentGear.asStateFlow()

    private val _captureState = MutableStateFlow<CaptureState>(CaptureState.WaitingForCapture)
    val captureState: StateFlow<CaptureState> = _captureState.asStateFlow()

    /** Captured midpoint ratios per gear. */
    private val _capturedRatios = MutableStateFlow<Map<Int, Double>>(emptyMap())
    val capturedRatios: StateFlow<Map<Int, Double>> = _capturedRatios.asStateFlow()

    /** Final computed gear ratio ranges. */
    private val _gearRanges = MutableStateFlow<Map<Int, Pair<Double, Double>>>(emptyMap())
    val gearRanges: StateFlow<Map<Int, Pair<Double, Double>>> = _gearRanges.asStateFlow()

    private val _isComplete = MutableStateFlow(false)
    val isComplete: StateFlow<Boolean> = _isComplete.asStateFlow()

    private val _isSaved = MutableStateFlow(false)
    val isSaved: StateFlow<Boolean> = _isSaved.asStateFlow()

    init {
        loadGearCount()
    }

    private fun loadGearCount() {
        viewModelScope.launch {
            val profile = bikeProfileRepository.getActiveProfileOnce()
            if (profile != null) {
                _totalGears.value = profile.gearCount
            }
        }
    }

    /**
     * Captures the Speed/RPM ratio for the current gear.
     *
     * Takes 9 samples over 3 seconds (one every ~333ms), averages them,
     * and stores the midpoint for the current gear.
     */
    fun captureGear() {
        viewModelScope.launch {
            _captureState.value = CaptureState.Capturing

            val samples = mutableListOf<Double>()

            // Collect 9 samples at ~3 Hz over 3 seconds
            repeat(9) {
                val telemetry = telemetryState.value
                val speed = telemetry.speedKmh
                val rpm = telemetry.rpm

                if (speed != null && rpm != null && rpm > 500.0 && speed > 3.0) {
                    samples.add(speed / rpm)
                }

                delay(333)
            }

            if (samples.size >= 3) {
                val avgRatio = samples.average()
                val gear = _currentGear.value

                val updated = _capturedRatios.value.toMutableMap()
                updated[gear] = avgRatio
                _capturedRatios.value = updated

                _captureState.value = CaptureState.Captured(avgRatio)

                // Auto-advance to next gear after a short delay
                delay(1000)

                if (gear < _totalGears.value) {
                    _currentGear.value = gear + 1
                    _captureState.value = CaptureState.WaitingForCapture
                } else {
                    // All gears captured — compute ranges
                    computeGearRanges()
                    _isComplete.value = true
                    _captureState.value = CaptureState.AllCaptured
                }
            } else {
                _captureState.value = CaptureState.Failed(
                    "Not enough valid samples. Ride at a steady speed in gear ${_currentGear.value}."
                )
            }
        }
    }

    /**
     * Computes boundary thresholds as midpoints between adjacent gear ratios.
     */
    private fun computeGearRanges() {
        val ratios = _capturedRatios.value
        if (ratios.size < 2) return

        val sorted = ratios.entries.sortedBy { it.key }
        val ranges = mutableMapOf<Int, Pair<Double, Double>>()

        for (i in sorted.indices) {
            val gear = sorted[i].key
            val ratio = sorted[i].value

            val lowerBound = if (i > 0) {
                (sorted[i - 1].value + ratio) / 2.0
            } else {
                ratio * 0.7 // 30% below the lowest gear ratio
            }

            val upperBound = if (i < sorted.size - 1) {
                (ratio + sorted[i + 1].value) / 2.0
            } else {
                ratio * 1.3 // 30% above the highest gear ratio
            }

            ranges[gear] = Pair(lowerBound, upperBound)
        }

        _gearRanges.value = ranges
    }

    /**
     * Saves computed gear ratios to the active bike profile.
     */
    fun saveAndApply() {
        viewModelScope.launch {
            val profile = bikeProfileRepository.getActiveProfileOnce() ?: return@launch
            bikeProfileRepository.updateGearRatios(profile.profileId, _gearRanges.value)
            _isSaved.value = true
        }
    }
}

sealed interface CaptureState {
    data object WaitingForCapture : CaptureState
    data object Capturing : CaptureState
    data class Captured(val ratio: Double) : CaptureState
    data class Failed(val message: String) : CaptureState
    data object AllCaptured : CaptureState
}
