package com.motocortex.data.local.entity

import androidx.compose.runtime.Immutable
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Room entity recording motorcycle maintenance & service history events.
 */
@Immutable
@Entity(
    tableName = "service_records",
    indices = [Index(value = ["bikeProfileId"])]
)
data class ServiceRecordEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val bikeProfileId: String,
    val serviceDateMs: Long,
    val odometerKm: Double,
    val category: String, // "OIL", "CHAIN", "BRAKES", "SPARK_PLUG", "AIR_FILTER", "TYRES", "GENERAL"
    val notes: String,
    val costInr: Double,
    val nextDueKm: Double? = null,
    val nextDueDateMs: Long? = null
)
