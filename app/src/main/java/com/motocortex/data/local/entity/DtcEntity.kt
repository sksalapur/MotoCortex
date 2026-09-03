package com.motocortex.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Room entity for a Diagnostic Trouble Code (DTC).
 *
 * Pre-populated from a bundled JSON asset on first launch with ~50
 * common motorcycle-relevant SAE P-codes. Each code includes a
 * plain-English description and a rider-actionable suggested fix.
 *
 * Example: P0133 → "O₂ Sensor Slow Response" → "Check O₂ sensor wiring
 * and connections. Sensor may need replacement."
 */
@Entity(tableName = "dtc_codes")
data class DtcEntity(
    @PrimaryKey
    val code: String,                  // e.g. "P0133"

    val category: String,              // "Powertrain", "Chassis", "Body", "Network"
    val shortDescription: String,
    val longDescription: String,
    val severity: String,              // "Critical", "Warning", "Info"
    val suggestedAction: String
)
