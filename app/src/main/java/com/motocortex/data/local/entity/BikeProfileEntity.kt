package com.motocortex.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Room entity for a motorcycle profile.
 *
 * Each profile stores bike-specific configuration used by the metrics
 * engine: fuel tank size, voltage offset for battery readings, gear
 * count with calibrated ratios, and the set of PIDs the ECU supports.
 *
 * The active profile determines polling plan, gear detection, tank
 * capacity, and voltage offset. Switching profiles does NOT require
 * reconnecting Bluetooth.
 */
@Entity(tableName = "bike_profiles")
data class BikeProfileEntity(
    @PrimaryKey
    val profileId: String,                  // UUID

    val bikeName: String,                   // e.g. "TVS Ronin 225"
    val fuelTankCapacityL: Double,          // e.g. 14.0
    val voltageOffsetV: Float = 0.3f,       // Default harness drop compensation
    val gearCount: Int,                     // e.g. 5 for Ronin
    val gearRatiosJson: String = "{}",      // JSON: Map<Int, Pair<Double, Double>> (min/max per gear)
    val supportedPidsJson: String = "[]",   // JSON: Set<String> of supported PID codes
    val isActive: Boolean = true
)
