package com.motocortex.domain.trip

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Looper
import android.util.Log
import androidx.core.content.ContextCompat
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
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Manages the trip recording lifecycle: start, 1 Hz Room batch sampling,
 * GPS location tracking, peak metrics accumulation, and race-free finalization.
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
    private val riderScoreCalculator: RiderScoreCalculator,
    private val locationResolver: LocationResolver
) {
    companion object {
        private const val TAG = "TripManager"
        private const val BATCH_SIZE = 10
        private const val AUTO_STOP_PROMPT_MS = 60_000L
        private const val AUTO_STOP_FORCE_MS = 180_000L
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val _tripState = MutableStateFlow<TripState>(TripState.Idle)
    val tripState: StateFlow<TripState> = _tripState.asStateFlow()

    private val _autoStopPrompt = MutableSharedFlow<AutoStopPrompt>(replay = 0, extraBufferCapacity = 1)
    val autoStopPrompt: SharedFlow<AutoStopPrompt> = _autoStopPrompt.asSharedFlow()

    private var recordingJob: Job? = null
    private var initialTripInsertJob: Job? = null
    private var autoStopJob: Job? = null
    private var idleResetJob: Job? = null
    private var locationCallback: LocationCallback? = null
    private var fusedLocationClient: FusedLocationProviderClient? = null
    private var locationManager: LocationManager? = null
    private var nativeLocationListener: LocationListener? = null
    private var lastGpsFixMs: Long = 0L

    @Volatile
    private var isStopping = false

    // Accumulators
    private var currentTripId: String? = null
    private var activeBikeProfileId: String = "default"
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
    private var peakPowerKw = 0f
    private var peakTorqueNm = 0f
    private var maxBrakingG = 0f
    private var maxLateralG = 0f

    @SuppressLint("MissingPermission")
    fun startTrip() {
        if (_tripState.value is TripState.Recording || isStopping) return

        idleResetJob?.cancel()
        idleResetJob = null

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
        lastGpsFixMs = 0L
        maxLeanAngle = 0f
        peakPowerKw = 0f
        peakTorqueNm = 0f
        maxBrakingG = 0f
        maxLateralG = 0f

        derivedMetricsEngine.resetForNewTrip()

        initialTripInsertJob = scope.launch {
            val profileId = bikeProfileDao.getActiveOnce()?.profileId ?: "default"
            activeBikeProfileId = profileId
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

        TripRecordingService.start(context)
        startGpsTracking()
        sensorFusionManager.startListening()
        startSampling(tripId)
        startAutoStopDetection()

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
     * Stops the current trip, flushes buffered telemetry cleanly inside [NonCancellable],
     * updates the Room summary and active bike odometer, and ONLY then emits [TripState.Ended].
     */
    fun stopTrip() {
        val tripId = currentTripId ?: return
        if (isStopping) return
        isStopping = true

        val activeRecordingJob = recordingJob
        recordingJob = null
        autoStopJob?.cancel()
        autoStopJob = null

        scope.launch {
            try {
                activeRecordingJob?.cancelAndJoin()
                stopGpsTracking()
                sensorFusionManager.stopListening()

                val endTime = System.currentTimeMillis()
                val avgSpeed = if (speedSamples > 0) sumSpeed / speedSamples else 0.0
                val avgMileage = if (totalFuelL > 0.01) totalDistanceKm / totalFuelL else 0.0

                val samples = telemetryDao.getByTripIdOnce(tripId)
                val profile = bikeProfileDao.getByIdOnce(activeBikeProfileId)
                    ?: bikeProfileDao.getActiveOnce()

                val riderScore = riderScoreCalculator.calculateScore(
                    samples = samples,
                    tripAverageKmL = avgMileage,
                    baselineKmL = profile?.baselineMileageKmL ?: 40.0,
                    shiftRpm = profile?.shiftRpm ?: 6500,
                    redlineRpm = profile?.redlineRpm ?: 8500,
                    warmUpTempC = profile?.warmUpTempC ?: 65.0
                )

                val firstGps = samples.firstOrNull { it.latitude != null && it.longitude != null }
                val lastGps = samples.lastOrNull { it.latitude != null && it.longitude != null }
                val startName = locationResolver.resolvePlaceName(firstGps?.latitude, firstGps?.longitude)
                val endName = locationResolver.resolvePlaceName(lastGps?.latitude, lastGps?.longitude)

                val existing = tripDao.getById(tripId)
                val finalizedSummary = (existing ?: TripSummaryEntity(
                    tripId = tripId,
                    bikeProfileId = activeBikeProfileId,
                    startTimestamp = tripStartTime,
                    endTimestamp = endTime,
                    totalDistanceKm = totalDistanceKm,
                    averageSpeedKmh = avgSpeed,
                    maxSpeedKmh = maxSpeedKmh,
                    totalFuelConsumedL = totalFuelL,
                    averageMileageKmL = avgMileage
                )).copy(
                    endTimestamp = endTime,
                    totalDistanceKm = totalDistanceKm,
                    averageSpeedKmh = avgSpeed,
                    maxSpeedKmh = maxSpeedKmh,
                    totalFuelConsumedL = totalFuelL,
                    averageMileageKmL = avgMileage,
                    maxLeanAngleDeg = max(maxLeanAngle, riderScore.maxLeanAngle),
                    peakPowerKw = peakPowerKw,
                    peakTorqueNm = peakTorqueNm,
                    maxBrakingG = maxBrakingG,
                    maxLateralG = maxLateralG,
                    startLocationName = startName ?: existing?.startLocationName,
                    endLocationName = endName ?: existing?.endLocationName,
                    riderAggressionScore = riderScore.score,
                    riderScoreBreakdownJson = riderScore.breakdown.toJson()
                )
                if (existing != null) {
                    tripDao.update(finalizedSummary)
                } else {
                    tripDao.insert(finalizedSummary)
                }
                val gpsCount = samples.count { it.latitude != null && it.longitude != null }

                // Sync burned fuel & odometer back onto active profile
                if (profile != null) {
                    val currentFuel = derivedMetricsEngine.derivedMetrics.value.remainingFuelL
                        ?: (profile.remainingFuelL - totalFuelL).coerceAtLeast(0.0)
                    bikeProfileDao.update(
                        profile.copy(
                            remainingFuelL = currentFuel,
                            currentOdometerKm = profile.currentOdometerKm + totalDistanceKm
                        )
                    )
                }

                Log.i(
                    TAG,
                    "Trip ended: $tripId — ${String.format(Locale.US, "%.1f", totalDistanceKm)} km, " +
                        "${String.format(Locale.US, "%.1f", avgSpeed)} km/h avg, " +
                        "${String.format(Locale.US, "%.2f", totalFuelL)} L fuel " +
                        "(${samples.size} samples, $gpsCount GPS points)"
                )

                _tripState.value = TripState.Ended(tripId)
            } finally {
                TripRecordingService.stop(context)
                currentTripId = null
                isStopping = false

                idleResetJob?.cancel()
                idleResetJob = scope.launch {
                    delay(500)
                    if (_tripState.value is TripState.Ended) {
                        _tripState.value = TripState.Idle
                    }
                }
            }
        }
    }

    fun keepRecording() {
        autoStopJob?.cancel()
        startAutoStopDetection()
    }

    @SuppressLint("MissingPermission")
    private fun startGpsTracking() {
        val hasFine = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val hasCoarse = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasFine && !hasCoarse) {
            Log.w(TAG, "Location permission missing; skipping GPS tracking")
            return
        }

        // Seed immediate recent fix before continuous callbacks warm up
        val mgr = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        locationManager = mgr
        if (mgr != null) {
            listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER).forEach { provider ->
                try {
                    if (mgr.isProviderEnabled(provider)) {
                        mgr.getLastKnownLocation(provider)?.let { cached ->
                            if (System.currentTimeMillis() - cached.time <= 120_000L) {
                                handleIncomingLocation(cached, isSeed = true)
                            }
                        }
                    }
                } catch (_: Exception) {
                }
            }
        }

        try {
            val client = LocationServices.getFusedLocationProviderClient(context)
            fusedLocationClient = client

            client.lastLocation.addOnSuccessListener { cached ->
                if (cached != null && System.currentTimeMillis() - cached.time <= 120_000L) {
                    handleIncomingLocation(cached, isSeed = true)
                }
            }

            val locationRequest = LocationRequest.Builder(
                Priority.PRIORITY_HIGH_ACCURACY, 1000L
            )
                .setMinUpdateIntervalMillis(1000L)
                .setMinUpdateDistanceMeters(0f)
                .setWaitForAccurateLocation(false)
                .build()

            val callback = object : LocationCallback() {
                override fun onLocationResult(result: LocationResult) {
                    result.lastLocation?.let { handleIncomingLocation(it, isSeed = false) }
                }
            }
            locationCallback = callback
            client.requestLocationUpdates(locationRequest, callback, Looper.getMainLooper())
            Log.d(TAG, "Fused GPS tracking started")
        } catch (e: Exception) {
            Log.w(TAG, "Fused GPS tracking failed: ${e.message}")
        }

        // Hardware GNSS LocationManager fallback guarantees fixes even if Play Services stalls
        if (mgr != null && hasFine) {
            try {
                if (mgr.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                    val listener = object : LocationListener {
                        override fun onLocationChanged(location: Location) {
                            handleIncomingLocation(location, isSeed = false)
                        }

                        @Deprecated("Deprecated in Android API 29")
                        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {
                        }
                    }
                    nativeLocationListener = listener
                    mgr.requestLocationUpdates(
                        LocationManager.GPS_PROVIDER,
                        1000L,
                        0f,
                        listener,
                        Looper.getMainLooper()
                    )
                    Log.d(TAG, "Native GNSS LocationManager listener started")
                }
            } catch (e: Exception) {
                Log.w(TAG, "Native GNSS listener failed: ${e.message}")
            }
        }
    }

    @Synchronized
    private fun handleIncomingLocation(location: Location, isSeed: Boolean) {
        if (location.latitude == 0.0 && location.longitude == 0.0) return
        val nowMs = System.currentTimeMillis()
        if (isSeed && lastLat != null) return
        if (lastGpsFixMs > 0L && nowMs - lastGpsFixMs < 15_000L && location.hasAccuracy() && location.accuracy > 150f) {
            return
        }

        val prevLat = lastLat
        val prevLon = lastLon
        if (!isSeed && prevLat != null && prevLon != null) {
            val distKm = haversineKm(prevLat, prevLon, location.latitude, location.longitude)
            if (elm327Service.telemetryState.value.speedKmh == null && distKm > 0.002) {
                totalDistanceKm += distKm
            }
        }

        lastLat = location.latitude
        lastLon = location.longitude
        lastLocation = location
        lastGpsFixMs = nowMs
    }

    private fun stopGpsTracking() {
        locationCallback?.let {
            fusedLocationClient?.removeLocationUpdates(it)
        }
        locationCallback = null
        fusedLocationClient = null
        nativeLocationListener?.let { listener ->
            try {
                locationManager?.removeUpdates(listener)
            } catch (_: Exception) {
            }
        }
        nativeLocationListener = null
        locationManager = null
    }

    private fun startSampling(tripId: String) {
        recordingJob?.cancel()
        recordingJob = scope.launch {
            initialTripInsertJob?.join()
            val sampleBuffer = mutableListOf<TelemetrySampleEntity>()
            var lastSampleTimeMs = System.currentTimeMillis()

            try {
                while (isActive) {
                    val now = System.currentTimeMillis()
                    val dtSec = (now - lastSampleTimeMs) / 1000.0
                    lastSampleTimeMs = now
                    val telemetry = elm327Service.telemetryState.value
                    val derived = derivedMetricsEngine.derivedMetrics.value
                    val sensors = sensorFusionManager.sensorData.value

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
                        leanAngleDeg = sensors.leanAngleDeg
                    )

                    sampleBuffer.add(sample)

                    maxLeanAngle = max(maxLeanAngle, abs(sensors.leanAngleDeg))
                    peakPowerKw = max(peakPowerKw, derived.powerKw.toFloat())
                    peakTorqueNm = max(peakTorqueNm, derived.torqueNm.toFloat())
                    maxBrakingG = max(maxBrakingG, max(0f, sensors.brakingGForce))
                    maxLateralG = max(maxLateralG, abs(sensors.lateralG))

                    val speed = telemetry.speedKmh ?: 0.0
                    if (telemetry.speedKmh != null && dtSec > 0.0 && dtSec < 5.0) {
                        totalDistanceKm += (speed / 3600.0) * dtSec
                    }
                    maxSpeedKmh = max(maxSpeedKmh, speed)
                    sumSpeed += speed
                    speedSamples++
                    totalFuelL = derived.tripTotalFuelL

                    _tripState.value = TripState.Recording(
                        tripId = tripId,
                        startTime = tripStartTime,
                        elapsedMs = now - tripStartTime,
                        distanceKm = totalDistanceKm,
                        currentFuelL = totalFuelL
                    )

                    if (sampleBuffer.size >= BATCH_SIZE) {
                        telemetryDao.insertBatch(sampleBuffer.toList())
                        sampleBuffer.clear()
                    }

                    delay(1000)
                }
            } finally {
                withContext(NonCancellable) {
                    if (sampleBuffer.isNotEmpty()) {
                        telemetryDao.insertBatch(sampleBuffer.toList())
                        sampleBuffer.clear()
                    }
                }
            }
        }
    }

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

                    if (offDuration >= AUTO_STOP_PROMPT_MS) {
                        _autoStopPrompt.tryEmit(
                            AutoStopPrompt(durationSeconds = (offDuration / 1000).toInt())
                        )
                    }

                    if (offDuration >= AUTO_STOP_FORCE_MS) {
                        Log.i(TAG, "Auto-stopping trip: engine off for ${offDuration / 1000}s")
                        stopTrip()
                        return@launch
                    }
                } else {
                    engineOffStartMs = null
                }

                delay(5000)
            }
        }
    }

    private fun haversineKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6371.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2) * sin(dLat / 2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
            sin(dLon / 2) * sin(dLon / 2)
        val c = 2 * asin(sqrt(a))
        return r * c
    }
}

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
