package com.motocortex.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.motocortex.data.local.entity.TelemetrySampleEntity
import kotlinx.coroutines.flow.Flow

/**
 * Data Access Object for [TelemetrySampleEntity].
 *
 * Supports batch inserts for efficient 1 Hz telemetry recording,
 * and per-trip queries for post-ride analysis and export.
 */
@Dao
interface TelemetryDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBatch(samples: List<TelemetrySampleEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(sample: TelemetrySampleEntity)

    @Query("SELECT * FROM telemetry_samples WHERE tripId = :tripId ORDER BY timestampMs ASC")
    fun getByTripId(tripId: String): Flow<List<TelemetrySampleEntity>>

    @Query("SELECT COUNT(*) FROM telemetry_samples WHERE tripId = :tripId")
    suspend fun getSampleCount(tripId: String): Int

    @Query("SELECT * FROM telemetry_samples WHERE tripId = :tripId ORDER BY timestampMs ASC")
    suspend fun getByTripIdOnce(tripId: String): List<TelemetrySampleEntity>
}
