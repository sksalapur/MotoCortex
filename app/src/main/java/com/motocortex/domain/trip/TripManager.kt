package com.motocortex.domain.trip

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.os.Looper
import android.util.Log
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.motocortex.core.bluetooth.Elm327Service
import com.motocortex.data.local.dao.BikeProfileDao
import com.motocortex.data.local.dao.TelemetryDao
import com.motocortex.data.local.dao.TripDao
import com.motocortex.data.local.entity.TelemetrySampleEntity
import com.motocortex.data.local.entity.TripSummaryEntity
import com.motocortex.domain.metrics.DerivedMetricsEngine


import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Manages the trip recording lifecycle: start, sample telemetry at 1 Hz,
 * batch-insert to Room every 10 seconds, accumulate running totals,
 * and finalize on stop.
 *
 * Integrates GPS via [FusedLocationProviderClient] at 1-second intervals.
 *
 * ## Auto-stop logic
 * If RPM == 0 for >60 consecutive seconds during recording,
 * emits an [AutoStopPrompt]. If no response after 3 minutes total, auto-stops.
 */
@Singleton
class TripManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val tripDao: TripDao,
    private val telemetryDao: TelemetryDao,
    private val bikeProfileDao: BikeProfileDao,
    private val elm327Service: Elm327Service,
    private val derivedMetricsEngine: DerivedMetricsEngine,
    private val sensorFusionManager: SensorFusionManager,
    private val riderScoreCalculator: RiderScoreCalculator
) {
    companion object {
        private const val TAG = "TripManager"
        private const val BATCH_SIZE = 10
        private const val AUTO_STOP_PROMPT_MS = 60_000L    // 1 minute
        private const val AUTO_STOP_FORCE_MS = 180_000L    // 3 minutes
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    // ── Observable state ─────────────────────────────────────────────

    private val _tripState = MutableStateFlow<TripState>(TripState.Idle)
    val tripState: StateFlow<TripState> = _tripState.asStateFlow()

    private val _autoStopPrompt = MutableSharedFlow<AutoStopPrompt>(replay = 0, extraBufferCapacity = 1)
    val autoStopPrompt: SharedFlow<AutoStopPrompt> = _autoStopPrompt.asSharedFlow()

    // ── Internal state ───────────────────────────────────────────────

    private var recordingJob: Job? = null
    private var autoStopJob: Job? = null
    private var locationCallback: LocationCallback? = null
    private var fusedLocationClient: FusedLocationProviderClient? = null

    // Accumulators
    private var currentTripId: String? = null
    private var tripStartTime = 0L
    private var totalDistanceKm = 0.0
    private var maxSpeedKmh = 0.0
    private var sumSpeed = 0.0
    private var speedSamples = 0
    private var totalFuelL = 0.0
    private var lastLat: Double? = null
    private var lastLon: Double? = null
    private var lastLocation: Location? = null
    private var maxLeanAngle = 0f

    // ── Public API ───────────────────────────────────────────────────

    /**
     * Starts a new trip recording session.
     */
    @SuppressLint("MissingPermission")
    fun startTrip() {
        if (_tripState.value is TripState.Recording) return

        val tripId = UUID.randomUUID().toString()
        currentTripId = tripId
        tripStartTime = System.currentTimeMillis()

        // Reset accumulators
        totalDistanceKm = 0.0
        maxSpeedKmh = 0.0
        sumSpeed = 0.0
        speedSamples = 0
        totalFuelL = 0.0
        lastLat = null
        lastLon = null
        lastLocation = null
        maxLeanAngle = 0f

        // Reset fuel calculator for new trip
        derivedMetricsEngine.resetForNewTrip()

        // Create initial trip summary in Room
        scope.launch {
            val profileId = bikeProfileDao.getActiveOnce()?.profileId ?: "default"
            tripDao.insert(
                TripSummaryEntity(
                    tripId = tripId,
                    bikeProfileId = profileId,
                    startTimestamp = tripStartTime,
                    endTimestamp = 0L,
                    totalDistanceKm = 0.0,
                    averageSpeedKmh = 0.0,
                    maxSpeedKmh = 0.0,
                    totalFuelConsumedL = 0.0,
                    averageMileageKmL = 0.0
                )
            )
        }

        // Start GPS tracking
        startGpsTracking()

        // Start phone sensor tracking
        sensorFusionManager.startListening()

        // Start telemetry sampling coroutine
        startSampling(tripId)

        // Start auto-stop detection
        startAutoStopDetection()

        // Keep recording alive with screen off
        TripRecordingService.start(context)

        _tripState.value = TripState.Recording(
            tripId = tripId,
            startTime = tripStartTime,
            elapsedMs = 0L,
            distanceKm = 0.0,
            currentFuelL = 0.0
        )

        Log.i(TAG, "Trip started: $tripId")
    }

    /**
     * Stops the current trip and finalizes the summary.
     */
    fun stopTrip() {
        val tripId = currentTripId ?: return

        recordingJob?.cancel()
        autoStopJob?.cancel()
        stopGpsTracking()
        sensorFusionManager.stopListening()

        // Finalize trip summary + compute rider score
        scope.launch {
            val endTime = System.currentTimeMillis()
            val avgSpeed = if (speedSamples > 0) sumSpeed / speedSamples else 0.0
            val avgMileage = if (totalFuelL > 0.01) totalDistanceKm / totalFuelL else 0.0

            // Compute rider score from recorded telemetry
            val samples = telemetryDao.getByTripIdOnce(tripId)
            val riderScore = riderScoreCalculator.calculateScore(
                samples = samples,
                tripAverageKmL = avgMileage
            )

            val existing = tripDao.getById(tripId)
            if (existing != null) {
                tripDao.insert(
                    existing.copy(
                        endTimestamp = endTime,
                        totalDistanceKm = totalDistanceKm,
                        averageSpeedKmh = avgSpeed,
                        maxSpeedKmh = maxSpeedKmh,
                        totalFuelConsumedL = totalFuelL,
                        averageMileageKmL = avgMileage,
                        maxLeanAngleDeg = maxLeanAngle,
                        riderAggressionScore = riderScore.score
                    )
                )
            }

            Log.i(TAG, "Trip ended: $tripId — " +
                    "${String.format("%.1f", totalDistanceKm)} km, " +
                    "${String.format("%.1f", avgSpeed)} km/h avg, " +
                    "${String.format("%.2f", totalFuelL)} L fuel")
        }

        _tripState.value = TripState.Ended(tripId)

        // Stop foreground service + release wakelock
        TripRecordingService.stop(context)
        // Auto-reset to Idle after a short delay
        scope.launch {
            delay(500)
            _tripState.value = TripState.Idle
        }

        currentTripId = null
    }

    /**
     * Called when the user dismisses the auto-stop prompt ("Keep Recording").
     */
    fun keepRecording() {
        // Restart auto-stop detection from scratch
        autoStopJob?.cancel()
        startAutoStopDetection()
    }

    // ── GPS Tracking ─────────────────────────────────────────────────

    @SuppressLint("MissingPermission")
    private fun startGpsTracking() {
        try {
            fusedLocationClient = LocationServices.getFusedLocationProviderClient(context)

            val locationRequest = LocationRequest.Builder(
                Priority.PRIORITY_HIGH_ACCURACY, 1000L
            ).setMinUpdateIntervalMillis(1000L).build()

            locationCallback = object : LocationCallback() {
                override fun onLocationResult(result: LocationResult) {
                    result.lastLocation?.let { location ->
                        val prevLat = lastLat
                        val prevLon = lastLon

                        if (prevLat != null && prevLon != null) {
                            val distKm = haversineKm(prevLat, prevLon, location.latitude, location.longitude)
                            // Prefer OBD speed integration; fall back to GPS Haversine if OBD speed is unavailable
                            if (elm327Service.telemetryState.value.speedKmh == null && distKm > 0.002) {
                                totalDistanceKm += distKm
                            }
                        }

                        lastLat = location.latitude
                        lastLon = location.longitude
                        lastLocation = location
                    }
                }
            }

            fusedLocationClient?.requestLocationUpdates(
                locationRequest,
                locationCallback!!,
                Looper.getMainLooper()
            )

            Log.d(TAG, "GPS tracking started")
        } catch (e: Exception) {
            Log.w(TAG, "GPS tracking failed: ${e.message}")
        }
    }

    private fun stopGpsTracking() {
        locationCallback?.let {
            fusedLocationClient?.removeLocationUpdates(it)
        }
        locationCallback = null
        fusedLocationClient = null
    }

    // ── Telemetry Sampling ───────────────────────────────────────────

    private fun startSampling(tripId: String) {
        recordingJob?.cancel()
        recordingJob = scope.launch {
            val sampleBuffer = mutableListOf<TelemetrySampleEntity>()
            var lastSampleTimeMs = System.currentTimeMillis()

            while (isActive) {
                val now = System.currentTimeMillis()
                val dtSec = (now - lastSampleTimeMs) / 1000.0
                lastSampleTimeMs = now
                val telemetry = elm327Service.telemetryState.value
                val derived = derivedMetricsEngine.derivedMetrics.value

                // Build sample
                val sample = TelemetrySampleEntity(
                    tripId = tripId,
                    timestampMs = now,
                    latitude = lastLat,
                    longitude = lastLon,
                    speedKmh = telemetry.speedKmh?.toInt() ?: 0,
                    rpm = telemetry.rpm?.toInt() ?: 0,
                    coolantTempC = telemetry.coolantTempC?.toInt() ?: 0,
                    throttlePct = telemetry.throttlePct?.toFloat() ?: 0f,
                    engineLoadPct = telemetry.engineLoadPct?.toFloat() ?: 0f,
                    instantFuelRateKmL = derived.instantKmL?.toFloat(),
                    leanAngleDeg = sensorFusionManager.sensorData.value.leanAngleDeg
                )

                sampleBuffer.add(sample)

                // Track max lean angle
                val currentLean = abs(sensorFusionManager.sensorData.value.leanAngleDeg)
                maxLeanAngle = max(maxLeanAngle, currentLean)

                // Update running totals
                val speed = telemetry.speedKmh ?: 0.0
                if (telemetry.speedKmh != null && dtSec > 0.0 && dtSec < 5.0) {
                    totalDistanceKm += (speed / 3600.0) * dtSec
                }
                maxSpeedKmh = max(maxSpeedKmh, speed)
                sumSpeed += speed
                speedSamples++
                totalFuelL = derived.tripTotalFuelL

                // Update state
                _tripState.value = TripState.Recording(
                    tripId = tripId,
                    startTime = tripStartTime,
                    elapsedMs = now - tripStartTime,
                    distanceKm = totalDistanceKm,
                    currentFuelL = totalFuelL
                )

                // Batch insert every 10 samples
                if (sampleBuffer.size >= BATCH_SIZE) {
                    telemetryDao.insertBatch(sampleBuffer.toList())
                    sampleBuffer.clear()
                }

                delay(1000) // 1 Hz sampling
            }

            // Flush remaining samples
            if (sampleBuffer.isNotEmpty()) {
                telemetryDao.insertBatch(sampleBuffer.toList())
            }
        }
    }

    // ── Auto-Stop Detection ──────────────────────────────────────────

    private fun startAutoStopDetection() {
        autoStopJob?.cancel()
        autoStopJob = scope.launch {
            var engineOffStartMs: Long? = null

            while (isActive && _tripState.value is TripState.Recording) {
                val rpm = elm327Service.telemetryState.value.rpm ?: 0.0

                if (rpm < 50.0) {
                    if (engineOffStartMs == null) {
                        engineOffStartMs = System.currentTimeMillis()
                    }

                    val offDuration = System.currentTimeMillis() - engineOffStartMs

                    // Prompt at 1 minute
                    if (offDuration >= AUTO_STOP_PROMPT_MS) {
                        _autoStopPrompt.tryEmit(AutoStopPrompt(
                            durationSeconds = (offDuration / 1000).toInt()
                        ))
                    }

                    // Force stop at 3 minutes
                    if (offDuration >= AUTO_STOP_FORCE_MS) {
                        Log.i(TAG, "Auto-stopping trip: engine off for ${offDuration / 1000}s")
                        stopTrip()
                        return@launch
                    }
                } else {
                    engineOffStartMs = null
                }

                delay(5000) // Check every 5 seconds
            }
        }
    }

    // ── Haversine ────────────────────────────────────────────────────

    private fun haversineKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6371.0 // Earth radius in km
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2) * sin(dLat / 2) +
                cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
                sin(dLon / 2) * sin(dLon / 2)
        val c = 2 * asin(sqrt(a))
        return r * c
    }
}

// ── State Types ──────────────────────────────────────────────────────

sealed interface TripState {
    data object Idle : TripState

    data class Recording(
        val tripId: String,
        val startTime: Long,
        val elapsedMs: Long,
        val distanceKm: Double,
        val currentFuelL: Double
    ) : TripState

    data class Ended(val tripId: String) : TripState
}

data class AutoStopPrompt(val durationSeconds: Int)
