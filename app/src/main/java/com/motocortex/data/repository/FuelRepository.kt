package com.motocortex.data.repository

import com.motocortex.data.local.dao.BikeProfileDao
import com.motocortex.data.local.dao.FuelLogDao
import com.motocortex.data.local.entity.FuelLogEntity
import com.motocortex.domain.metrics.DerivedMetricsEngine
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Result summary of logging a refuel event, including optional tank-to-tank mileage
 * and suggested VE calibration correction.
 */
data class RefuelResult(
    val logId: Long,
    val newRemainingFuelL: Double,
    val computedMileageKmL: Double?,
    val suggestedVeFactor: Double?
)

@Singleton
class FuelRepository @Inject constructor(
    private val fuelLogDao: FuelLogDao,
    private val bikeProfileDao: BikeProfileDao,
    private val derivedMetricsEngine: DerivedMetricsEngine
) {
    fun getLogsForBike(bikeProfileId: String): Flow<List<FuelLogEntity>> =
        fuelLogDao.getByBikeProfile(bikeProfileId)

    fun getAllLogs(): Flow<List<FuelLogEntity>> = fuelLogDao.getAll()

    /**
     * Records a refuel entry, updates remaining fuel level & odometer on the bike profile,
     * computes tank-to-tank mileage when filling full-tank-to-full-tank, and optionally
     * applies Volumetric Efficiency correction.
     */
    suspend fun logRefuel(
        bikeProfileId: String,
        odometerKm: Double,
        litresAdded: Double,
        isFullTank: Boolean,
        costInr: Double,
        applyVeCalibration: Boolean = false
    ): RefuelResult? {
        val profile = bikeProfileDao.getByIdOnce(bikeProfileId) ?: return null
        val cleanLitres = litresAdded.coerceAtLeast(0.0)
        val cleanOdo = odometerKm.coerceAtLeast(0.0)
        val now = System.currentTimeMillis()

        // Compute tank-to-tank mileage when closing a full-tank cycle
        var computedMileage: Double? = null
        var suggestedVe: Double? = null

        if (isFullTank && cleanLitres > 0.1) {
            val prevFull = fuelLogDao.getLastFullTank(bikeProfileId)
            if (prevFull != null && cleanOdo > prevFull.odometerKm) {
                val intermediateLogs = fuelLogDao.getSince(bikeProfileId, prevFull.timestampMs)
                val totalFuelSinceLastFull = intermediateLogs.sumOf { it.litresAdded } + cleanLitres
                val distanceSinceLastFull = cleanOdo - prevFull.odometerKm
                if (totalFuelSinceLastFull > 0.2 && distanceSinceLastFull > 5.0) {
                    computedMileage = (distanceSinceLastFull / totalFuelSinceLastFull)
                        .coerceIn(5.0, 120.0)

                    // Compare expected fuel burned from tank estimate vs actual litres added
                    val estimatedUsed = (profile.fuelTankCapacityL - profile.remainingFuelL).coerceAtLeast(0.0)
                    if (estimatedUsed > 0.5) {
                        val ratio = cleanLitres / estimatedUsed
                        suggestedVe = (profile.veCorrectionFactor * ratio).coerceIn(0.6, 1.4)
                    }
                }
            }
        }

        val log = FuelLogEntity(
            bikeProfileId = bikeProfileId,
            timestampMs = now,
            odometerKm = cleanOdo,
            litresAdded = cleanLitres,
            isFullTank = isFullTank,
            costInr = costInr.coerceAtLeast(0.0),
            computedMileageKmL = computedMileage
        )
        val insertedId = fuelLogDao.insert(log)

        val newRemaining = if (isFullTank) {
            profile.fuelTankCapacityL
        } else {
            (profile.remainingFuelL + cleanLitres).coerceIn(0.0, profile.fuelTankCapacityL)
        }

        val updatedProfile = profile.copy(
            remainingFuelL = newRemaining,
            currentOdometerKm = maxOf(profile.currentOdometerKm, cleanOdo),
            baselineMileageKmL = computedMileage ?: profile.baselineMileageKmL,
            veCorrectionFactor = if (applyVeCalibration && suggestedVe != null) {
                suggestedVe
            } else {
                profile.veCorrectionFactor
            }
        )
        bikeProfileDao.update(updatedProfile)

        if (profile.isActive) {
            derivedMetricsEngine.notifyRemainingFuelUpdated(newRemaining)
        }

        return RefuelResult(
            logId = insertedId,
            newRemainingFuelL = newRemaining,
            computedMileageKmL = computedMileage,
            suggestedVeFactor = suggestedVe
        )
    }
}
