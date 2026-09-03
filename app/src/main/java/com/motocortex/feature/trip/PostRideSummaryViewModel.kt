package com.motocortex.feature.trip

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.motocortex.data.local.entity.TelemetrySampleEntity
import com.motocortex.data.local.entity.TripSummaryEntity
import com.motocortex.data.repository.ExportManager
import com.motocortex.data.repository.TripRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class PostRideSummaryViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val tripRepository: TripRepository,
    private val exportManager: ExportManager
) : ViewModel() {

    val tripId: String = savedStateHandle["tripId"] ?: ""

    private val _summary = MutableStateFlow<TripSummaryEntity?>(null)
    val summary: StateFlow<TripSummaryEntity?> = _summary.asStateFlow()

    private val _samples = MutableStateFlow<List<TelemetrySampleEntity>>(emptyList())
    val samples: StateFlow<List<TelemetrySampleEntity>> = _samples.asStateFlow()

    init {
        if (tripId.isNotEmpty()) loadTrip()
    }

    private fun loadTrip() {
        viewModelScope.launch {
            tripRepository.getTripWithTelemetry(tripId).collect { data ->
                _summary.value = data.summary
                _samples.value = data.samples
            }
        }
    }

    fun exportGpx() {
        viewModelScope.launch { exportManager.exportToGpx(tripId) }
    }

    fun exportCsv() {
        viewModelScope.launch { exportManager.exportToCsv(tripId) }
    }

    fun shareSummary() {
        viewModelScope.launch { exportManager.shareSummaryText(tripId) }
    }
}
