package com.motocortex.data.repository

import com.motocortex.data.local.dao.BikeProfileDao
import com.motocortex.data.local.dao.ServiceRecordDao
import com.motocortex.data.local.entity.ServiceRecordEntity
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

enum class ServiceCategory(
    val code: String,
    val label: String,
    val defaultIntervalKm: Double
) {
    OIL("OIL", "Engine Oil", 3_000.0),
    CHAIN("CHAIN", "Chain Care", 500.0),
    BRAKES("BRAKES", "Brake Pads/Fluid", 6_000.0),
    AIR_FILTER("AIR_FILTER", "Air Filter", 6_000.0),
    SPARK_PLUG("SPARK_PLUG", "Spark Plug", 10_000.0),
    TYRES("TYRES", "Tyres & Valve", 12_000.0),
    GENERAL("GENERAL", "Full Service", 6_000.0);

    companion object {
        fun fromCode(code: String): ServiceCategory =
            entries.firstOrNull { it.code == code } ?: GENERAL
    }
}

@Singleton
class ServiceRepository @Inject constructor(
    private val serviceRecordDao: ServiceRecordDao,
    private val bikeProfileDao: BikeProfileDao
) {
    fun getAllRecords(): Flow<List<ServiceRecordEntity>> = serviceRecordDao.getAll()

    fun getRecordsForProfile(profileId: String): Flow<List<ServiceRecordEntity>> =
        serviceRecordDao.getByBikeProfile(profileId)

    suspend fun logServiceRecord(
        category: ServiceCategory,
        odometerKm: Double,
        costInr: Double,
        notes: String,
        nextDueKm: Double? = null
    ) {
        val active = bikeProfileDao.getActiveOnce()
        val profileId = active?.profileId ?: "default"
        val resolvedNextDue = nextDueKm ?: (odometerKm + category.defaultIntervalKm)
        serviceRecordDao.insert(
            ServiceRecordEntity(
                bikeProfileId = profileId,
                serviceDateMs = System.currentTimeMillis(),
                odometerKm = odometerKm,
                category = category.code,
                notes = notes.trim(),
                costInr = costInr.coerceAtLeast(0.0),
                nextDueKm = resolvedNextDue
            )
        )
        if (active != null && odometerKm > active.currentOdometerKm) {
            bikeProfileDao.updateOdometer(profileId, odometerKm)
        }
    }

    suspend fun syncOdometer(odometerKm: Double) {
        val active = bikeProfileDao.getActiveOnce() ?: return
        if (odometerKm >= 0.0) {
            bikeProfileDao.updateOdometer(active.profileId, odometerKm)
        }
    }

    suspend fun deleteRecord(id: Long) {
        serviceRecordDao.deleteById(id)
    }
}
