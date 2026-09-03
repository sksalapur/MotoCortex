package com.motocortex.data.repository

import com.motocortex.data.local.dao.TelemetryDao
import com.motocortex.data.local.dao.TripDao
import com.motocortex.data.local.entity.TelemetrySampleEntity
import com.motocortex.data.local.entity.TripSummaryEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Repository for trip data access.
 *
 * Provides access to trip summaries and their associated telemetry samples.
 * Trip deletion cascades to telemetry samples via Room foreign key.
 */
@Singleton
class TripRepository @Inject constructor(
    private val tripDao: TripDao,
    private val telemetryDao: TelemetryDao
) {
    /** All trips ordered by most recent first. */
    fun getAllTrips(): Flow<List<TripSummaryEntity>> = tripDao.getAll()

    /** Trip summary + telemetry samples for post-ride analysis. */
    fun getTripWithTelemetry(tripId: String): Flow<TripWithTelemetry> {
        return combine(
            kotlinx.coroutines.flow.flow {
                emit(tripDao.getById(tripId))
            },
            telemetryDao.getByTripId(tripId)
        ) { summary, samples ->
            TripWithTelemetry(summary, samples)
        }
    }

    /** Get trip summary by ID. */
    suspend fun getTripById(tripId: String): TripSummaryEntity? = tripDao.getById(tripId)

    /**
     * Deletes a trip and all associated telemetry samples.
     * The foreign key CASCADE handles telemetry deletion automatically.
     */
    suspend fun deleteTrip(tripId: String) {
        tripDao.deleteById(tripId)
    }
}

/**
 * Combined trip summary + telemetry data for post-ride analysis.
 */
data class TripWithTelemetry(
    val summary: TripSummaryEntity?,
    val samples: List<TelemetrySampleEntity>
)
