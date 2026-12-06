package com.motocortex.feature.performance

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.motocortex.BuildConfig
import com.motocortex.core.bluetooth.ConnectionState
import com.motocortex.core.bluetooth.Elm327Service
import com.motocortex.data.local.dao.BikeProfileDao
import com.motocortex.data.local.dao.PerformanceRunDao
import com.motocortex.data.local.entity.PerformanceRunEntity
import com.motocortex.domain.metrics.DerivedMetricsEngine
import com.motocortex.domain.performance.PerformanceCalculator
import com.motocortex.domain.performance.PerformancePhase
import com.motocortex.domain.performance.PerformanceResult
import com.motocortex.domain.performance.PerformanceRunType
import com.motocortex.domain.trip.SensorFusionManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@Immutable
data class PersonalBests(
    val zeroToSixtySec: Double? = null,
    val zeroToHundredSec: Double? = null,
    val sixtyToZeroSec: Double? = null,
    val quarterMileSec: Double? = null,
    val topSpeedKmh: Double? = null
)

@HiltViewModel
class PerformanceLabViewModel @Inject constructor(
    private val elm327Service: Elm327Service,
    private val derivedMetricsEngine: DerivedMetricsEngine,
    private val sensorFusionManager: SensorFusionManager,
    private val performanceRunDao: PerformanceRunDao,
    private val bikeProfileDao: BikeProfileDao
) : ViewModel() {

    private val calculator = PerformanceCalculator()

    val connectionState: StateFlow<ConnectionState> = elm327Service.connectionState
    val telemetryState = elm327Service.telemetryState
    val derivedMetrics = derivedMetricsEngine.derivedMetrics
    val sensorData = sensorFusionManager.sensorData

    private val _selectedRunType = MutableStateFlow(PerformanceRunType.ZERO_TO_60)
    val selectedRunType: StateFlow<PerformanceRunType> = _selectedRunType.asStateFlow()

    private val _phase = MutableStateFlow<PerformancePhase>(PerformancePhase.Idle)
    val phase: StateFlow<PerformancePhase> = _phase.asStateFlow()

    private val _highSpeedActive = MutableStateFlow(false)
    val highSpeedActive: StateFlow<Boolean> = _highSpeedActive.asStateFlow()

    val runs: StateFlow<List<PerformanceRunEntity>> = performanceRunDao.getAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val personalBests: StateFlow<PersonalBests> = runs
        .map { list ->
            PersonalBests(
                zeroToSixtySec = list.filter { it.runType == PerformanceRunType.ZERO_TO_60.code }.minOfOrNull { it.timeSec },
                zeroToHundredSec = list.filter { it.runType == PerformanceRunType.ZERO_TO_100.code }.minOfOrNull { it.timeSec },
                sixtyToZeroSec = list.filter { it.runType == PerformanceRunType.SIXTY_TO_ZERO.code }.minOfOrNull { it.timeSec },
                quarterMileSec = list.filter { it.runType == PerformanceRunType.QUARTER_MILE.code }.minOfOrNull { it.timeSec },
                topSpeedKmh = list.filter { it.runType == PerformanceRunType.TOP_SPEED.code }.maxOfOrNull { it.peakSpeedKmh }
            )
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), PersonalBests())

    private var samplingJob: Job? = null
    private var simJob: Job? = null
    private var lastSavedResult: PerformanceResult? = null

    fun selectRunType(type: PerformanceRunType) {
        if (_phase.value is PerformancePhase.Running || _phase.value is PerformancePhase.Armed) {
            disarm()
        }
        _selectedRunType.value = type
    }

    fun armSelectedRun() {
        simJob?.cancel()
        lastSavedResult = null
        val speed = telemetryState.value.speedKmh ?: 0.0
        calculator.arm(_selectedRunType.value, speed)
        _phase.value = calculator.phase
        _highSpeedActive.value = true
        elm327Service.setHighSpeedPolling(true)
        startSamplingLoop()
    }

    fun disarm() {
        samplingJob?.cancel()
        simJob?.cancel()
        elm327Service.setHighSpeedPolling(false)
        _highSpeedActive.value = false
        calculator.disarm()
        _phase.value = PerformancePhase.Idle
    }

    fun finishTopSpeedRun() {
        val next = calculator.finishTopSpeed()
        _phase.value = next
        if (next is PerformancePhase.Completed) {
            elm327Service.setHighSpeedPolling(false)
            _highSpeedActive.value = false
            samplingJob?.cancel()
            saveResultOnce(next.result)
        }
    }

    /**
     * Debug-only synthetic 0-60/0-100/brake/quarter simulation to validate timing & history UI without a dyno.
     */
    fun runDebugSimulatedRun() {
        if (!BuildConfig.DEBUG) return
        samplingJob?.cancel()
        simJob?.cancel()
        lastSavedResult = null
        val runType = _selectedRunType.value
        val startSpeed = if (runType == PerformanceRunType.SIXTY_TO_ZERO) 64.0 else 0.0
        calculator.arm(runType, startSpeed)
        _phase.value = calculator.phase

        simJob = viewModelScope.launch {
            var tMs = 1_000L
            var speed = startSpeed
            while (_phase.value !is PerformancePhase.Completed && tMs < 30_000L) {
                delay(50L)
                tMs += 50L
                val accelG = when (runType) {
                    PerformanceRunType.SIXTY_TO_ZERO -> -0.78f
                    PerformanceRunType.TOP_SPEED -> 0.35f
                    else -> 0.42f
                }
                speed = when (runType) {
                    PerformanceRunType.SIXTY_TO_ZERO -> (speed - 1.45).coerceAtLeast(0.0)
                    else -> (speed + 1.55).coerceAtMost(132.0)
                }
                val next = calculator.step(
                    timestampMs = tMs,
                    obdSpeedKmh = speed,
                    speedUpdatedMs = tMs,
                    rpm = (2200 + speed * 58).toInt().coerceAtMost(8900),
                    powerKw = (3.5 + speed * 0.12).coerceAtMost(15.2),
                    torqueNm = 19.6,
                    longitudinalG = accelG
                )
                _phase.value = next
                if (runType == PerformanceRunType.TOP_SPEED && tMs >= 5_500L) {
                    val finished = calculator.finishTopSpeed()
                    _phase.value = finished
                    if (finished is PerformancePhase.Completed) {
                        saveResultOnce(finished.result)
                    }
                    break
                }
            }
            val done = _phase.value
            if (done is PerformancePhase.Completed) {
                saveResultOnce(done.result)
            }
        }
    }

    fun deleteRun(id: Long) {
        viewModelScope.launch {
            performanceRunDao.deleteById(id)
        }
    }

    private fun startSamplingLoop() {
        samplingJob?.cancel()
        samplingJob = viewModelScope.launch {
            while (_phase.value !is PerformancePhase.Idle && _phase.value !is PerformancePhase.Completed) {
                val tel = telemetryState.value
                val derived = derivedMetrics.value
                val imu = sensorData.value
                val nowMs = System.currentTimeMillis()
                val next = calculator.step(
                    timestampMs = nowMs,
                    obdSpeedKmh = tel.speedKmh ?: 0.0,
                    speedUpdatedMs = tel.speedUpdatedMs,
                    rpm = (tel.rpm ?: 0.0).toInt(),
                    powerKw = derived.powerKw,
                    torqueNm = derived.torqueNm,
                    longitudinalG = imu.longitudinalG
                )
                _phase.value = next
                if (next is PerformancePhase.Completed) {
                    elm327Service.setHighSpeedPolling(false)
                    _highSpeedActive.value = false
                    saveResultOnce(next.result)
                    break
                }
                delay(20L) // 50 Hz sensor fusion loop
            }
        }
    }

    private fun saveResultOnce(result: PerformanceResult) {
        if (lastSavedResult == result) return
        lastSavedResult = result
        viewModelScope.launch {
            val profileId = bikeProfileDao.getActiveOnce()?.profileId ?: "default"
            performanceRunDao.insert(
                PerformanceRunEntity(
                    bikeProfileId = profileId,
                    timestampMs = System.currentTimeMillis(),
                    runType = result.runType.code,
                    timeSec = result.timeSec,
                    distanceMeters = result.distanceMeters,
                    peakSpeedKmh = result.peakSpeedKmh,
                    peakRpm = result.peakRpm,
                    peakPowerKw = result.peakPowerKw,
                    peakTorqueNm = result.peakTorqueNm
                )
            )
        }
    }

    override fun onCleared() {
        super.onCleared()
        elm327Service.setHighSpeedPolling(false)
    }
}
