package com.motocortex.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Room entity for a single telemetry sample recorded during a trip.
 *
 * Downsampled to 1 Hz to prevent database bloat:
 * - 1 hour ride ≈ 3,600 rows ≈ ~250 KB
 *
 * Linked to [TripSummaryEntity] via foreign key on [tripId].
 * Indexed on tripId for efficient per-trip queries.
 */
@Entity(
    tableName = "telemetry_samples",
    foreignKeys = [
        ForeignKey(
            entity = TripSummaryEntity::class,
            parentColumns = ["tripId"],
            childColumns = ["tripId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["tripId"])]
)
data class TelemetrySampleEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,

    val tripId: String,
    val timestampMs: Long,

    // GPS — nullable because location may not be available
    val latitude: Double? = null,
    val longitude: Double? = null,

    // OBD-II telemetry
    val speedKmh: Int,
    val rpm: Int,
    val coolantTempC: Int,
    val throttlePct: Float,
    val engineLoadPct: Float,

    // Derived metrics
    val instantFuelRateKmL: Float? = null,

    // Phase 3 — phone sensor fusion
    val leanAngleDeg: Float? = null
)
