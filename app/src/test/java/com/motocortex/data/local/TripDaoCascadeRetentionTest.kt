package com.motocortex.data.local

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.motocortex.data.local.entity.TelemetrySampleEntity
import com.motocortex.data.local.entity.TripSummaryEntity
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE, application = Application::class)
class TripDaoCascadeRetentionTest {

    private lateinit var db: MotoCortexDatabase

    @Before
    fun setup() {
        val context: Context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, MotoCortexDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun teardown() {
        db.close()
    }

    @Test
    fun `finalizing trip summary via update or upsert preserves all recorded GPS telemetry samples`() = runTest {
        val tripId = "ride-ronin-1700m"
        val tripDao = db.tripDao()
        val telemetryDao = db.telemetryDao()

        // 1. Insert initial summary at trip start
        val initial = TripSummaryEntity(
            tripId = tripId,
            bikeProfileId = "tvs-ronin-225",
            startTimestamp = 1_700_000_000_000L,
            endTimestamp = 0L,
            totalDistanceKm = 0.0,
            averageSpeedKmh = 0.0,
            maxSpeedKmh = 0.0,
            totalFuelConsumedL = 0.0,
            averageMileageKmL = 0.0
        )
        tripDao.insert(initial)

        // 2. Persist 1 Hz GPS + telemetry batch
        val recordedSamples = listOf(
            TelemetrySampleEntity(
                tripId = tripId,
                timestampMs = 1_700_000_001_000L,
                latitude = 15.8101,
                longitude = 74.4932,
                speedKmh = 32,
                rpm = 3800,
                coolantTempC = 78,
                throttlePct = 24f,
                engineLoadPct = 35f,
                leanAngleDeg = 6.5f
            ),
            TelemetrySampleEntity(
                tripId = tripId,
                timestampMs = 1_700_000_002_000L,
                latitude = 15.8124,
                longitude = 74.4958,
                speedKmh = 48,
                rpm = 4600,
                coolantTempC = 80,
                throttlePct = 38f,
                engineLoadPct = 44f,
                leanAngleDeg = 14.2f
            )
        )
        telemetryDao.insertBatch(recordedSamples)

        // 3. Finalize summary via BOTH update() and @Upsert insert() (regression check vs REPLACE)
        val updated = initial.copy(
            endTimestamp = 1_700_000_226_000L,
            totalDistanceKm = 1.72,
            averageSpeedKmh = 27.4,
            maxSpeedKmh = 54.0,
            startLocationName = "15.810°N, 74.493°E",
            endLocationName = "15.812°N, 74.496°E"
        )
        tripDao.update(updated)
        tripDao.insert(updated.copy(maxLeanAngleDeg = 14.2f))

        val persisted = telemetryDao.getByTripIdOnce(tripId)
        assertEquals(2, persisted.size)
        assertEquals(15.8101, persisted[0].latitude ?: 0.0, 1e-6)
        assertEquals(74.4958, persisted[1].longitude ?: 0.0, 1e-6)
        assertEquals(14.2f, db.tripDao().getById(tripId)?.maxLeanAngleDeg ?: 0f, 0.01f)
    }
}
