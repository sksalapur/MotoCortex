package com.motocortex.data.local.entity

import androidx.compose.runtime.Immutable
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Room entity for a refuel entry logged for a specific bike profile.
 */
@Immutable
@Entity(
    tableName = "fuel_logs",
    indices = [Index(value = ["bikeProfileId"])]
)
data class FuelLogEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val bikeProfileId: String,
    val timestampMs: Long,
    val odometerKm: Double,
    val litresAdded: Double,
    val isFullTank: Boolean,
    val costInr: Double,
    val computedMileageKmL: Double? = null
)
