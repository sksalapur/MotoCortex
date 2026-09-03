package com.motocortex.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.motocortex.data.local.entity.TripSummaryEntity
import kotlinx.coroutines.flow.Flow

/**
 * Data Access Object for [TripSummaryEntity].
 */
@Dao
interface TripDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(trip: TripSummaryEntity)

    @Query("SELECT * FROM trip_summaries ORDER BY startTimestamp DESC")
    fun getAll(): Flow<List<TripSummaryEntity>>

    @Query("SELECT * FROM trip_summaries WHERE tripId = :tripId")
    suspend fun getById(tripId: String): TripSummaryEntity?

    @Query("DELETE FROM trip_summaries WHERE tripId = :tripId")
    suspend fun deleteById(tripId: String)
}
