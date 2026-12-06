package com.motocortex.domain.trip

import android.content.Context
import android.content.SharedPreferences
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.util.Log
import com.motocortex.BuildConfig
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.atan2
import kotlin.math.sqrt

/**
 * Fuses TYPE_ROTATION_VECTOR and TYPE_LINEAR_ACCELERATION to produce:
 * - **Lean angle** (roll) relative to a calibrated mount position
 * - **Braking G-force** (longitudinal deceleration along travel direction)
 *
 * The calibration offset is persisted in SharedPreferences so the
 * rider only needs to calibrate once per phone-mount orientation.
 */
@Singleton
class SensorFusionManager @Inject constructor(
    @ApplicationContext private val context: Context
) : SensorEventListener {

    companion object {
        private const val TAG = "SensorFusion"
        private const val PREFS_NAME = "sensor_calibration"
        private const val KEY_ROLL_OFFSET = "roll_offset_deg"
        private const val KEY_PITCH_OFFSET = "pitch_offset_deg"
        private const val KEY_IS_CALIBRATED = "is_calibrated"
        private const val CALIBRATION_DURATION_MS = 3000L
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val sensorManager: SensorManager? =
        context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager

    // ── Observable state ─────────────────────────────────────────────

    private val _sensorData = MutableStateFlow(SensorData())
    val sensorData: StateFlow<SensorData> = _sensorData.asStateFlow()

    private val _calibrationState = MutableStateFlow<CalibrationState>(CalibrationState.Idle)
    val calibrationState: StateFlow<CalibrationState> = _calibrationState.asStateFlow()

    private val _isCalibrated = MutableStateFlow(prefs.getBoolean(KEY_IS_CALIBRATED, false))
    val isCalibrated: StateFlow<Boolean> = _isCalibrated.asStateFlow()

    // ── Internal sensor state ────────────────────────────────────────

    private val rotationMatrix = FloatArray(9)
    private val orientationAngles = FloatArray(3)
    private var linearAccel = FloatArray(3) // x, y, z in device frame

    private var rollOffsetDeg: Float = prefs.getFloat(KEY_ROLL_OFFSET, 0f)
    private var pitchOffsetDeg: Float = prefs.getFloat(KEY_PITCH_OFFSET, 0f)

    // Calibration accumulators
    private var isCalibrating = false
    private val calibrationRolls = mutableListOf<Float>()
    private val calibrationPitches = mutableListOf<Float>()

    // Raw values for calibration screen display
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

    /**
     * Debug-only helper injecting synthetic lean angle and braking G-force for demo mode.
     */
    fun injectDebugDemoSensorData() {
        if (!BuildConfig.DEBUG) return
        _sensorData.value = SensorData(
            leanAngleDeg = 18.5f,
            brakingGForce = 0.25f
        )
        _rawAccel.value = floatArrayOf(0.42f, -2.45f, 9.81f)
    }

    // ── Calibration ──────────────────────────────────────────────────

    /**
     * Records the current orientation for 3 seconds, averages it,
     * and stores the result as the zero-reference offset.
     */
    fun calibrateMount() {
        if (isCalibrating) return

        _calibrationState.value = CalibrationState.Recording
        isCalibrating = true
        calibrationRolls.clear()
        calibrationPitches.clear()

        // Make sure sensors are running
        startListening()

        scope.launch {
            delay(CALIBRATION_DURATION_MS)

            if (calibrationRolls.size >= 10) {
                rollOffsetDeg = calibrationRolls.average().toFloat()
                pitchOffsetDeg = calibrationPitches.average().toFloat()

                prefs.edit()
                    .putFloat(KEY_ROLL_OFFSET, rollOffsetDeg)
                    .putFloat(KEY_PITCH_OFFSET, pitchOffsetDeg)
                    .putBoolean(KEY_IS_CALIBRATED, true)
                    .apply()

                _isCalibrated.value = true
                _calibrationState.value = CalibrationState.Complete(
                    rollOffset = rollOffsetDeg,
                    pitchOffset = pitchOffsetDeg
                )

                Log.i(TAG, "Calibration complete: roll=$rollOffsetDeg°, pitch=$pitchOffsetDeg°")
            } else {
                _calibrationState.value = CalibrationState.Error("Not enough sensor samples")
                Log.w(TAG, "Calibration failed: only ${calibrationRolls.size} samples")
            }

            isCalibrating = false
        }
    }

    // ── SensorEventListener ──────────────────────────────────────────

    override fun onSensorChanged(event: SensorEvent) {
        when (event.sensor.type) {
            Sensor.TYPE_ROTATION_VECTOR -> processRotation(event)
            Sensor.TYPE_LINEAR_ACCELERATION -> processAcceleration(event)
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {
        // No-op
    }

    private fun processRotation(event: SensorEvent) {
        SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values)
        SensorManager.getOrientation(rotationMatrix, orientationAngles)

        // orientationAngles: [0]=azimuth, [1]=pitch, [2]=roll (radians)
        val rawRollDeg = Math.toDegrees(orientationAngles[2].toDouble()).toFloat()
        val rawPitchDeg = Math.toDegrees(orientationAngles[1].toDouble()).toFloat()

        // Apply calibration offset
        val calibratedRoll = rawRollDeg - rollOffsetDeg

        // During calibration, accumulate raw values
        if (isCalibrating) {
            calibrationRolls.add(rawRollDeg)
            calibrationPitches.add(rawPitchDeg)
        }

        // Compute braking G-force (longitudinal component using rotation matrix)
        // Transform linear acceleration from device frame to world frame
        val worldAccelY = rotationMatrix[3] * linearAccel[0] +
                rotationMatrix[4] * linearAccel[1] +
                rotationMatrix[5] * linearAccel[2]

        val brakingG = -worldAccelY / SensorManager.GRAVITY_EARTH // Negative = braking

        _sensorData.value = SensorData(
            leanAngleDeg = calibratedRoll,
            brakingGForce = brakingG
        )
    }

    private fun processAcceleration(event: SensorEvent) {
        linearAccel = event.values.copyOf()
        _rawAccel.value = event.values.copyOf()
    }
}

// ── Data classes ─────────────────────────────────────────────────────

data class SensorData(
    val leanAngleDeg: Float = 0f,
    val brakingGForce: Float = 0f
)

sealed interface CalibrationState {
    data object Idle : CalibrationState
    data object Recording : CalibrationState
    data class Complete(val rollOffset: Float, val pitchOffset: Float) : CalibrationState
    data class Error(val message: String) : CalibrationState
}
