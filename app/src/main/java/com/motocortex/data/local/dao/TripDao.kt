package com.motocortex.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import com.motocortex.data.local.entity.TripSummaryEntity
import kotlinx.coroutines.flow.Flow

/**
 * Data Access Object for [TripSummaryEntity].
 *
 * Uses [Upsert] / [Update] rather than `OnConflictStrategy.REPLACE` because
 * SQLite's `INSERT OR REPLACE` deletes the parent row before reinserting, which
 * triggers `ON DELETE CASCADE` on `telemetry_samples` and wipes recorded GPS/telemetry rows.
 */
@Dao
interface TripDao {

    @Upsert
    suspend fun insert(trip: TripSummaryEntity)

    @Update
    suspend fun update(trip: TripSummaryEntity)

    @Query("SELECT * FROM trip_summaries ORDER BY startTimestamp DESC")
    fun getAll(): Flow<List<TripSummaryEntity>>

    @Query("SELECT * FROM trip_summaries WHERE tripId = :tripId")
    suspend fun getById(tripId: String): TripSummaryEntity?

    @Query("DELETE FROM trip_summaries WHERE tripId = :tripId")
    suspend fun deleteById(tripId: String)
}
