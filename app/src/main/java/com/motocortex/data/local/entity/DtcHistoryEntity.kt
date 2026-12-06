package com.motocortex.data.local.entity

import androidx.compose.runtime.Immutable
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Room entity tracking detected and cleared DTC scans over time,
 * including optional Mode 02 freeze-frame telemetry snapshots.
 */
@Immutable
@Entity(
    tableName = "dtc_history",
    indices = [Index(value = ["bikeProfileId"])]
)
data class DtcHistoryEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val bikeProfileId: String,
    val code: String,
    val mode: String, // "03", "07", "0A"
    val detectedAtMs: Long,
    val clearedAtMs: Long? = null,
    val freezeFrameJson: String? = null,
    val status: String // "ACTIVE", "CLEARED"
)
