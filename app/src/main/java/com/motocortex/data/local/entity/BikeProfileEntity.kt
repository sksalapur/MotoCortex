package com.motocortex.data.local.entity

import androidx.compose.runtime.Immutable
import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Room entity for a motorcycle profile.
 *
 * Each profile stores bike-specific configuration used by the metrics
 * engine, speed-density fuel model, shift/warm-up thresholds, TPS bounds,
 * and persistent fuel/odometer state.
 */
@Immutable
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
    val isActive: Boolean = true,

    // ── v2 Calibration, Physics & Persistent State ──────────────────
    @ColumnInfo(defaultValue = "12.0")
    val tpsIdlePct: Double = 12.0,
    @ColumnInfo(defaultValue = "88.0")
    val tpsWotPct: Double = 88.0,
    @ColumnInfo(defaultValue = "225.9")
    val displacementCc: Double = 225.9,
    @ColumnInfo(defaultValue = "160.0")
    val kerbWeightKg: Double = 160.0,
    @ColumnInfo(defaultValue = "70.0")
    val riderWeightKg: Double = 70.0,
    @ColumnInfo(defaultValue = "8500")
    val redlineRpm: Int = 8500,
    @ColumnInfo(defaultValue = "6000")
    val shiftRpm: Int = 6000,
    @ColumnInfo(defaultValue = "60.0")
    val warmUpTempC: Double = 60.0,
    @ColumnInfo(defaultValue = "1.0")
    val veCorrectionFactor: Double = 1.0,
    @ColumnInfo(defaultValue = "0.0")
    val currentOdometerKm: Double = 0.0,
    @ColumnInfo(defaultValue = "14.0")
    val remainingFuelL: Double = 14.0,
    @ColumnInfo(defaultValue = "40.0")
    val baselineMileageKmL: Double = 40.0
)
