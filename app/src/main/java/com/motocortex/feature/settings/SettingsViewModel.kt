package com.motocortex.feature.settings

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.motocortex.core.bluetooth.ConnectionState
import com.motocortex.core.bluetooth.Elm327Service
import com.motocortex.core.model.TelemetryState
import com.motocortex.data.local.entity.BikeProfileEntity
import com.motocortex.data.repository.BikeProfileRepository
import com.motocortex.data.repository.FuelRepository
import com.motocortex.domain.trip.DailyPeaks
import com.motocortex.domain.trip.SensorFusionManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val bikeProfileRepository: BikeProfileRepository,
    private val fuelRepository: FuelRepository,
    private val elm327Service: Elm327Service,
    private val sensorFusionManager: SensorFusionManager
) : ViewModel() {

    val activeProfile: StateFlow<BikeProfileEntity?> =
        bikeProfileRepository.getActiveProfile()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val allProfiles: StateFlow<List<BikeProfileEntity>> =
        bikeProfileRepository.getAllProfiles()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val connectionState: StateFlow<ConnectionState> = elm327Service.connectionState
    val telemetryState: StateFlow<TelemetryState> = elm327Service.telemetryState
    val dailyPeaks: StateFlow<DailyPeaks> = sensorFusionManager.dailyPeaks

    private val _voltageOffset = MutableStateFlow(0.3f)
    val voltageOffset: StateFlow<Float> = _voltageOffset.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val backupStatus: StateFlow<String?> = _statusMessage.asStateFlow()

    init {
        viewModelScope.launch {
            bikeProfileRepository.getActiveProfile().collect { profile ->
                if (profile != null) {
                    _voltageOffset.value = profile.voltageOffsetV
                }
            }
        }
    }

    fun switchProfile(profileId: String) {
        viewModelScope.launch {
            bikeProfileRepository.setActiveProfile(profileId)
        }
    }

    fun updateVoltageOffset(offset: Float) {
        _voltageOffset.value = offset
        viewModelScope.launch {
            val profile = bikeProfileRepository.getActiveProfileOnce() ?: return@launch
            bikeProfileRepository.updateVoltageOffset(profile.profileId, offset)
        }
    }

    fun saveTpsBounds(idlePct: Double, wotPct: Double) {
        if (wotPct <= idlePct + 1.0) {
            _statusMessage.value = "WOT TPS must be higher than Idle TPS"
            return
        }
        viewModelScope.launch {
            val profile = bikeProfileRepository.getActiveProfileOnce()
            if (profile == null) {
                elm327Service.setTpsBounds(idlePct, wotPct)
                _statusMessage.value = "TPS bounds applied locally (create a bike profile to persist)"
            } else {
                bikeProfileRepository.updateTpsBounds(profile.profileId, idlePct, wotPct)
                _statusMessage.value = "Saved TPS bounds: ${String.format("%.1f", idlePct)}% – ${String.format("%.1f", wotPct)}%"
            }
        }
    }

    fun logRefuel(
        odometerKm: Double,
        litresAdded: Double,
        isFullTank: Boolean,
        costInr: Double,
        applyVeCalibration: Boolean
    ) {
        viewModelScope.launch {
            val profile = bikeProfileRepository.getActiveProfileOnce()
            if (profile == null) {
                _statusMessage.value = "Create or select a bike profile first"
                return@launch
            }
            val res = fuelRepository.logRefuel(
                bikeProfileId = profile.profileId,
                odometerKm = odometerKm,
                litresAdded = litresAdded,
                isFullTank = isFullTank,
                costInr = costInr,
                applyVeCalibration = applyVeCalibration
            )
            if (res != null) {
                val msg = buildString {
                    append("Logged ${String.format("%.2f", litresAdded)} L • Tank: ${String.format("%.1f", res.newRemainingFuelL)} L")
                    res.computedMileageKmL?.let {
                        append(" • Mileage: ${String.format("%.1f", it)} km/L")
                    }
                    res.suggestedVeFactor?.let {
                        append(" • VE x${String.format("%.2f", it)}")
                    }
                }
                _statusMessage.value = msg
            }
        }
    }

    fun resetDailyLeanPeaks() {
        sensorFusionManager.resetDailyPeaks()
        _statusMessage.value = "Daily lean & G-force peaks reset"
    }

    fun exportData(context: Context) {
        viewModelScope.launch {
            val result = DataBackupManager.exportDatabase(context)
            _statusMessage.value = result.getOrNull() ?: result.exceptionOrNull()?.message
        }
    }

    fun importData(context: Context, folderName: String) {
        viewModelScope.launch {
            val result = DataBackupManager.importDatabase(context, folderName)
            _statusMessage.value = result.getOrNull() ?: result.exceptionOrNull()?.message
        }
    }

    fun dismissBackupStatus() {
        _statusMessage.value = null
    }
}
