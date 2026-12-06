package com.motocortex.feature.trip

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.motocortex.data.local.entity.TripSummaryEntity
import com.motocortex.data.repository.TripRepository
import com.motocortex.domain.trip.RiderScoreBreakdown
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@Immutable
data class RiderTrendsUiState(
    val trips: List<TripSummaryEntity> = emptyList(),
    val averageRating: Float = 0f,
    val latestBreakdown: RiderScoreBreakdown? = null,
    val avgSmoothness: Float = 0f,
    val avgDiscipline: Float = 0f,
    val avgCornering: Float = 0f,
    val avgEfficiency: Float = 0f,
    val coachingTip: String = "Record rides to unlock multi-dimensional riding insights."
)

@HiltViewModel
class RiderScoreViewModel @Inject constructor(
    tripRepository: TripRepository
) : ViewModel() {

    val uiState: StateFlow<RiderTrendsUiState> = tripRepository.getAllTrips()
        .map { list ->
            if (list.isEmpty()) {
                return@map RiderTrendsUiState()
            }
            val ratedTrips = list.filter { it.riderAggressionScore > 0f }
            val avgScore = if (ratedTrips.isNotEmpty()) {
                ratedTrips.map { it.riderAggressionScore }.average().toFloat()
            } else 0f

            val breakdowns = list.mapNotNull { RiderScoreBreakdown.fromJson(it.riderScoreBreakdownJson) }
            val avgSmooth = if (breakdowns.isNotEmpty()) breakdowns.map { it.smoothnessScore }.average().toFloat() else 0f
            val avgDisc = if (breakdowns.isNotEmpty()) breakdowns.map { it.disciplineScore }.average().toFloat() else 0f
            val avgCorner = if (breakdowns.isNotEmpty()) breakdowns.map { it.corneringScore }.average().toFloat() else 0f
            val avgEff = if (breakdowns.isNotEmpty()) breakdowns.map { it.efficiencyCareScore }.average().toFloat() else 0f

            val coachingTip = when {
                breakdowns.isEmpty() -> "Complete a logged ride to view your 4-axis smoothness & care scores."
                avgDisc <= minOf(avgSmooth, avgCorner, avgEff) ->
                    "Focus Area: Wait for coolant to cross warm-up temp before pushing past 4,500 RPM and upshift smoothly near shift RPM."
                avgSmooth <= minOf(avgDisc, avgCorner, avgEff) ->
                    "Focus Area: Smooth out twist-grip roll-ons and brake progressively early into corners."
                avgCorner <= minOf(avgSmooth, avgDisc, avgEff) ->
                    "Focus Area: Set entry speed cleanly before apex so lean transitions stay progressive with minimal mid-corner braking."
                else ->
                    "Focus Area: Maintain steady highway throttle trim and avoid lugging high gears below 2,400 RPM."
            }

            RiderTrendsUiState(
                trips = list,
                averageRating = avgScore,
                latestBreakdown = breakdowns.firstOrNull(),
                avgSmoothness = avgSmooth,
                avgDiscipline = avgDisc,
                avgCornering = avgCorner,
                avgEfficiency = avgEff,
                coachingTip = coachingTip
            )
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), RiderTrendsUiState())
}
