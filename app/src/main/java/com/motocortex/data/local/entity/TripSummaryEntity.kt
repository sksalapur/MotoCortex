package com.motocortex.data.local.entity

import androidx.compose.runtime.Immutable
import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Room entity representing a completed trip summary.
 *
 * Each trip captures the aggregated statistics from a single ride session.
 * Individual telemetry samples are stored in [TelemetrySampleEntity] and
 * linked via [tripId].
 */
@Immutable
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
    val maxLeanAngleDeg: Float = 0f,
    val riderAggressionScore: Float = 0f,
    val isSyncedToCloud: Boolean = false,

    // ── v2 Route Metadata, Peak Metrics & Rider Score Breakdown ─────
    val startLocationName: String? = null,
    val endLocationName: String? = null,
    @ColumnInfo(defaultValue = "0.0")
    val peakPowerKw: Float = 0f,
    @ColumnInfo(defaultValue = "0.0")
    val peakTorqueNm: Float = 0f,
    @ColumnInfo(defaultValue = "0.0")
    val maxBrakingG: Float = 0f,
    @ColumnInfo(defaultValue = "0.0")
    val maxLateralG: Float = 0f,
    @ColumnInfo(defaultValue = "{}")
    val riderScoreBreakdownJson: String = "{}"
)
