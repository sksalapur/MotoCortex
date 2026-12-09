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
    val suggestedVeFactor: Double?,
    val estimatedDteKm: Double
)

data class DteCalibrationResult(
    val remainingFuelL: Double,
    val baselineMileageKmL: Double,
    val resultingDteKm: Double,
    val wasClampedToTank: Boolean
)

/**
 * Pure Kotlin math converting a bike cluster Distance-to-Empty reading (e.g., `30 km`)
 * into an equivalent calibrated tank fuel volume (`targetDteKm / baselineMileageKmL`)
 * clamped cleanly to physical tank capacity.
 */
object DteCalibrationMath {
    fun computeFromTargetDte(
        targetDteKm: Double,
        baselineMileageKmL: Double,
        tankCapacityL: Double
    ): DteCalibrationResult {
        val cleanCap = tankCapacityL.coerceAtLeast(1.0)
        val cleanBaseline = baselineMileageKmL.coerceIn(5.0, 120.0)
        val cleanTarget = targetDteKm.coerceAtLeast(0.0)
        val rawFuel = cleanTarget / cleanBaseline
        val clampedFuel = rawFuel.coerceIn(0.0, cleanCap)
        return DteCalibrationResult(
            remainingFuelL = clampedFuel,
            baselineMileageKmL = cleanBaseline,
            resultingDteKm = (clampedFuel * cleanBaseline).coerceAtLeast(0.0),
            wasClampedToTank = rawFuel > cleanCap
        )
    }
}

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

        val updatedBaseline = computedMileage ?: profile.baselineMileageKmL
        val updatedProfile = profile.copy(
            remainingFuelL = newRemaining,
            currentOdometerKm = maxOf(profile.currentOdometerKm, cleanOdo),
            baselineMileageKmL = updatedBaseline,
            veCorrectionFactor = if (applyVeCalibration && suggestedVe != null) {
                suggestedVe
            } else {
                profile.veCorrectionFactor
            }
        )
        bikeProfileDao.update(updatedProfile)

        if (profile.isActive) {
            derivedMetricsEngine.notifyFuelCalibrationUpdated(newRemaining, updatedBaseline)
        }

        return RefuelResult(
            logId = insertedId,
            newRemainingFuelL = newRemaining,
            computedMileageKmL = computedMileage,
            suggestedVeFactor = suggestedVe,
            estimatedDteKm = (newRemaining * updatedBaseline).coerceAtLeast(0.0)
        )
    }

    /**
     * Calibrates remaining fuel level & baseline economy from a bike's cluster DTE readout
     * so ongoing live consumption and future Log Refuel additions track the cluster closely.
     */
    suspend fun calibrateRangeFromDte(
        bikeProfileId: String,
        targetDteKm: Double,
        baselineMileageKmL: Double
    ): DteCalibrationResult? {
        val profile = bikeProfileDao.getByIdOnce(bikeProfileId) ?: return null
        val calibrated = DteCalibrationMath.computeFromTargetDte(
            targetDteKm = targetDteKm,
            baselineMileageKmL = baselineMileageKmL,
            tankCapacityL = profile.fuelTankCapacityL
        )
        bikeProfileDao.update(
            profile.copy(
                remainingFuelL = calibrated.remainingFuelL,
                baselineMileageKmL = calibrated.baselineMileageKmL
            )
        )
        if (profile.isActive) {
            derivedMetricsEngine.notifyFuelCalibrationUpdated(
                newRemainingL = calibrated.remainingFuelL,
                newBaselineKmL = calibrated.baselineMileageKmL
            )
        }
        return calibrated
    }
}
