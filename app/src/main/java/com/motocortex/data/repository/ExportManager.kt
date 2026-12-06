package com.motocortex.data.repository

import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.FileProvider
import com.motocortex.data.local.dao.TelemetryDao
import com.motocortex.data.local.dao.TripDao
import com.motocortex.data.local.entity.TelemetrySampleEntity
import com.motocortex.data.local.entity.TripSummaryEntity
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Exports trip data to GPX or CSV format and shares via Android ShareSheet.
 *
 * Files are written to the app's cache directory (`cache/exports/`) and
 * exposed via [FileProvider] for secure external sharing.
 */
@Singleton
class ExportManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val tripDao: TripDao,
    private val telemetryDao: TelemetryDao
) {
    companion object {
        private const val TAG = "ExportManager"
        private const val AUTHORITY_SUFFIX = ".fileprovider"
        private const val EXPORT_DIR = "exports"
    }

    private val isoFormat = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).also {
        it.timeZone = TimeZone.getTimeZone("UTC")
    }
    private val fileDateFormat = SimpleDateFormat("yyyy-MM-dd_HH-mm", Locale.US)
    private val displayDateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())

    /** Exports the trip to a .gpx file and launches the ShareSheet. */
    suspend fun exportToGpx(tripId: String) {
        val trip = tripDao.getById(tripId) ?: run {
            Log.w(TAG, "Trip not found: $tripId")
            return
        }
        val samples = telemetryDao.getByTripIdOnce(tripId)

        val gpxContent = buildGpx(trip, samples)
        val dateStr = fileDateFormat.format(Date(trip.startTimestamp))
        val fileName = "MotoCortex_Trip_${dateStr}.gpx"

        shareFile(fileName, "application/gpx+xml", gpxContent.toByteArray(Charsets.UTF_8))
    }

    /** Exports the trip to a .csv file and launches the ShareSheet. */
    suspend fun exportToCsv(tripId: String) {
        val trip = tripDao.getById(tripId) ?: run {
            Log.w(TAG, "Trip not found: $tripId")
            return
        }
        val samples = telemetryDao.getByTripIdOnce(tripId)

        val csvContent = buildCsv(samples)
        val dateStr = fileDateFormat.format(Date(trip.startTimestamp))
        val fileName = "MotoCortex_Trip_${dateStr}.csv"

        shareFile(fileName, "text/csv", csvContent.toByteArray(Charsets.UTF_8))
    }

    /** Generates a human-readable text summary and shares via ShareSheet. */
    suspend fun shareSummaryText(tripId: String) {
        val trip = tripDao.getById(tripId) ?: return

        val durationMs = trip.endTimestamp - trip.startTimestamp
        val hours = durationMs / 3_600_000
        val minutes = (durationMs % 3_600_000) / 60_000
        val dateStr = displayDateFormat.format(Date(trip.startTimestamp))

        val band = when {
            trip.riderAggressionScore <= 30f -> "Eco 🌿"
            trip.riderAggressionScore <= 60f -> "Balanced ⚖️"
            else -> "Sport 🔥"
        }

        val text = buildString {
            appendLine("🏍️ MotoCortex Ride Summary")
            appendLine("━━━━━━━━━━━━━━━━━━━━━━━━━")
            appendLine("📅 $dateStr")
            appendLine("📏 Distance: ${String.format(Locale.US, "%.1f", trip.totalDistanceKm)} km")
            appendLine("⏱️ Duration: ${hours}h ${minutes}m")
            appendLine("🚀 Max Speed: ${String.format(Locale.US, "%.0f", trip.maxSpeedKmh)} km/h")
            appendLine("📊 Avg Speed: ${String.format(Locale.US, "%.0f", trip.averageSpeedKmh)} km/h")
            appendLine("⛽ Mileage: ${String.format(Locale.US, "%.1f", trip.averageMileageKmL)} km/L")
            appendLine("💧 Fuel Used: ${String.format(Locale.US, "%.2f", trip.totalFuelConsumedL)} L")
            appendLine("🎯 Rider Style: $band (${String.format(Locale.US, "%.0f", trip.riderAggressionScore)}/100)")
            appendLine("↩️ Max Lean: ${String.format(Locale.US, "%.1f", trip.maxLeanAngleDeg)}°")
            appendLine()
            appendLine("Recorded with MotoCortex — Open-source moto telemetry")
        }

        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
            putExtra(Intent.EXTRA_SUBJECT, "My Ride on $dateStr")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(Intent.createChooser(intent, "Share Ride Summary").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        })
    }

    // ── Private helpers ───────────────────────────────────────────────

    private fun shareFile(fileName: String, mimeType: String, bytes: ByteArray) {
        val exportDir = File(context.cacheDir, EXPORT_DIR).also { it.mkdirs() }
        val file = File(exportDir, fileName)
        file.writeBytes(bytes)

        val authority = context.packageName + AUTHORITY_SUFFIX
        val uri = FileProvider.getUriForFile(context, authority, file)

        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(Intent.createChooser(intent, "Export Trip Data").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        })

        Log.i(TAG, "Sharing: $fileName (${bytes.size} bytes)")
    }

    internal fun buildGpx(
        trip: TripSummaryEntity,
        samples: List<TelemetrySampleEntity>
    ): String = buildString {
        val tripName = "MotoCortex Trip ${displayDateFormat.format(Date(trip.startTimestamp))}"
        val gpsPoints = samples.filter { it.latitude != null && it.longitude != null }

        appendLine("""<?xml version="1.0" encoding="UTF-8"?>""")
        appendLine(
            """<gpx version="1.1" creator="MotoCortex" """ +
            """xmlns="http://www.topografix.com/GPX/1/1" """ +
            """xmlns:motocortex="https://github.com/motocortex/schema">"""
        )
        appendLine("""  <metadata><name>$tripName</name></metadata>""")
        appendLine("""  <trk>""")
        appendLine("""    <name>$tripName</name>""")
        appendLine("""    <trkseg>""")

        for (sample in gpsPoints) {
            val lat = sample.latitude!!
            val lon = sample.longitude!!
            val time = isoFormat.format(Date(sample.timestampMs))
            appendLine("""      <trkpt lat="$lat" lon="$lon">""")
            appendLine("""        <ele>0</ele>""")
            appendLine("""        <time>$time</time>""")
            appendLine("""        <extensions>""")
            appendLine("""          <motocortex:speed>${sample.speedKmh}</motocortex:speed>""")
            appendLine("""          <motocortex:rpm>${sample.rpm}</motocortex:rpm>""")
            appendLine("""          <motocortex:coolant>${sample.coolantTempC}</motocortex:coolant>""")
            appendLine("""          <motocortex:throttle>${String.format(Locale.US, "%.1f", sample.throttlePct)}</motocortex:throttle>""")
            sample.leanAngleDeg?.let {
                appendLine("""          <motocortex:lean>${String.format(Locale.US, "%.1f", it)}</motocortex:lean>""")
            }
            appendLine("""        </extensions>""")
            appendLine("""      </trkpt>""")
        }

        appendLine("""    </trkseg>""")
        appendLine("""  </trk>""")
        appendLine("""</gpx>""")
    }

    internal fun buildCsv(samples: List<TelemetrySampleEntity>): String = buildString {
        // Header
        appendLine("timestamp,latitude,longitude,speed_kmh,rpm,coolant_c," +
                "throttle_pct,engine_load_pct,instant_fuel_kml,lean_angle_deg")

        for (s in samples) {
            appendLine(
                "${s.timestampMs}," +
                "${s.latitude ?: ""}," +
                "${s.longitude ?: ""}," +
                "${s.speedKmh}," +
                "${s.rpm}," +
                "${s.coolantTempC}," +
                "${String.format(Locale.US, "%.2f", s.throttlePct)}," +
                "${String.format(Locale.US, "%.2f", s.engineLoadPct)}," +
                "${s.instantFuelRateKmL?.let { String.format(Locale.US, "%.3f", it) } ?: ""}," +
                "${s.leanAngleDeg?.let { String.format(Locale.US, "%.2f", it) } ?: ""}"
            )
        }
    }
}
