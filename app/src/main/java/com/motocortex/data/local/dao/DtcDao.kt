package com.motocortex.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.motocortex.data.local.entity.DtcEntity
import kotlinx.coroutines.flow.Flow

/**
 * Data Access Object for [DtcEntity].
 *
 * Provides lookup by exact code and fuzzy search across descriptions
 * for the DTC scanner and diagnostic screens.
 */
@Dao
interface DtcDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(codes: List<DtcEntity>)

    @Query("SELECT * FROM dtc_codes WHERE code = :code")
    fun getByCode(code: String): Flow<DtcEntity?>

    @Query("SELECT * FROM dtc_codes WHERE code = :code LIMIT 1")
    suspend fun getByCodeOnce(code: String): DtcEntity?

    @Query("SELECT * FROM dtc_codes ORDER BY code ASC")
    fun getAll(): Flow<List<DtcEntity>>

    @Query("""
        SELECT * FROM dtc_codes 
        WHERE shortDescription LIKE '%' || :query || '%' 
           OR longDescription LIKE '%' || :query || '%'
           OR code LIKE '%' || :query || '%'
        ORDER BY code ASC
    """)
    fun searchByDescription(query: String): Flow<List<DtcEntity>>

    @Query("SELECT COUNT(*) FROM dtc_codes")
    suspend fun getCount(): Int
}
