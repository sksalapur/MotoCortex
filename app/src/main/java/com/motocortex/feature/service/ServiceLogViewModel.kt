package com.motocortex.feature.service

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.motocortex.data.local.entity.BikeProfileEntity
import com.motocortex.data.local.entity.ServiceRecordEntity
import com.motocortex.data.repository.BikeProfileRepository
import com.motocortex.data.repository.ServiceCategory
import com.motocortex.data.repository.ServiceRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@Immutable
data class ServiceIntervalProgress(
    val category: ServiceCategory,
    val lastServiceOdoKm: Double,
    val nextDueKm: Double,
    val remainingKm: Double,
    val progress: Float,
    val isDueSoon: Boolean,
    val isOverdue: Boolean
)

@Immutable
data class ServiceSummaryUi(
    val activeProfile: BikeProfileEntity? = null,
    val records: List<ServiceRecordEntity> = emptyList(),
    val intervals: List<ServiceIntervalProgress> = emptyList(),
    val totalSpendInr: Double = 0.0
)

@HiltViewModel
class ServiceLogViewModel @Inject constructor(
    private val serviceRepository: ServiceRepository,
    bikeProfileRepository: BikeProfileRepository
) : ViewModel() {

    val uiState: StateFlow<ServiceSummaryUi> = combine(
        bikeProfileRepository.getActiveProfile(),
        serviceRepository.getAllRecords()
    ) { profile, records ->
        val scopedRecords = if (profile != null) {
            records.filter { it.bikeProfileId == profile.profileId }
        } else {
            records
        }
        val currentOdo = profile?.currentOdometerKm ?: 0.0
        val intervals = ServiceCategory.entries.mapNotNull { cat ->
            val latest = scopedRecords.firstOrNull { it.category == cat.code } ?: return@mapNotNull null
            val targetDue = latest.nextDueKm ?: (latest.odometerKm + cat.defaultIntervalKm)
            val span = (targetDue - latest.odometerKm).coerceAtLeast(1.0)
            val covered = (currentOdo - latest.odometerKm).coerceAtLeast(0.0)
            val remaining = targetDue - currentOdo
            val progress = (covered / span).toFloat().coerceIn(0f, 1f)
            ServiceIntervalProgress(
                category = cat,
                lastServiceOdoKm = latest.odometerKm,
                nextDueKm = targetDue,
                remainingKm = remaining,
                progress = progress,
                isDueSoon = remaining > 0.0 && (remaining <= 250.0 || progress >= 0.85f),
                isOverdue = remaining <= 0.0
            )
        }
        ServiceSummaryUi(
            activeProfile = profile,
            records = scopedRecords,
            intervals = intervals,
            totalSpendInr = scopedRecords.sumOf { it.costInr }
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ServiceSummaryUi())

    fun addRecord(
        category: ServiceCategory,
        odometerKm: Double,
        costInr: Double,
        notes: String,
        nextDueKm: Double?
    ) {
        viewModelScope.launch {
            serviceRepository.logServiceRecord(category, odometerKm, costInr, notes, nextDueKm)
        }
    }

    fun updateOdometer(odometerKm: Double) {
        viewModelScope.launch {
            serviceRepository.syncOdometer(odometerKm)
        }
    }

    fun deleteRecord(id: Long) {
        viewModelScope.launch {
            serviceRepository.deleteRecord(id)
        }
    }
}
