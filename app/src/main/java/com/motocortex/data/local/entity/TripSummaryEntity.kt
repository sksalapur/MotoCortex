package com.motocortex.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Room entity representing a completed trip summary.
 *
 * Each trip captures the aggregated statistics from a single ride session.
 * Individual telemetry samples are stored in [TelemetrySampleEntity] and
 * linked via [tripId].
 */
@Entity(tableName = "trip_summaries")
data class TripSummaryEntity(
    @PrimaryKey
    val tripId: String,                     // UUID

    val bikeProfileId: String,
    val startTimestamp: Long,
    val endTimestamp: Long,
    val totalDistanceKm: Double,
    val averageSpeedKmh: Double,
    val maxSpeedKmh: Double,
    val totalFuelConsumedL: Double,
    val averageMileageKmL: Double,
    val maxLeanAngleDeg: Float = 0f,        // Phase 3 — phone sensor fusion
    val riderAggressionScore: Float = 0f,   // Phase 3 — rider scoring
    val isSyncedToCloud: Boolean = false     // Phase 4 — Firestore sync
)
