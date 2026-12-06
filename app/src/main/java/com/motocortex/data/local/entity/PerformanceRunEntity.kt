package com.motocortex.data.local.entity

import androidx.compose.runtime.Immutable
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Room entity storing timed acceleration, braking, quarter-mile, and top-speed runs.
 */
@Immutable
@Entity(
    tableName = "performance_runs",
    indices = [Index(value = ["bikeProfileId"])]
)
data class PerformanceRunEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val bikeProfileId: String,
    val timestampMs: Long,
    val runType: String, // "0_60", "0_100", "60_0_BRAKE", "QUARTER_MILE", "TOP_SPEED"
    val timeSec: Double,
    val distanceMeters: Double,
    val peakSpeedKmh: Double,
    val peakRpm: Int,
    val peakPowerKw: Double,
    val peakTorqueNm: Double
)
