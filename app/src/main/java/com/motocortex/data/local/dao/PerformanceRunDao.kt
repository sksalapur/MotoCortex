package com.motocortex.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.motocortex.data.local.entity.PerformanceRunEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface PerformanceRunDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(run: PerformanceRunEntity): Long

    @Query("SELECT * FROM performance_runs ORDER BY timestampMs DESC")
    fun getAll(): Flow<List<PerformanceRunEntity>>

    @Query("SELECT * FROM performance_runs WHERE bikeProfileId = :bikeProfileId ORDER BY timestampMs DESC")
    fun getByBikeProfile(bikeProfileId: String): Flow<List<PerformanceRunEntity>>

    @Query("SELECT * FROM performance_runs WHERE runType = :runType ORDER BY timeSec ASC LIMIT 1")
    suspend fun getBestTimedRun(runType: String): PerformanceRunEntity?

    @Query("SELECT * FROM performance_runs WHERE runType = 'TOP_SPEED' ORDER BY peakSpeedKmh DESC LIMIT 1")
    suspend fun getBestTopSpeedRun(): PerformanceRunEntity?

    @Query("DELETE FROM performance_runs WHERE id = :id")
    suspend fun deleteById(id: Long)
}
