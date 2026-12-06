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
 * Manages multi-bike profiles. Only one profile is active at a time.
 */
@Dao
interface BikeProfileDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(profile: BikeProfileEntity)

    @Update
    suspend fun update(profile: BikeProfileEntity)

    @Query("SELECT * FROM bike_profiles WHERE profileId = :profileId LIMIT 1")
    suspend fun getByIdOnce(profileId: String): BikeProfileEntity?

    @Query("SELECT * FROM bike_profiles WHERE isActive = 1 LIMIT 1")
    fun getActive(): Flow<BikeProfileEntity?>

    @Query("SELECT * FROM bike_profiles WHERE isActive = 1 LIMIT 1")
    suspend fun getActiveOnce(): BikeProfileEntity?

    @Query("SELECT * FROM bike_profiles ORDER BY bikeName ASC")
    fun getAll(): Flow<List<BikeProfileEntity>>

    @Query("UPDATE bike_profiles SET isActive = 0")
    suspend fun deactivateAll()

    @Query("UPDATE bike_profiles SET isActive = 1 WHERE profileId = :profileId")
    suspend fun activate(profileId: String)

    @Query("UPDATE bike_profiles SET remainingFuelL = :remainingFuelL WHERE profileId = :profileId")
    suspend fun updateRemainingFuel(profileId: String, remainingFuelL: Double)

    @Query("UPDATE bike_profiles SET currentOdometerKm = :odometerKm WHERE profileId = :profileId")
    suspend fun updateOdometer(profileId: String, odometerKm: Double)

    @Query("UPDATE bike_profiles SET tpsIdlePct = :idlePct, tpsWotPct = :wotPct WHERE profileId = :profileId")
    suspend fun updateTpsBounds(profileId: String, idlePct: Double, wotPct: Double)
}
