package com.motocortex.app

import com.motocortex.BuildConfig
import com.motocortex.core.obd.IsoTpDtcParser.FreezeFrameSnapshot
import com.motocortex.data.local.dao.BikeProfileDao
import com.motocortex.data.local.dao.DtcHistoryDao
import com.motocortex.data.local.dao.PerformanceRunDao
import com.motocortex.data.local.dao.ServiceRecordDao
import com.motocortex.data.local.dao.TelemetryDao
import com.motocortex.data.local.dao.TripDao
import com.motocortex.data.local.entity.DtcHistoryEntity
import com.motocortex.data.local.entity.PerformanceRunEntity
import com.motocortex.data.local.entity.ServiceRecordEntity
import com.motocortex.data.local.entity.TelemetrySampleEntity
import com.motocortex.data.local.entity.TripSummaryEntity
import com.motocortex.data.repository.DiagnosticRepository
import com.motocortex.domain.trip.RiderScoreBreakdown
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.sin

/**
 * Debug-only sample data seeder so automated screenshot audits in Phase 3/4
 * display rich, authentic TVS Ronin 225 telemetry across Trips, Post-Ride Maps,
 * Performance Lab, Service Log, DTC History, and Rider Trends without needing a live ride.
 */
@Singleton
class DemoDataSeeder @Inject constructor(
    private val tripDao: TripDao,
    private val telemetryDao: TelemetryDao,
    private val dtcHistoryDao: DtcHistoryDao,
    private val performanceRunDao: PerformanceRunDao,
    private val serviceRecordDao: ServiceRecordDao,
    private val bikeProfileDao: BikeProfileDao,
    private val diagnosticRepository: DiagnosticRepository
) {
    suspend fun seedIfDebug() {
        if (!BuildConfig.DEBUG) return

        diagnosticRepository.ensureDtcDatabaseUpToDate()

        val activeProfile = bikeProfileDao.getActiveOnce()
        val profileId = activeProfile?.profileId ?: "tvs-ronin-demo"
        if (activeProfile != null && activeProfile.currentOdometerKm < 4000.0) {
            bikeProfileDao.updateOdometer(profileId, 4682.0)
        }

        val now = System.currentTimeMillis()

        // 1. Seed demo trips + GPS/lean telemetry trace (Nandi Hills corridor)
        if (tripDao.getById("demo-trip-1") == null) {
            val startMs = now - 5_400_000L
            val endMs = now - 1_200_000L
            val breakdown1 = RiderScoreBreakdown(
                smoothnessScore = 22.8f,
                disciplineScore = 21.5f,
                corneringScore = 23.0f,
                efficiencyCareScore = 21.7f,
                band = "Precision",
                avgShiftRpm = 5650f,
                hardBrakingEvents = 1,
                coldRevEvents = 0
            )
            tripDao.insert(
                TripSummaryEntity(
                    tripId = "demo-trip-1",
                    bikeProfileId = profileId,
                    startTimestamp = startMs,
                    endTimestamp = endMs,
                    totalDistanceKm = 62.4,
                    averageSpeedKmh = 54.0,
                    maxSpeedKmh = 108.0,
                    totalFuelConsumedL = 1.39,
                    averageMileageKmL = 44.8,
                    maxLeanAngleDeg = 28.5f,
                    riderAggressionScore = 89.0f,
                    startLocationName = "Hebbal, Bengaluru",
                    endLocationName = "Nandi Hills Foothills",
                    peakPowerKw = 13.8f,
                    peakTorqueNm = 18.6f,
                    maxBrakingG = 0.62f,
                    maxLateralG = 0.54f,
                    riderScoreBreakdownJson = breakdown1.toJson()
                )
            )

            // Realistic multi-bend GPS trace curving north toward Nandi Hills
            val sampleCount = 45
            val samples = (0 until sampleCount).map { idx ->
                val t = idx.toDouble() / (sampleCount - 1)
                val lat = 13.035 + t * 0.310 + 0.008 * sin(t * Math.PI * 3.0)
                val lon = 77.597 + t * 0.092 + 0.012 * sin(t * Math.PI * 5.0)
                val speed = (36 + (58 * sin(t * Math.PI)).toInt() + (idx % 7) * 2).coerceIn(22, 108)
                val lean = (28.5 * sin(t * Math.PI * 5.0)).toFloat()
                TelemetrySampleEntity(
                    tripId = "demo-trip-1",
                    timestampMs = startMs + idx * 60_000L,
                    latitude = lat,
                    longitude = lon,
                    speedKmh = speed,
                    rpm = 2400 + speed * 52,
                    coolantTempC = (54 + idx).coerceAtMost(89),
                    throttlePct = (20f + speed * 0.45f).coerceAtMost(82f),
                    engineLoadPct = (35f + speed * 0.35f).coerceAtMost(78f),
                    instantFuelRateKmL = 42.5f + (idx % 5),
                    leanAngleDeg = lean
                )
            }
            telemetryDao.insertBatch(samples)
        }

        if (tripDao.getById("demo-trip-2") == null) {
            val startMs = now - 90_000_000L
            val endMs = now - 88_200_000L
            val breakdown2 = RiderScoreBreakdown(
                smoothnessScore = 19.5f,
                disciplineScore = 18.8f,
                corneringScore = 20.4f,
                efficiencyCareScore = 19.3f,
                band = "Balanced",
                avgShiftRpm = 6100f,
                hardBrakingEvents = 3,
                coldRevEvents = 1
            )
            tripDao.insert(
                TripSummaryEntity(
                    tripId = "demo-trip-2",
                    bikeProfileId = profileId,
                    startTimestamp = startMs,
                    endTimestamp = endMs,
                    totalDistanceKm = 18.2,
                    averageSpeedKmh = 36.0,
                    maxSpeedKmh = 74.0,
                    totalFuelConsumedL = 0.44,
                    averageMileageKmL = 41.5,
                    maxLeanAngleDeg = 16.2f,
                    riderAggressionScore = 78.0f,
                    startLocationName = "Indiranagar",
                    endLocationName = "Bellandur ORR",
                    peakPowerKw = 10.4f,
                    peakTorqueNm = 16.9f,
                    maxBrakingG = 0.51f,
                    maxLateralG = 0.32f,
                    riderScoreBreakdownJson = breakdown2.toJson()
                )
            )
        }

        // 2. Seed DTC History if empty
        if (dtcHistoryDao.getAll().first().isEmpty()) {
            val freeze = FreezeFrameSnapshot(
                triggerDtc = "P0133",
                rpm = 4120,
                speedKmh = 58,
                coolantTempC = 86,
                engineLoadPct = 44,
                throttlePct = 36
            )
            dtcHistoryDao.insertAll(
                listOf(
                    DtcHistoryEntity(
                        bikeProfileId = profileId,
                        code = "P0133",
                        mode = "CONFIRMED",
                        detectedAtMs = now - 7_200_000L,
                        clearedAtMs = null,
                        freezeFrameJson = freeze.toJson(),
                        status = "ACTIVE"
                    ),
                    DtcHistoryEntity(
                        bikeProfileId = profileId,
                        code = "P0562",
                        mode = "PENDING",
                        detectedAtMs = now - 259_200_000L,
                        clearedAtMs = now - 250_000_000L,
                        freezeFrameJson = FreezeFrameSnapshot(
                            triggerDtc = "P0562",
                            rpm = 1350,
                            speedKmh = 0,
                            coolantTempC = 68,
                            engineLoadPct = 22,
                            throttlePct = 0
                        ).toJson(),
                        status = "CLEARED"
                    )
                )
            )
        }

        // 3. Seed Performance Runs if empty
        if (performanceRunDao.getAll().first().isEmpty()) {
            val runs = listOf(
                PerformanceRunEntity(
                    bikeProfileId = profileId,
                    timestampMs = now - 172_800_000L,
                    runType = "0_60",
                    timeSec = 4.58,
                    distanceMeters = 43.2,
                    peakSpeedKmh = 62.0,
                    peakRpm = 7950,
                    peakPowerKw = 14.9,
                    peakTorqueNm = 19.8
                ),
                PerformanceRunEntity(
                    bikeProfileId = profileId,
                    timestampMs = now - 172_400_000L,
                    runType = "0_100",
                    timeSec = 11.42,
                    distanceMeters = 196.4,
                    peakSpeedKmh = 102.0,
                    peakRpm = 8350,
                    peakPowerKw = 15.1,
                    peakTorqueNm = 19.9
                ),
                PerformanceRunEntity(
                    bikeProfileId = profileId,
                    timestampMs = now - 86_400_000L,
                    runType = "60_0_BRAKE",
                    timeSec = 2.16,
                    distanceMeters = 18.4,
                    peakSpeedKmh = 61.0,
                    peakRpm = 4200,
                    peakPowerKw = 0.0,
                    peakTorqueNm = 0.0
                ),
                PerformanceRunEntity(
                    bikeProfileId = profileId,
                    timestampMs = now - 86_000_000L,
                    runType = "QUARTER_MILE",
                    timeSec = 16.34,
                    distanceMeters = 402.336,
                    peakSpeedKmh = 118.0,
                    peakRpm = 8400,
                    peakPowerKw = 15.1,
                    peakTorqueNm = 19.8
                ),
                PerformanceRunEntity(
                    bikeProfileId = profileId,
                    timestampMs = now - 85_000_000L,
                    runType = "TOP_SPEED",
                    timeSec = 24.0,
                    distanceMeters = 780.0,
                    peakSpeedKmh = 134.0,
                    peakRpm = 8480,
                    peakPowerKw = 15.2,
                    peakTorqueNm = 19.6
                )
            )
            runs.forEach { performanceRunDao.insert(it) }
        }

        // 4. Seed Service Records if empty
        if (serviceRecordDao.getAll().first().isEmpty()) {
            serviceRecordDao.insert(
                ServiceRecordEntity(
                    bikeProfileId = profileId,
                    serviceDateMs = now - 1_800_000_000L,
                    odometerKm = 3200.0,
                    category = "OIL",
                    notes = "Motul 7100 10W-40 1.4L + OEM oil filter & strainer clean",
                    costInr = 1280.0,
                    nextDueKm = 6200.0
                )
            )
            serviceRecordDao.insert(
                ServiceRecordEntity(
                    bikeProfileId = profileId,
                    serviceDateMs = now - 259_200_000L,
                    odometerKm = 4320.0,
                    category = "CHAIN",
                    notes = "Motul C1 clean, C2 Road lube + 25mm slack adjust",
                    costInr = 450.0,
                    nextDueKm = 4820.0
                )
            )
            serviceRecordDao.insert(
                ServiceRecordEntity(
                    bikeProfileId = profileId,
                    serviceDateMs = now - 900_000_000L,
                    odometerKm = 4000.0,
                    category = "BRAKES",
                    notes = "DOT 4 brake bleed + sintered front pads check",
                    costInr = 650.0,
                    nextDueKm = 10000.0
                )
            )
        }
    }
}
