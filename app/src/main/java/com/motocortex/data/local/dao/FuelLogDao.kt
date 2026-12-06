package com.motocortex.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.motocortex.data.local.entity.FuelLogEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface FuelLogDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(log: FuelLogEntity): Long

    @Query("SELECT * FROM fuel_logs WHERE bikeProfileId = :bikeProfileId ORDER BY timestampMs DESC")
    fun getByBikeProfile(bikeProfileId: String): Flow<List<FuelLogEntity>>

    @Query("SELECT * FROM fuel_logs ORDER BY timestampMs DESC")
    fun getAll(): Flow<List<FuelLogEntity>>

    @Query("SELECT * FROM fuel_logs WHERE bikeProfileId = :bikeProfileId AND isFullTank = 1 ORDER BY timestampMs DESC LIMIT 1")
    suspend fun getLastFullTank(bikeProfileId: String): FuelLogEntity?

    @Query("SELECT * FROM fuel_logs WHERE bikeProfileId = :bikeProfileId AND timestampMs > :sinceMs ORDER BY timestampMs ASC")
    suspend fun getSince(bikeProfileId: String, sinceMs: Long): List<FuelLogEntity>

    @Query("DELETE FROM fuel_logs WHERE id = :id")
    suspend fun deleteById(id: Long)
}
