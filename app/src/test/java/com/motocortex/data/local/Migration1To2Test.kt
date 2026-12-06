package com.motocortex.data.local

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.motocortex.data.local.entity.FuelLogEntity
import com.motocortex.data.local.entity.PerformanceRunEntity
import com.motocortex.data.local.entity.ServiceRecordEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE, application = Application::class)
class Migration1To2Test {

    private lateinit var context: Context
    private val dbName = "migration_test.db"

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        context.deleteDatabase(dbName)
    }

    @After
    fun teardown() {
        context.deleteDatabase(dbName)
    }

    @Test
    fun `migrate v1 to v2 preserves existing bike profiles, trips, samples, dtcs and supports v2 tables`() = runTest {
        // 1. Create authentic v1 SQLite schema & insert baseline user data
        val helperConfig = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(dbName)
            .callback(object : SupportSQLiteOpenHelper.Callback(1) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        """
                        CREATE TABLE IF NOT EXISTS `bike_profiles` (
                            `profileId` TEXT NOT NULL,
                            `bikeName` TEXT NOT NULL,
                            `fuelTankCapacityL` REAL NOT NULL,
                            `voltageOffsetV` REAL NOT NULL,
                            `gearCount` INTEGER NOT NULL,
                            `gearRatiosJson` TEXT NOT NULL,
                            `supportedPidsJson` TEXT NOT NULL,
                            `isActive` INTEGER NOT NULL,
                            PRIMARY KEY(`profileId`)
                        )
                        """.trimIndent()
                    )
                    db.execSQL(
                        """
                        CREATE TABLE IF NOT EXISTS `trip_summaries` (
                            `tripId` TEXT NOT NULL,
                            `bikeProfileId` TEXT NOT NULL,
                            `startTimestamp` INTEGER NOT NULL,
                            `endTimestamp` INTEGER NOT NULL,
                            `totalDistanceKm` REAL NOT NULL,
                            `averageSpeedKmh` REAL NOT NULL,
                            `maxSpeedKmh` REAL NOT NULL,
                            `totalFuelConsumedL` REAL NOT NULL,
                            `averageMileageKmL` REAL NOT NULL,
                            `maxLeanAngleDeg` REAL NOT NULL,
                            `riderAggressionScore` REAL NOT NULL,
                            `isSyncedToCloud` INTEGER NOT NULL,
                            PRIMARY KEY(`tripId`)
                        )
                        """.trimIndent()
                    )
                    db.execSQL(
                        """
                        CREATE TABLE IF NOT EXISTS `telemetry_samples` (
                            `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                            `tripId` TEXT NOT NULL,
                            `timestampMs` INTEGER NOT NULL,
                            `latitude` REAL,
                            `longitude` REAL,
                            `speedKmh` INTEGER NOT NULL,
                            `rpm` INTEGER NOT NULL,
                            `coolantTempC` INTEGER NOT NULL,
                            `throttlePct` REAL NOT NULL,
                            `engineLoadPct` REAL NOT NULL,
                            `instantFuelRateKmL` REAL,
                            `leanAngleDeg` REAL,
                            FOREIGN KEY(`tripId`) REFERENCES `trip_summaries`(`tripId`) ON UPDATE NO ACTION ON DELETE CASCADE
                        )
                        """.trimIndent()
                    )
                    db.execSQL("CREATE INDEX IF NOT EXISTS `index_telemetry_samples_tripId` ON `telemetry_samples` (`tripId`)")
                    db.execSQL(
                        """
                        CREATE TABLE IF NOT EXISTS `dtc_codes` (
                            `code` TEXT NOT NULL,
                            `category` TEXT NOT NULL,
                            `shortDescription` TEXT NOT NULL,
                            `longDescription` TEXT NOT NULL,
                            `severity` TEXT NOT NULL,
                            `suggestedAction` TEXT NOT NULL,
                            PRIMARY KEY(`code`)
                        )
                        """.trimIndent()
                    )

                    // Insert v1 user records
                    db.execSQL(
                        """
                        INSERT INTO bike_profiles VALUES (
                            'ronin-1', 'TVS Ronin 225', 14.0, 0.3, 5, '{"1":[0.004,0.008]}', '["010C","010D"]', 1
                        )
                        """.trimIndent()
                    )
                    db.execSQL(
                        """
                        INSERT INTO trip_summaries VALUES (
                            'trip-1', 'ronin-1', 1000, 2000, 24.5, 48.0, 89.0, 0.58, 42.2, 22.0, 25.0, 0
                        )
                        """.trimIndent()
                    )
                    db.execSQL(
                        """
                        INSERT INTO telemetry_samples (tripId, timestampMs, latitude, longitude, speedKmh, rpm, coolantTempC, throttlePct, engineLoadPct, instantFuelRateKmL, leanAngleDeg)
                        VALUES ('trip-1', 1500, 12.97, 77.59, 64, 4300, 82, 35.0, 48.0, 41.0, 12.5)
                        """.trimIndent()
                    )
                    db.execSQL(
                        """
                        INSERT INTO dtc_codes VALUES (
                            'P0133', 'Powertrain', 'O2 Slow', 'Long desc', 'Warning', 'Check wiring'
                        )
                        """.trimIndent()
                    )
                }

                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            })
            .build()

        val v1Helper = FrameworkSQLiteOpenHelperFactory().create(helperConfig)
        v1Helper.writableDatabase.close()

        // 2. Open with Room v2 + explicit MIGRATION_1_2 (fails if schema identity does not match)
        val roomDb = Room.databaseBuilder(context, MotoCortexDatabase::class.java, dbName)
            .addMigrations(MotoCortexMigrations.MIGRATION_1_2)
            .allowMainThreadQueries()
            .build()

        try {
            val profile = roomDb.bikeProfileDao().getByIdOnce("ronin-1")
            assertNotNull(profile)
            assertEquals("TVS Ronin 225", profile!!.bikeName)
            assertEquals(12.0, profile.tpsIdlePct, 0.001)
            assertEquals(88.0, profile.tpsWotPct, 0.001)
            assertEquals(225.9, profile.displacementCc, 0.001)
            assertEquals(8500, profile.redlineRpm)
            assertEquals(6000, profile.shiftRpm)
            assertEquals("{\"1\":[0.004,0.008]}", profile.gearRatiosJson)

            val trip = roomDb.tripDao().getById("trip-1")
            assertNotNull(trip)
            assertEquals(24.5, trip!!.totalDistanceKm, 0.001)
            assertEquals(0f, trip.peakPowerKw, 0.001f)

            val samples = roomDb.telemetryDao().getByTripIdOnce("trip-1")
            assertEquals(1, samples.size)
            assertEquals(64, samples.first().speedKmh)

            val dtc = roomDb.dtcDao().getByCodeOnce("P0133")
            assertNotNull(dtc)

            // 3. Verify all 4 newly created v2 tables accept reads/writes
            roomDb.fuelLogDao().insert(
                FuelLogEntity(
                    bikeProfileId = "ronin-1",
                    timestampMs = 5000L,
                    odometerKm = 1200.0,
                    litresAdded = 9.5,
                    isFullTank = true,
                    costInr = 980.0,
                    computedMileageKmL = 41.2
                )
            )
            assertEquals(1, roomDb.fuelLogDao().getByBikeProfile("ronin-1").first().size)

            roomDb.performanceRunDao().insert(
                PerformanceRunEntity(
                    bikeProfileId = "ronin-1",
                    timestampMs = 6000L,
                    runType = "0_60",
                    timeSec = 4.2,
                    distanceMeters = 45.0,
                    peakSpeedKmh = 62.0,
                    peakRpm = 7800,
                    peakPowerKw = 14.8,
                    peakTorqueNm = 19.6
                )
            )
            assertNotNull(roomDb.performanceRunDao().getBestTimedRun("0_60"))

            roomDb.serviceRecordDao().insert(
                ServiceRecordEntity(
                    bikeProfileId = "ronin-1",
                    serviceDateMs = 7000L,
                    odometerKm = 1500.0,
                    category = "OIL",
                    notes = "Motul 10W-30 + oil filter",
                    costInr = 1150.0,
                    nextDueKm = 5500.0
                )
            )
            assertEquals(1, roomDb.serviceRecordDao().getByBikeProfile("ronin-1").first().size)
        } finally {
            roomDb.close()
        }
    }
}
