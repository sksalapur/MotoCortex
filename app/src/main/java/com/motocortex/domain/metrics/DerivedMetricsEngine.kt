package com.motocortex.domain.metrics

import android.util.Log
import androidx.compose.runtime.Immutable
import com.motocortex.BuildConfig
import com.motocortex.core.bluetooth.ConnectionState
import com.motocortex.core.bluetooth.Elm327Service
import com.motocortex.core.model.TelemetryState
import com.motocortex.data.local.dao.BikeProfileDao
import com.motocortex.data.local.entity.BikeProfileEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Ignition state derived from telemetry when ELM327 is connected.
 */
enum class IgnitionState {
    OFF,
    RUNNING,
    UNKNOWN
}

/**
 * Orchestrates all derived metrics calculators, combining raw telemetry,
 * connection lifecycle state, and the active [BikeProfileEntity].
 */
@Singleton
class DerivedMetricsEngine @Inject constructor(
    private val elm327Service: Elm327Service,
    private val bikeProfileDao: BikeProfileDao
) {
    companion object {
        private const val TAG = "DerivedMetricsEngine"
        private const val DEFAULT_TANK_CAPACITY = 14.0
        private const val DEFAULT_VOLTAGE_OFFSET = 0.3f
        private const val FUEL_PERSIST_MIN_DELTA_L = 0.02
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Volatile
    private var isDemoMode = false

    // ── Calculators ─────────────────────────────────────────────────

    private val fuelCalculator = FuelEconomyCalculator(tankCapacityL = DEFAULT_TANK_CAPACITY)
    private val powerTorqueCalculator = PowerTorqueCalculator()
    private val batteryAnalyzer = BatteryHealthAnalyzer(voltageOffsetV = DEFAULT_VOLTAGE_OFFSET)
    val gearDetector = GearDetector()
    private val clutchSlipDetector = ClutchSlipDetector()
    private val engineProtectionEvaluator = EngineProtectionEvaluator()

    private var activeProfileId: String? = null
    private var lastPersistedFuelL: Double = DEFAULT_TANK_CAPACITY
    private var cachedGearRatios: Map<Int, Pair<Double, Double>> = emptyMap()

    // ── Exposed state ───────────────────────────────────────────────

    private val _derivedMetrics = MutableStateFlow(DerivedMetrics())
    val derivedMetrics: StateFlow<DerivedMetrics> = _derivedMetrics.asStateFlow()

    init {
        startObserving()
    }

    private fun startObserving() {
        // Sync active profile configuration into calculators & ELM327 service
        scope.launch {
            bikeProfileDao.getActive().collect { profile ->
                if (profile != null) {
                    val isProfileSwitch = activeProfileId != profile.profileId
                    activeProfileId = profile.profileId
                    Log.d(TAG, "Active profile: ${profile.bikeName}")

                    fuelCalculator.updateProfileParameters(
                        tankCapacityL = profile.fuelTankCapacityL,
                        displacementCc = profile.displacementCc,
                        veCorrectionFactor = profile.veCorrectionFactor,
                        baselineMileageKmL = profile.baselineMileageKmL,
                        remainingFuelL = if (isProfileSwitch) profile.remainingFuelL else null
                    )
                    if (isProfileSwitch) {
                        lastPersistedFuelL = profile.remainingFuelL
                    }

                    batteryAnalyzer.updateVoltageOffset(profile.voltageOffsetV)
                    if (isProfileSwitch) {
                        batteryAnalyzer.reset()
                    }

                    val gearRatios = parseGearRatios(profile.gearRatiosJson)
                    gearDetector.loadCalibration(gearRatios, profile.gearCount)

                    val supportedPids = parseSupportedPids(profile.supportedPidsJson)
                    elm327Service.setSupportedPids(supportedPids)
                    elm327Service.setTpsBounds(profile.tpsIdlePct, profile.tpsWotPct)
                } else {
                    activeProfileId = null
                    elm327Service.setSupportedPids(emptySet())
                    elm327Service.setTpsBounds(12.0, 88.0)
                }
            }
        }

        // Observe connection state + telemetry + profile cleanly
        scope.launch {
            combine(
                elm327Service.connectionState,
                elm327Service.telemetryState,
                bikeProfileDao.getActive()
            ) { conn, telemetry, profile ->
                Triple(conn, telemetry, profile)
            }.collect { (conn, telemetry, profile) ->
                if (isDemoMode) return@collect

                val voltageOffset = profile?.voltageOffsetV ?: DEFAULT_VOLTAGE_OFFSET
                val warmUpTempC = profile?.warmUpTempC ?: 60.0
                val shiftRpm = profile?.shiftRpm ?: 6000
                val redlineRpm = profile?.redlineRpm ?: 8500
                val storedRemainingL = profile?.remainingFuelL
                val storedDte = profile?.let {
                    (it.remainingFuelL * it.baselineMileageKmL).coerceAtLeast(0.0)
                }

                // Clear all live/derived indicators cleanly when disconnected or connecting
                if (conn !is ConnectionState.Live && conn !is ConnectionState.Reconnecting) {
                    powerTorqueCalculator.reset()
                    engineProtectionEvaluator.reset()
                    _derivedMetrics.value = DerivedMetrics(
                        voltageOffsetV = voltageOffset,
                        warmUpTempC = warmUpTempC,
                        shiftRpm = shiftRpm,
                        redlineRpm = redlineRpm,
                        storedRemainingFuelL = storedRemainingL,
                        storedDteKm = storedDte,
                        currentGear = GearState.Uncalibrated,
                        ignitionState = IgnitionState.UNKNOWN
                    )
                    return@collect
                }

                val now = System.currentTimeMillis()

                // 1. Fuel economy (MAF with Speed-Density fallback)
                val fuelSnapshot = fuelCalculator.update(
                    mafGps = telemetry.mafGps,
                    speedKmh = telemetry.speedKmh,
                    timestampMs = now,
                    mapKpa = telemetry.mapKpa,
                    intakeAirTempC = telemetry.intakeAirTempC,
                    rpm = telemetry.rpm,
                    stftPct = telemetry.stftPct,
                    ltftPct = telemetry.ltftPct
                )

                // Persist burned fuel incrementally without spamming SQLite
                if (profile != null &&
                    kotlin.math.abs(lastPersistedFuelL - fuelSnapshot.remainingFuelL) >= FUEL_PERSIST_MIN_DELTA_L
                ) {
                    lastPersistedFuelL = fuelSnapshot.remainingFuelL
                    bikeProfileDao.updateRemainingFuel(profile.profileId, fuelSnapshot.remainingFuelL)
                }

                // 2. Power & Torque estimation
                val powerTorque = powerTorqueCalculator.update(
                    fuelFlowLhr = fuelSnapshot.fuelFlowLhr,
                    rpm = telemetry.rpm,
                    engineLoadPct = telemetry.engineLoadPct,
                    displacementCc = profile?.displacementCc ?: 225.9
                )

                // 3. Battery health
                batteryAnalyzer.update(
                    voltage = telemetry.batteryVoltage,
                    rpm = telemetry.rpm,
                    timestampMs = now
                )
                val correctedVoltage = telemetry.batteryVoltage?.let { it + voltageOffset }
                val wiringVoltageDelta = if (telemetry.batteryVoltage != null && telemetry.ecuVoltage != null) {
                    telemetry.ecuVoltage - telemetry.batteryVoltage
                } else null

                // 4. Gear detection
                gearDetector.update(
                    speedKmh = telemetry.speedKmh,
                    rpm = telemetry.rpm
                )
                val currentGearState = gearDetector.currentGear.value

                // 5. Clutch slip
                val calibratedRatio = if (currentGearState is GearState.Gear) {
                    getGearRatioRange(currentGearState.number)
                } else null

                clutchSlipDetector.update(
                    throttlePct = telemetry.throttlePct,
                    rpm = telemetry.rpm,
                    speedKmh = telemetry.speedKmh,
                    calibratedRatio = calibratedRatio,
                    timestampMs = now
                )

                // 6. Engine protection rules
                val protection = engineProtectionEvaluator.evaluate(
                    rpm = telemetry.rpm,
                    speedKmh = telemetry.speedKmh,
                    coolantTempC = telemetry.coolantTempC,
                    throttlePct = telemetry.throttlePct,
                    engineLoadPct = telemetry.engineLoadPct,
                    currentGear = currentGearState,
                    warmUpTempC = warmUpTempC,
                    redlineRpm = redlineRpm,
                    timestampMs = now
                )

                // 7. Ignition state
                val ignitionState = computeIgnitionState(conn, telemetry)

                _derivedMetrics.value = DerivedMetrics(
                    instantKmL = fuelSnapshot.instantKmL,
                    rollingKmL = fuelSnapshot.rollingAverageKmL,
                    tripKmL = fuelSnapshot.tripAverageKmL,
                    tripTotalFuelL = fuelSnapshot.tripTotalFuelL,
                    remainingFuelL = fuelSnapshot.remainingFuelL,
                    dteKm = fuelSnapshot.dteKm,
                    isIdling = fuelSnapshot.isIdling && telemetry.rpm != null && telemetry.rpm > 0.0,
                    fuelFlowLhr = fuelSnapshot.fuelFlowLhr,
                    airflowSource = fuelSnapshot.airflowSource,
                    powerKw = powerTorque.powerKw,
                    powerHp = powerTorque.powerHp,
                    torqueNm = powerTorque.torqueNm,
                    crankingVerdict = batteryAnalyzer.crankingVerdict,
                    chargingVerdict = batteryAnalyzer.chargingVerdict,
                    correctedBatteryVoltageV = correctedVoltage,
                    ecuVoltageV = telemetry.ecuVoltage,
                    wiringVoltageDeltaV = wiringVoltageDelta,
                    voltageOffsetV = voltageOffset,
                    currentGear = currentGearState,
                    clutchSlipDetected = clutchSlipDetector.isSlipDetected,
                    ignitionState = ignitionState,
                    isColdEngine = protection.isColdEngine,
                    isColdRevving = protection.isColdRevving,
                    isOverRev = protection.isOverRev,
                    isDownshiftOverRev = protection.isDownshiftOverRev,
                    isEngineLugging = protection.isEngineLugging,
                    warmUpTempC = warmUpTempC,
                    shiftRpm = shiftRpm,
                    redlineRpm = redlineRpm,
                    storedRemainingFuelL = storedRemainingL,
                    storedDteKm = storedDte
                )
            }
        }
    }

    private fun computeIgnitionState(conn: ConnectionState, telemetry: TelemetryState): IgnitionState {
        return when {
            conn !is ConnectionState.Live -> IgnitionState.UNKNOWN
            telemetry.rpm != null && telemetry.rpm > 0.0 -> IgnitionState.RUNNING
            telemetry.rpm != null && telemetry.rpm == 0.0 &&
                (telemetry.coolantTempC == null || telemetry.coolantTempC <= 40.0) &&
                (telemetry.engineLoadPct == null || telemetry.engineLoadPct == 0.0) -> IgnitionState.OFF
            telemetry.rpm == null -> IgnitionState.UNKNOWN
            else -> IgnitionState.RUNNING
        }
    }

    /**
     * Syncs newly refueled volume directly into the active calculator and persists last fuel state.
     */
    fun notifyRemainingFuelUpdated(newRemainingL: Double) {
        fuelCalculator.setRemainingFuel(newRemainingL)
        val updatedFuel = fuelCalculator.currentSnapshot.remainingFuelL
        lastPersistedFuelL = updatedFuel
        val baselineDte = (fuelCalculator.currentSnapshot.dteKm ?: 0.0).coerceAtLeast(0.0)
        _derivedMetrics.value = _derivedMetrics.value.copy(
            remainingFuelL = updatedFuel,
            dteKm = fuelCalculator.currentSnapshot.dteKm,
            storedRemainingFuelL = updatedFuel,
            storedDteKm = baselineDte
        )
    }

    /**
     * Syncs manual Range / DTE calibration (`remainingFuelL` + `baselineMileageKmL`) immediately
     * across both live connected calculations and stored disconnected indicators.
     */
    fun notifyFuelCalibrationUpdated(newRemainingL: Double, newBaselineKmL: Double) {
        fuelCalculator.calibrateFuelAndBaseline(newRemainingL, newBaselineKmL)
        val updatedFuel = fuelCalculator.currentSnapshot.remainingFuelL
        lastPersistedFuelL = updatedFuel
        val storedDte = (updatedFuel * newBaselineKmL).coerceAtLeast(0.0)
        _derivedMetrics.value = _derivedMetrics.value.copy(
            remainingFuelL = updatedFuel,
            dteKm = fuelCalculator.currentSnapshot.dteKm,
            storedRemainingFuelL = updatedFuel,
            storedDteKm = storedDte
        )
    }

    /**
     * Debug-only helper injecting TVS Ronin 225 derived metrics for demo mode.
     */
    fun injectDebugDemoMetrics(
        coldWarmUpDemo: Boolean = false,
        nearShiftDemo: Boolean = false
    ) {
        if (!BuildConfig.DEBUG) return
        isDemoMode = true
        _derivedMetrics.value = DerivedMetrics(
            instantKmL = 43.2,
            rollingKmL = 43.2,
            tripKmL = 43.2,
            tripTotalFuelL = 1.6,
            remainingFuelL = 8.5,
            dteKm = 340.0,
            isIdling = false,
            fuelFlowLhr = 1.67,
            airflowSource = AirflowSource.SPEED_DENSITY,
            powerKw = 7.7,
            powerHp = 10.3,
            torqueNm = 15.2,
            crankingVerdict = BatteryVerdict.Cranking(
                result = CrankingResult.BATTERY_HEALTHY,
                rawVoltage = 10.9,
                adjustedVoltage = 11.2,
                voltageOffset = 0.3f
            ),
            chargingVerdict = BatteryVerdict.Charging(
                result = ChargingResult.CHARGING_OK,
                rawVoltage = 14.1,
                adjustedVoltage = 14.4,
                voltageOffset = 0.3f
            ),
            correctedBatteryVoltageV = 14.4,
            ecuVoltageV = 14.3,
            wiringVoltageDeltaV = 0.2,
            voltageOffsetV = 0.3f,
            currentGear = GearState.Gear(4),
            clutchSlipDetected = false,
            ignitionState = IgnitionState.RUNNING,
            isColdEngine = coldWarmUpDemo,
            isColdRevving = false,
            isOverRev = false,
            isDownshiftOverRev = false,
            isEngineLugging = false,
            warmUpTempC = 60.0,
            shiftRpm = 6000,
            redlineRpm = 8500
        )
    }

    fun resetForNewTrip() {
        fuelCalculator.resetTrip()
        batteryAnalyzer.reset()
        clutchSlipDetector.reset()
        powerTorqueCalculator.reset()
        engineProtectionEvaluator.reset()
    }

    private fun getGearRatioRange(gearNumber: Int): Pair<Double, Double>? {
        return cachedGearRatios[gearNumber]
    }

    private fun parseGearRatios(json: String): Map<Int, Pair<Double, Double>> {
        return try {
            val obj = JSONObject(json)
            val result = mutableMapOf<Int, Pair<Double, Double>>()
            obj.keys().forEach { key ->
                val array = obj.getJSONArray(key)
                if (array.length() >= 2) {
                    result[key.toInt()] = Pair(array.getDouble(0), array.getDouble(1))
                }
            }
            cachedGearRatios = result
            result
        } catch (e: Exception) {
            Log.d(TAG, "No gear calibration data: ${e.message}")
            cachedGearRatios = emptyMap()
            emptyMap()
        }
    }

    private fun parseSupportedPids(json: String): Set<String> {
        return try {
            val arr = JSONArray(json)
            (0 until arr.length()).map { arr.getString(it) }.toSet()
        } catch (e: Exception) {
            Log.d(TAG, "No supported PIDs data: ${e.message}")
            emptySet()
        }
    }
}

/**
 * Combined snapshot of all derived metrics from the engine.
 */
@Immutable
data class DerivedMetrics(
    // Fuel economy
    val instantKmL: Double? = null,
    val rollingKmL: Double? = null,
    val tripKmL: Double? = null,
    val tripTotalFuelL: Double = 0.0,
    val remainingFuelL: Double? = null,
    val dteKm: Double? = null,
    val isIdling: Boolean = false,
    val fuelFlowLhr: Double = 0.0,
    val airflowSource: AirflowSource = AirflowSource.UNAVAILABLE,

    // Power & torque
    val powerKw: Double = 0.0,
    val powerHp: Double = 0.0,
    val torqueNm: Double = 0.0,

    // Battery & wiring voltage check
    val crankingVerdict: BatteryVerdict? = null,
    val chargingVerdict: BatteryVerdict? = null,
    val correctedBatteryVoltageV: Double? = null,
    val ecuVoltageV: Double? = null,
    val wiringVoltageDeltaV: Double? = null,
    val voltageOffsetV: Float = 0.3f,

    // Gear & clutch
    val currentGear: GearState = GearState.Uncalibrated,
    val clutchSlipDetected: Boolean = false,

    // Ignition & engine protection
    val ignitionState: IgnitionState = IgnitionState.UNKNOWN,
    val isColdEngine: Boolean = false,
    val isColdRevving: Boolean = false,
    val isOverRev: Boolean = false,
    val isDownshiftOverRev: Boolean = false,
    val isEngineLugging: Boolean = false,
    val warmUpTempC: Double = 60.0,
    val shiftRpm: Int = 6000,
    val redlineRpm: Int = 8500,

    // Offline stored fuel info (only shown tagged if desired when disconnected)
    val storedRemainingFuelL: Double? = null,
    val storedDteKm: Double? = null
)
