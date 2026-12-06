package com.motocortex.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.motocortex.data.local.entity.ServiceRecordEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ServiceRecordDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(record: ServiceRecordEntity): Long

    @Query("SELECT * FROM service_records ORDER BY serviceDateMs DESC")
    fun getAll(): Flow<List<ServiceRecordEntity>>

    @Query("SELECT * FROM service_records WHERE bikeProfileId = :bikeProfileId ORDER BY serviceDateMs DESC")
    fun getByBikeProfile(bikeProfileId: String): Flow<List<ServiceRecordEntity>>

    @Query("DELETE FROM service_records WHERE id = :id")
    suspend fun deleteById(id: Long)
}
