package com.motocortex.feature.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.motocortex.core.bluetooth.ConnectionState
import com.motocortex.core.bluetooth.Elm327Service
import com.motocortex.data.repository.BikeProfileRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class ProfileSetupViewModel @Inject constructor(
    private val bikeProfileRepository: BikeProfileRepository,
    private val elm327Service: Elm327Service
) : ViewModel() {

    val connectionState: StateFlow<ConnectionState> = elm327Service.connectionState

    // ── Wizard state ────────────────────────────────────────────────

    private val _currentStep = MutableStateFlow(1)
    val currentStep: StateFlow<Int> = _currentStep.asStateFlow()

    private val _bikeName = MutableStateFlow("")
    val bikeName: StateFlow<String> = _bikeName.asStateFlow()

    private val _tankCapacity = MutableStateFlow("14.0")
    val tankCapacity: StateFlow<String> = _tankCapacity.asStateFlow()

    private val _gearCount = MutableStateFlow(5)
    val gearCount: StateFlow<Int> = _gearCount.asStateFlow()

    private val _displacementCc = MutableStateFlow("225.9")
    val displacementCc: StateFlow<String> = _displacementCc.asStateFlow()

    private val _redlineRpm = MutableStateFlow(8500)
    val redlineRpm: StateFlow<Int> = _redlineRpm.asStateFlow()

    private val _shiftRpm = MutableStateFlow(6000)
    val shiftRpm: StateFlow<Int> = _shiftRpm.asStateFlow()

    private val _discoveryState = MutableStateFlow<DiscoveryState>(DiscoveryState.Idle)
    val discoveryState: StateFlow<DiscoveryState> = _discoveryState.asStateFlow()

    private val _createdProfileId = MutableStateFlow<String?>(null)
    val createdProfileId: StateFlow<String?> = _createdProfileId.asStateFlow()

    private val _discoveredPids = MutableStateFlow<Set<String>>(emptySet())
    val discoveredPids: StateFlow<Set<String>> = _discoveredPids.asStateFlow()

    fun applyPreset(name: String, tankL: Double, gears: Int, dispCc: Double, shift: Int, redline: Int) {
        _bikeName.value = name
        _tankCapacity.value = tankL.toString()
        _gearCount.value = gears
        _displacementCc.value = dispCc.toString()
        _shiftRpm.value = shift
        _redlineRpm.value = redline
    }

    // ── Input handlers ──────────────────────────────────────────────

    fun updateBikeName(name: String) { _bikeName.value = name }
    fun updateTankCapacity(capacity: String) { _tankCapacity.value = capacity }
    fun updateGearCount(count: Int) { _gearCount.value = count }

    fun nextStep() {
        val step = _currentStep.value
        if (step < 5) {
            _currentStep.value = step + 1

            // Auto-run discovery when entering step 4
            if (step + 1 == 4) {
                runDiscovery()
            }
        }
    }

    fun previousStep() {
        if (_currentStep.value > 1) {
            _currentStep.value = _currentStep.value - 1
        }
    }

    // ── Discovery ───────────────────────────────────────────────────

    private fun runDiscovery() {
        viewModelScope.launch {
            _discoveryState.value = DiscoveryState.Running

            try {
                val isConnected = connectionState.value is ConnectionState.Live
                val tankL = _tankCapacity.value.toDoubleOrNull() ?: 14.0
                val dispCc = _displacementCc.value.toDoubleOrNull() ?: 225.9

                val profileId = bikeProfileRepository.createProfile(
                    name = _bikeName.value.ifBlank { "My Bike" },
                    tankCapacity = tankL,
                    gearCount = _gearCount.value,
                    displacementCc = dispCc,
                    redlineRpm = _redlineRpm.value,
                    shiftRpm = _shiftRpm.value,
                    runDiscovery = isConnected
                )

                _createdProfileId.value = profileId

                if (isConnected) {
                    // Re-read discovered PIDs from the profile
                    val profile = bikeProfileRepository.getActiveProfileOnce()
                    val pids = profile?.let {
                        try {
                            val arr = org.json.JSONArray(it.supportedPidsJson)
                            (0 until arr.length()).map { i -> arr.getString(i) }.toSet()
                        } catch (_: Exception) { emptySet() }
                    } ?: emptySet()
                    _discoveredPids.value = pids
                }

                _discoveryState.value = DiscoveryState.Complete
                _currentStep.value = 5

            } catch (e: Exception) {
                _discoveryState.value = DiscoveryState.Error(e.message ?: "Discovery failed")
            }
        }
    }
}

sealed interface DiscoveryState {
    data object Idle : DiscoveryState
    data object Running : DiscoveryState
    data object Complete : DiscoveryState
    data class Error(val message: String) : DiscoveryState
}
