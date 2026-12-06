package com.motocortex.feature.settings

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.motocortex.data.local.entity.BikeProfileEntity
import com.motocortex.data.repository.BikeProfileRepository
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
    private val bikeProfileRepository: BikeProfileRepository
) : ViewModel() {

    val activeProfile: StateFlow<BikeProfileEntity?> =
        bikeProfileRepository.getActiveProfile()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val allProfiles: StateFlow<List<BikeProfileEntity>> =
        bikeProfileRepository.getAllProfiles()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _voltageOffset = MutableStateFlow(0.3f)
    val voltageOffset: StateFlow<Float> = _voltageOffset.asStateFlow()

    private val _backupStatus = MutableStateFlow<String?>(null)
    val backupStatus: StateFlow<String?> = _backupStatus.asStateFlow()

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

    fun exportData(context: Context) {
        viewModelScope.launch {
            val result = DataBackupManager.exportDatabase(context)
            _backupStatus.value = result.getOrNull() ?: result.exceptionOrNull()?.message
        }
    }

    fun importData(context: Context, folderName: String) {
        viewModelScope.launch {
            val result = DataBackupManager.importDatabase(context, folderName)
            _backupStatus.value = result.getOrNull() ?: result.exceptionOrNull()?.message
        }
    }

    fun dismissBackupStatus() {
        _backupStatus.value = null
    }
}
