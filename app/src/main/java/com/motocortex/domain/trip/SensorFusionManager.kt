package com.motocortex.domain.trip

import android.content.Context
import android.content.SharedPreferences
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.util.Log
import androidx.compose.runtime.Immutable
import androidx.core.content.edit
import com.motocortex.BuildConfig
import com.motocortex.data.preferences.CockpitPreferences
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.SocketTimeoutException
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Fuses TYPE_ROTATION_VECTOR and TYPE_LINEAR_ACCELERATION to produce:
 * - Calibrated motorcycle **lean angle** (gimbal-free chassis projection)
 * - Calibrated **longitudinal G** & **lateral G** projected cleanly onto the
 *   motorcycle road-plane forward/right axes (invariant to compass heading & pitch)
 * - Persisted daily peak lean angles & G-forces keyed by local date (`YYYY-MM-DD`)
 */
@Singleton
class SensorFusionManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val cockpitPreferences: CockpitPreferences
) : SensorEventListener {

    companion object {
        private const val TAG = "SensorFusion"
        private const val PREFS_NAME = "sensor_calibration"
        private const val KEY_ROLL_OFFSET = "roll_offset_deg"
        private const val KEY_PITCH_OFFSET = "pitch_offset_deg"
        private const val KEY_IS_CALIBRATED = "is_calibrated"
        private const val KEY_UP_X = "cal_up_x"
        private const val KEY_UP_Y = "cal_up_y"
        private const val KEY_UP_Z = "cal_up_z"
        private const val KEY_FWD_X = "cal_fwd_x"
        private const val KEY_FWD_Y = "cal_fwd_y"
        private const val KEY_FWD_Z = "cal_fwd_z"
        private const val CALIBRATION_DURATION_MS = 3000L
        private const val LEAN_ALPHA = 0.35f
        private const val G_ALPHA = 0.25f
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val sensorManager: SensorManager? =
        context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager

    private val dailyLeanTracker = DailyLeanTracker(SharedPrefsDailyPeakStorage(prefs))

    @Volatile
    private var isDemoMode = false

    // ── Observable state ─────────────────────────────────────────────

    private val _sensorData = MutableStateFlow(SensorData())
    val sensorData: StateFlow<SensorData> = _sensorData.asStateFlow()

    private val _dailyPeaks = MutableStateFlow(dailyLeanTracker.snapshot())
    val dailyPeaks: StateFlow<DailyPeaks> = _dailyPeaks.asStateFlow()

    private val _calibrationState = MutableStateFlow<CalibrationState>(CalibrationState.Idle)
    val calibrationState: StateFlow<CalibrationState> = _calibrationState.asStateFlow()

    private val _isCalibrated = MutableStateFlow(prefs.getBoolean(KEY_IS_CALIBRATED, false))
    val isCalibrated: StateFlow<Boolean> = _isCalibrated.asStateFlow()

    private val _externalImuStatus = MutableStateFlow(ExternalImuStatus())
    val externalImuStatus: StateFlow<ExternalImuStatus> = _externalImuStatus.asStateFlow()

    private var udpListenerJob: Job? = null
    @Volatile
    private var activeUdpSocket: DatagramSocket? = null
    @Volatile
    private var lastExternalPacketMs: Long = 0L
    @Volatile
    private var externalImuEnabledFlag: Boolean = false

    init {
        scope.launch {
            cockpitPreferences.config
                .map { it.externalImuEnabled to it.externalImuPort }
                .distinctUntilChanged()
                .collect { (enabled, port) ->
                    externalImuEnabledFlag = enabled
                    if (enabled) {
                        startUdpBridge(port)
                    } else {
                        stopUdpBridge(port)
                    }
                }
        }
    }

    // ── Internal sensor state ────────────────────────────────────────

    private val rotationMatrix = FloatArray(9)
    private val orientationAngles = FloatArray(3)
    private var linearAccel = FloatArray(3)

    private var rollOffsetDeg: Float = prefs.getFloat(KEY_ROLL_OFFSET, 0f)
    private var pitchOffsetDeg: Float = prefs.getFloat(KEY_PITCH_OFFSET, 0f)

    // Calibrated motorcycle chassis axes expressed in device frame: Up, Forward, Right
    private var calUpAxis: FloatArray = floatArrayOf(
        prefs.getFloat(KEY_UP_X, 0f),
        prefs.getFloat(KEY_UP_Y, 1f),
        prefs.getFloat(KEY_UP_Z, 0f)
    ).let { normalizeOrDefault(it, floatArrayOf(0f, 1f, 0f)) }

    private var calForwardAxis: FloatArray = floatArrayOf(
        prefs.getFloat(KEY_FWD_X, 0f),
        prefs.getFloat(KEY_FWD_Y, 0f),
        prefs.getFloat(KEY_FWD_Z, -1f)
    ).let { normalizeOrDefault(it, floatArrayOf(0f, 0f, -1f)) }

    private var calRightAxis: FloatArray = computeRightAxis(calForwardAxis, calUpAxis)

    private var smoothedLeanDeg: Float = 0f
    private var smoothedLongG: Float = 0f
    private var smoothedLatG: Float = 0f

    // Calibration accumulators
    private var isCalibrating = false
    private val calibrationRolls = mutableListOf<Float>()
    private val calibrationPitches = mutableListOf<Float>()
    private val calibrationUpVectors = mutableListOf<FloatArray>()

    private val _rawAccel = MutableStateFlow(FloatArray(3))
    val rawAccel: StateFlow<FloatArray> = _rawAccel.asStateFlow()

    // ── Lifecycle ────────────────────────────────────────────────────

    private var isRegistered = false

    fun startListening() {
        if (isRegistered) return

        val rotationSensor = sensorManager?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        val accelSensor = sensorManager?.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION)

        if (rotationSensor != null) {
            sensorManager?.registerListener(
                this, rotationSensor, SensorManager.SENSOR_DELAY_GAME
            )
        }
        if (accelSensor != null) {
            sensorManager?.registerListener(
                this, accelSensor, SensorManager.SENSOR_DELAY_GAME
            )
        }

        isRegistered = true
        Log.d(TAG, "Sensor listening started")
    }

    fun stopListening() {
        if (!isRegistered) return
        sensorManager?.unregisterListener(this)
        isRegistered = false
        Log.d(TAG, "Sensor listening stopped")
    }

    fun resetDailyPeaks() {
        _dailyPeaks.value = dailyLeanTracker.reset()
    }

    /** Reloads mount IMU calibration vectors/offsets and daily lean peaks after backup restore. */
    fun reloadFromPrefs() {
        rollOffsetDeg = prefs.getFloat(KEY_ROLL_OFFSET, 0f)
        pitchOffsetDeg = prefs.getFloat(KEY_PITCH_OFFSET, 0f)
        calUpAxis = floatArrayOf(
            prefs.getFloat(KEY_UP_X, 0f),
            prefs.getFloat(KEY_UP_Y, 1f),
            prefs.getFloat(KEY_UP_Z, 0f)
        ).let { normalizeOrDefault(it, floatArrayOf(0f, 1f, 0f)) }
        calForwardAxis = floatArrayOf(
            prefs.getFloat(KEY_FWD_X, 0f),
            prefs.getFloat(KEY_FWD_Y, 0f),
            prefs.getFloat(KEY_FWD_Z, -1f)
        ).let { normalizeOrDefault(it, floatArrayOf(0f, 0f, -1f)) }
        calRightAxis = computeRightAxis(calForwardAxis, calUpAxis)
        _isCalibrated.value = prefs.getBoolean(KEY_IS_CALIBRATED, false)
        _dailyPeaks.value = dailyLeanTracker.snapshot()
    }

    private var demoPulseJob: Job? = null

    /**
     * Debug-only helper injecting synthetic lean angle, braking/lateral G-force, and daily peaks.
     */
    fun injectDebugDemoSensorData(animatePulse: Boolean = false) {
        if (!BuildConfig.DEBUG) return
        isDemoMode = true
        demoPulseJob?.cancel()
        _sensorData.value = SensorData(
            leanAngleDeg = 18.5f,
            brakingGForce = 0.25f,
            longitudinalG = -0.25f,
            lateralG = 0.34f
        )
        _dailyPeaks.value = DailyPeaks(
            dateKey = dailyLeanTracker.snapshot().dateKey,
            maxLeftLeanDeg = 31.4f,
            maxRightLeanDeg = 28.9f,
            peakBrakingG = 0.62f,
            peakLateralG = 0.58f
        )
        _rawAccel.value = floatArrayOf(0.42f, -2.45f, 9.81f)

        if (animatePulse) {
            demoPulseJob = scope.launch {
                var phase = 0.0
                while (isActive) {
                    phase += 0.12
                    val lean = (kotlin.math.sin(phase) * 24.0).toFloat()
                    val longG = (kotlin.math.cos(phase * 0.7) * 0.35).toFloat()
                    _sensorData.value = SensorData(
                        leanAngleDeg = lean,
                        brakingGForce = -longG,
                        longitudinalG = longG,
                        lateralG = (lean / 40f).coerceIn(-0.9f, 0.9f)
                    )
                    delay(16L)
                }
            }
        }
    }

    // ── Calibration ──────────────────────────────────────────────────

    fun calibrateMount() {
        if (isCalibrating) return

        _calibrationState.value = CalibrationState.Recording
        isCalibrating = true
        calibrationRolls.clear()
        calibrationPitches.clear()
        calibrationUpVectors.clear()

        startListening()

        scope.launch {
            delay(CALIBRATION_DURATION_MS)

            if (calibrationRolls.size >= 10 && calibrationUpVectors.size >= 10) {
                rollOffsetDeg = calibrationRolls.average().toFloat()
                pitchOffsetDeg = calibrationPitches.average().toFloat()

                val avgUp = floatArrayOf(
                    calibrationUpVectors.map { it[0].toDouble() }.average().toFloat(),
                    calibrationUpVectors.map { it[1].toDouble() }.average().toFloat(),
                    calibrationUpVectors.map { it[2].toDouble() }.average().toFloat()
                )
                calUpAxis = normalizeOrDefault(avgUp, floatArrayOf(0f, 1f, 0f))
                calForwardAxis = deriveForwardFromUp(calUpAxis)
                calRightAxis = computeRightAxis(calForwardAxis, calUpAxis)

                prefs.edit {
                    putFloat(KEY_ROLL_OFFSET, rollOffsetDeg)
                    putFloat(KEY_PITCH_OFFSET, pitchOffsetDeg)
                    putFloat(KEY_UP_X, calUpAxis[0])
                    putFloat(KEY_UP_Y, calUpAxis[1])
                    putFloat(KEY_UP_Z, calUpAxis[2])
                    putFloat(KEY_FWD_X, calForwardAxis[0])
                    putFloat(KEY_FWD_Y, calForwardAxis[1])
                    putFloat(KEY_FWD_Z, calForwardAxis[2])
                    putBoolean(KEY_IS_CALIBRATED, true)
                }

                _isCalibrated.value = true
                _calibrationState.value = CalibrationState.Complete(
                    rollOffset = rollOffsetDeg,
                    pitchOffset = pitchOffsetDeg
                )

                Log.i(TAG, "Mount calibrated: up=${calUpAxis.contentToString()}, fwd=${calForwardAxis.contentToString()}")
            } else {
                _calibrationState.value = CalibrationState.Error("Not enough sensor samples")
                Log.w(TAG, "Calibration failed: only ${calibrationRolls.size} samples")
            }

            isCalibrating = false
        }
    }

    // ── SensorEventListener ──────────────────────────────────────────

    override fun onSensorChanged(event: SensorEvent) {
        if (isDemoMode) return
        when (event.sensor.type) {
            Sensor.TYPE_ROTATION_VECTOR -> processRotation(event)
            Sensor.TYPE_LINEAR_ACCELERATION -> processAcceleration(event)
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private fun processRotation(event: SensorEvent) {
        if (externalImuEnabledFlag &&
            (System.currentTimeMillis() - lastExternalPacketMs) < ExternalImuPacketParser.FRESHNESS_TIMEOUT_MS
        ) {
            return // Remote camellia IMU stream is active and fresh (<500ms)
        }

        SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values)
        SensorManager.getOrientation(rotationMatrix, orientationAngles)

        val rawRollDeg = Math.toDegrees(orientationAngles[2].toDouble()).toFloat()
        val rawPitchDeg = Math.toDegrees(orientationAngles[1].toDouble()).toFloat()
        // Row 2 of rotationMatrix is World Up expressed in device frame
        val liveUpInDevice = floatArrayOf(rotationMatrix[6], rotationMatrix[7], rotationMatrix[8])

        if (isCalibrating) {
            calibrationRolls.add(rawRollDeg)
            calibrationPitches.add(rawPitchDeg)
            calibrationUpVectors.add(liveUpInDevice)
        }

        // 1. Gimbal-free lean angle in calibrated chassis frame
        val rawCalibratedLean = ChassisImuProjection.computeLeanDeg(liveUpInDevice, calRightAxis, calUpAxis)
        smoothedLeanDeg = LEAN_ALPHA * rawCalibratedLean + (1f - LEAN_ALPHA) * smoothedLeanDeg

        // 2. Transform chassis forward vector into current World frame to get heading-true road axes
        val (longG, latG) = ChassisImuProjection.projectRoadG(
            rotationMatrix = rotationMatrix,
            linearAccel = linearAccel,
            calForwardAxis = calForwardAxis
        )

        smoothedLongG = G_ALPHA * longG + (1f - G_ALPHA) * smoothedLongG
        smoothedLatG = G_ALPHA * latG + (1f - G_ALPHA) * smoothedLatG
        val brakingG = -smoothedLongG

        _sensorData.value = SensorData(
            leanAngleDeg = smoothedLeanDeg,
            brakingGForce = brakingG,
            longitudinalG = smoothedLongG,
            lateralG = smoothedLatG
        )

        if (!isCalibrating) {
            _dailyPeaks.value = dailyLeanTracker.recordSample(
                leanAngleDeg = smoothedLeanDeg,
                brakingG = max(0f, brakingG),
                lateralG = smoothedLatG
            )
        }
    }

    private fun processAcceleration(event: SensorEvent) {
        linearAccel = event.values.copyOf()
        _rawAccel.value = event.values.copyOf()
    }

    private fun startUdpBridge(port: Int) {
        activeUdpSocket?.close()
        activeUdpSocket = null
        udpListenerJob?.cancel()
        _externalImuStatus.value = ExternalImuStatus(enabled = true, active = false, port = port)
        udpListenerJob = scope.launch(Dispatchers.IO) {
            var socket: DatagramSocket? = null
            var pktCount = 0L
            try {
                socket = DatagramSocket(port).apply {
                    reuseAddress = true
                    soTimeout = 250
                }
                activeUdpSocket = socket
                val buffer = ByteArray(512)
                Log.i(TAG, "camellia UDP IMU bridge listening on port $port")

                while (isActive) {
                    val packet = DatagramPacket(buffer, buffer.size)
                    try {
                        socket.receive(packet)
                        val nowMs = System.currentTimeMillis()
                        val sample = ExternalImuPacketParser.parse(packet.data, packet.length, nowMs)
                        if (sample != null) {
                            lastExternalPacketMs = nowMs
                            pktCount++
                            val brakingG = -sample.longG
                            _sensorData.value = SensorData(
                                leanAngleDeg = sample.rollDeg,
                                brakingGForce = brakingG,
                                longitudinalG = sample.longG,
                                lateralG = sample.latG
                            )
                            _dailyPeaks.value = dailyLeanTracker.recordSample(
                                leanAngleDeg = sample.rollDeg,
                                brakingG = max(0f, brakingG),
                                lateralG = sample.latG
                            )
                            _externalImuStatus.value = ExternalImuStatus(
                                enabled = true,
                                active = true,
                                packetCount = pktCount,
                                lastPacketAtMs = nowMs,
                                port = port
                            )
                        }
                    } catch (_: SocketTimeoutException) {
                        val ageMs = System.currentTimeMillis() - lastExternalPacketMs
                        if (_externalImuStatus.value.active && ageMs >= ExternalImuPacketParser.FRESHNESS_TIMEOUT_MS) {
                            _externalImuStatus.value = _externalImuStatus.value.copy(active = false)
                        }
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "UDP IMU listener stopped on port $port: ${e.message}")
            } finally {
                if (activeUdpSocket === socket) {
                    activeUdpSocket = null
                }
                try {
                    socket?.close()
                } catch (_: Exception) { }
            }
        }
    }

    private fun stopUdpBridge(port: Int) {
        activeUdpSocket?.close()
        activeUdpSocket = null
        udpListenerJob?.cancel()
        udpListenerJob = null
        lastExternalPacketMs = 0L
        _externalImuStatus.value = ExternalImuStatus(enabled = false, active = false, port = port)
    }

    // ── Vector Geometry Helpers ──────────────────────────────────────

    private fun deriveForwardFromUp(up: FloatArray): FloatArray =
        ChassisImuProjection.deriveForwardFromUp(up)

    private fun computeRightAxis(forward: FloatArray, up: FloatArray): FloatArray =
        ChassisImuProjection.computeRightAxis(forward, up)

    private fun normalizeOrDefault(v: FloatArray, fallback: FloatArray): FloatArray =
        ChassisImuProjection.normalizeOrDefault(v, fallback)
}

/**
 * Pure Kotlin chassis projection math for calibrated motorcycle mount geometry.
 */
internal object ChassisImuProjection {
    private const val GRAVITY_MPS2 = 9.80665f

    fun computeLeanDeg(
        liveUpInDevice: FloatArray,
        calRightAxis: FloatArray,
        calUpAxis: FloatArray
    ): Float {
        val upOnRight = dot(liveUpInDevice, calRightAxis)
        val upOnUp = dot(liveUpInDevice, calUpAxis)
        return Math.toDegrees(atan2(-upOnRight.toDouble(), upOnUp.toDouble())).toFloat()
    }

    fun projectRoadG(
        rotationMatrix: FloatArray,
        linearAccel: FloatArray,
        calForwardAxis: FloatArray
    ): Pair<Float, Float> {
        val fwdWorldX = rotationMatrix[0] * calForwardAxis[0] +
            rotationMatrix[1] * calForwardAxis[1] +
            rotationMatrix[2] * calForwardAxis[2]
        val fwdWorldY = rotationMatrix[3] * calForwardAxis[0] +
            rotationMatrix[4] * calForwardAxis[1] +
            rotationMatrix[5] * calForwardAxis[2]

        val horizLen = sqrt(fwdWorldX * fwdWorldX + fwdWorldY * fwdWorldY)
        if (horizLen <= 0.1f) return 0f to 0f

        val roadFwdX = fwdWorldX / horizLen
        val roadFwdY = fwdWorldY / horizLen
        val roadRightX = roadFwdY
        val roadRightY = -roadFwdX

        val accelWorldX = rotationMatrix[0] * linearAccel[0] +
            rotationMatrix[1] * linearAccel[1] +
            rotationMatrix[2] * linearAccel[2]
        val accelWorldY = rotationMatrix[3] * linearAccel[0] +
            rotationMatrix[4] * linearAccel[1] +
            rotationMatrix[5] * linearAccel[2]

        val longProjG = (accelWorldX * roadFwdX + accelWorldY * roadFwdY) / GRAVITY_MPS2
        val latProjG = (accelWorldX * roadRightX + accelWorldY * roadRightY) / GRAVITY_MPS2
        return longProjG to latProjG
    }

    fun deriveForwardFromUp(up: FloatArray): FloatArray {
        val cue = if (abs(up[2]) < 0.85f) floatArrayOf(0f, 0f, -1f) else floatArrayOf(0f, 1f, 0f)
        val dotVal = dot(cue, up)
        val proj = floatArrayOf(
            cue[0] - dotVal * up[0],
            cue[1] - dotVal * up[1],
            cue[2] - dotVal * up[2]
        )
        return normalizeOrDefault(proj, floatArrayOf(0f, 0f, -1f))
    }

    fun computeRightAxis(forward: FloatArray, up: FloatArray): FloatArray {
        val cross = floatArrayOf(
            forward[1] * up[2] - forward[2] * up[1],
            forward[2] * up[0] - forward[0] * up[2],
            forward[0] * up[1] - forward[1] * up[0]
        )
        return normalizeOrDefault(cross, floatArrayOf(1f, 0f, 0f))
    }

    fun normalizeOrDefault(v: FloatArray, fallback: FloatArray): FloatArray {
        val len = sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2])
        return if (len > 1e-4f) floatArrayOf(v[0] / len, v[1] / len, v[2] / len) else fallback
    }

    fun dot(a: FloatArray, b: FloatArray): Float =
        a[0] * b[0] + a[1] * b[1] + a[2] * b[2]
}

@Immutable
data class SensorData(
    val leanAngleDeg: Float = 0f,
    /** Positive = braking deceleration, negative = forward acceleration. */
    val brakingGForce: Float = 0f,
    /** Positive = forward acceleration, negative = braking deceleration. */
    val longitudinalG: Float = 0f,
    /** Positive = rightward centripetal G, negative = leftward centripetal G. */
    val lateralG: Float = 0f
)

@Immutable
sealed interface CalibrationState {
    data object Idle : CalibrationState
    data object Recording : CalibrationState
    data class Complete(val rollOffset: Float, val pitchOffset: Float) : CalibrationState
    data class Error(val message: String) : CalibrationState
}
