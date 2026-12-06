package com.motocortex.data.repository

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.motocortex.data.local.MotoCortexDatabase
import com.motocortex.data.local.entity.TelemetrySampleEntity
import com.motocortex.data.local.entity.TripSummaryEntity
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE, application = Application::class)
class ExportManagerTest {

    private lateinit var db: MotoCortexDatabase
    private lateinit var exportManager: ExportManager
    private lateinit var originalLocale: Locale

    @Before
    fun setup() {
        originalLocale = Locale.getDefault()
        val context: Context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, MotoCortexDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        exportManager = ExportManager(context, db.tripDao(), db.telemetryDao())
    }

    @After
    fun teardown() {
        Locale.setDefault(originalLocale)
        db.close()
    }

    private fun sampleTrip() = TripSummaryEntity(
        tripId = "trip-export-1",
        bikeProfileId = "ronin-1",
        startTimestamp = 1_733_500_000_000L,
        endTimestamp = 1_733_503_600_000L,
        totalDistanceKm = 42.5,
        averageSpeedKmh = 42.5,
        maxSpeedKmh = 98.0,
        totalFuelConsumedL = 0.96,
        averageMileageKmL = 44.2,
        maxLeanAngleDeg = 28.4f,
        riderAggressionScore = 88.0f
    )

    @Test
    fun `buildGpx emits valid GPX 1_1 XML and filters out null-GPS samples`() {
        val samples = listOf(
            TelemetrySampleEntity(
                tripId = "trip-export-1", timestampMs = 1_733_500_010_000L,
                latitude = 13.0827, longitude = 77.5946,
                speedKmh = 72, rpm = 4850, coolantTempC = 84,
                throttlePct = 42.3f, engineLoadPct = 54.0f, instantFuelRateKmL = 43.2f, leanAngleDeg = 18.5f
            ),
            TelemetrySampleEntity(
                tripId = "trip-export-1", timestampMs = 1_733_500_011_000L,
                latitude = null, longitude = null,
                speedKmh = 70, rpm = 4700, coolantTempC = 84,
                throttlePct = 35.0f, engineLoadPct = 48.0f
            )
        )

        val gpx = exportManager.buildGpx(sampleTrip(), samples)
        assertTrue(gpx.contains("""<gpx version="1.1" creator="MotoCortex""""))
        assertTrue(gpx.contains("""<trkpt lat="13.0827" lon="77.5946">"""))
        assertTrue(gpx.contains("<motocortex:speed>72</motocortex:speed>"))
        assertTrue(gpx.contains("<motocortex:lean>18.5</motocortex:lean>"))
        // Only 1 <trkpt> since the second sample lacked GPS coordinates
        assertTrue(gpx.split("<trkpt ").size == 2)
    }

    @Test
    fun `buildCsv preserves columns and nullable optional metrics cleanly`() {
        val samples = listOf(
            TelemetrySampleEntity(
                tripId = "trip-export-1", timestampMs = 1000L,
                latitude = 13.01, longitude = 77.61,
                speedKmh = 60, rpm = 4100, coolantTempC = 82,
                throttlePct = 38.25f, engineLoadPct = 44.50f,
                instantFuelRateKmL = 45.125f, leanAngleDeg = -14.75f
            ),
            TelemetrySampleEntity(
                tripId = "trip-export-1", timestampMs = 2000L,
                latitude = null, longitude = null,
                speedKmh = 0, rpm = 1350, coolantTempC = 83,
                throttlePct = 0.0f, engineLoadPct = 18.0f,
                instantFuelRateKmL = null, leanAngleDeg = null
            )
        )

        val csv = exportManager.buildCsv(samples)
        val lines = csv.trim().lines()
        assertTrue(lines.size == 3)
        assertTrue(lines[0].startsWith("timestamp,latitude,longitude,speed_kmh"))
        assertTrue(lines[1] == "1000,13.01,77.61,60,4100,82,38.25,44.50,45.125,-14.75")
        assertTrue(lines[2] == "2000,,,0,1350,83,0.00,18.00,,")
    }

    @Test
    fun `GPX and CSV always format decimals with US period even under German default locale`() {
        Locale.setDefault(Locale.GERMANY)
        val samples = listOf(
            TelemetrySampleEntity(
                tripId = "trip-export-1", timestampMs = 1_733_500_010_000L,
                latitude = 13.08, longitude = 77.59,
                speedKmh = 72, rpm = 4850, coolantTempC = 84,
                throttlePct = 42.34f, engineLoadPct = 54.12f,
                instantFuelRateKmL = 43.215f, leanAngleDeg = 18.5f
            )
        )

        val csv = exportManager.buildCsv(samples)
        val gpx = exportManager.buildGpx(sampleTrip(), samples)
        assertTrue(csv.contains("42.34,54.12,43.215,18.50"))
        assertFalse(csv.contains("42,34"))
        assertTrue(gpx.contains("<motocortex:throttle>42.3</motocortex:throttle>"))
        assertTrue(gpx.contains("<motocortex:lean>18.5</motocortex:lean>"))
    }

    @Test
    fun `buildGpx handles trips with zero GPS fixes gracefully without malformed XML`() {
        val gpx = exportManager.buildGpx(sampleTrip(), emptyList())
        assertTrue(gpx.contains("<trkseg>"))
        assertTrue(gpx.contains("</trkseg>"))
        assertFalse(gpx.contains("<trkpt"))
    }
}
