package com.motocortex.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.motocortex.data.local.entity.DtcHistoryEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface DtcHistoryDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: DtcHistoryEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(entries: List<DtcHistoryEntity>)

    @Query("SELECT * FROM dtc_history ORDER BY detectedAtMs DESC")
    fun getAll(): Flow<List<DtcHistoryEntity>>

    @Query("SELECT * FROM dtc_history WHERE bikeProfileId = :bikeProfileId ORDER BY detectedAtMs DESC")
    fun getByBikeProfile(bikeProfileId: String): Flow<List<DtcHistoryEntity>>

    @Query("SELECT * FROM dtc_history WHERE status = 'ACTIVE' ORDER BY detectedAtMs DESC")
    fun getActive(): Flow<List<DtcHistoryEntity>>

    @Query("SELECT * FROM dtc_history WHERE status = 'ACTIVE'")
    suspend fun getActiveOnce(): List<DtcHistoryEntity>

    @Query("UPDATE dtc_history SET status = 'CLEARED', clearedAtMs = :clearedAtMs WHERE status = 'ACTIVE'")
    suspend fun markAllCleared(clearedAtMs: Long)

    @Query("UPDATE dtc_history SET status = 'CLEARED', clearedAtMs = :clearedAtMs WHERE bikeProfileId = :bikeProfileId AND status = 'ACTIVE'")
    suspend fun markClearedForProfile(bikeProfileId: String, clearedAtMs: Long)
}
