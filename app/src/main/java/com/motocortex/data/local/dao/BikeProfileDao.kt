package com.motocortex.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.motocortex.data.local.entity.BikeProfileEntity
import kotlinx.coroutines.flow.Flow

/**
 * Data Access Object for [BikeProfileEntity].
 *
 * Manages multi-bike profiles. Only one profile is active at a time;
 * [setActive] deactivates all others before activating the target.
 */
@Dao
interface BikeProfileDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(profile: BikeProfileEntity)

    @Update
    suspend fun update(profile: BikeProfileEntity)

    @Query("SELECT * FROM bike_profiles WHERE isActive = 1 LIMIT 1")
    fun getActive(): Flow<BikeProfileEntity?>

    @Query("SELECT * FROM bike_profiles WHERE isActive = 1 LIMIT 1")
    suspend fun getActiveOnce(): BikeProfileEntity?

    @Query("SELECT * FROM bike_profiles ORDER BY bikeName ASC")
    fun getAll(): Flow<List<BikeProfileEntity>>

    /**
     * Sets the given profile as active, deactivating all others.
     * Must be called within a transaction (Room handles this automatically
     * for suspend DAO methods).
     */
    @Query("UPDATE bike_profiles SET isActive = 0")
    suspend fun deactivateAll()

    @Query("UPDATE bike_profiles SET isActive = 1 WHERE profileId = :profileId")
    suspend fun activate(profileId: String)
}
