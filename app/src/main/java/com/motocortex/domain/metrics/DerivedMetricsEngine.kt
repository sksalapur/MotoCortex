package com.motocortex.domain.metrics

import android.util.Log
import com.motocortex.BuildConfig
import com.motocortex.core.bluetooth.ConnectionState
import com.motocortex.core.bluetooth.Elm327Service
import com.motocortex.data.local.dao.BikeProfileDao
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Ignition state derived from telemetry when ELM327 is connected.
 */
enum class IgnitionState {
    /** ELM connected but ECU shows no engine activity. */
    OFF,
    /** Engine is running (RPM > 0). */
    RUNNING,
    /** Not connected — state unknown. */
    UNKNOWN
}

/**
 * Orchestrates all derived metrics calculators, collecting raw telemetry
 * from [Elm327Service] and the active bike profile from [BikeProfileDao],
 * then running all calculators on each update.
 *
 * Exposes a single [StateFlow] of [DerivedMetrics] that the UI can observe
 * for fuel economy, gear, battery health, and clutch slip data.
 */
@Singleton
class DerivedMetricsEngine @Inject constructor(
    private val elm327Service: Elm327Service,
    private val bikeProfileDao: BikeProfileDao
) {
    companion object {
        private const val TAG = "DerivedMetricsEngine"
        private const val DEFAULT_TANK_CAPACITY = 14.0 // TVS Ronin default
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Volatile
    private var isDemoMode = false

    // ── Calculators ─────────────────────────────────────────────────

    private var fuelCalculator = FuelEconomyCalculator(DEFAULT_TANK_CAPACITY)
    private val batteryAnalyzer = BatteryHealthAnalyzer()
    val gearDetector = GearDetector()
    private val clutchSlipDetector = ClutchSlipDetector()

    // ── Exposed state ───────────────────────────────────────────────

    private val _derivedMetrics = MutableStateFlow(DerivedMetrics())
    /** Latest derived metrics snapshot. */
    val derivedMetrics: StateFlow<DerivedMetrics> = _derivedMetrics.asStateFlow()

    // ── Lifecycle ───────────────────────────────────────────────────

    init {
        startObserving()
    }

    /**
     * Starts collecting telemetry and bike profile data, running
     * all calculators on each update.
     */
    private fun startObserving() {
        // Load bike profile for fuel tank capacity and gear ratios
        scope.launch {
            bikeProfileDao.getActive().collect { profile ->
                if (profile != null) {
                    Log.d(TAG, "Active profile: ${profile.bikeName}")

                    // Re-create fuel calculator with correct tank size
                    fuelCalculator = FuelEconomyCalculator(profile.fuelTankCapacityL)

                    // Load battery voltage offset
                    batteryAnalyzer.reset()

                    // Load gear calibration
                    val gearRatios = parseGearRatios(profile.gearRatiosJson)
                    gearDetector.loadCalibration(gearRatios, profile.gearCount)

                    // Push supported PIDs to Elm327Service for polling filter
                    val supportedPids = parseSupportedPids(profile.supportedPidsJson)
                    elm327Service.setSupportedPids(supportedPids)
                } else {
                    // No profile — poll all PIDs (graceful degradation)
                    elm327Service.setSupportedPids(emptySet())
                }
            }
        }

        // Observe telemetry updates and run calculators
        scope.launch {
            elm327Service.telemetryState.collect { telemetry ->
                if (isDemoMode) return@collect
                // Only process when connected
                if (elm327Service.connectionState.value !is ConnectionState.Live) return@collect

                val now = System.currentTimeMillis()

                // 1. Fuel economy
                val fuelSnapshot = fuelCalculator.update(
                    mafGps = telemetry.mafGps,
                    speedKmh = telemetry.speedKmh,
                    timestampMs = now
                )

                // 2. Battery health
                batteryAnalyzer.update(
                    voltage = telemetry.batteryVoltage,
                    rpm = telemetry.rpm,
                    timestampMs = now
                )

                // 3. Gear detection
                gearDetector.update(
                    speedKmh = telemetry.speedKmh,
                    rpm = telemetry.rpm
                )

                // 4. Clutch slip detection
                val currentGearState = gearDetector.currentGear.value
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

                // 5. Ignition state detection
                val currentConnectionState = elm327Service.connectionState.value
                val ignitionState = when {
                    currentConnectionState !is ConnectionState.Live -> IgnitionState.UNKNOWN
                    telemetry.rpm != null && telemetry.rpm > 0.0 -> IgnitionState.RUNNING
                    // RPM == 0 (or null with ELM connected), coolant near ambient, no load
                    telemetry.rpm != null && telemetry.rpm == 0.0
                        && (telemetry.coolantTempC == null || telemetry.coolantTempC <= 40.0)
                        && (telemetry.engineLoadPct == null || telemetry.engineLoadPct == 0.0)
                        -> IgnitionState.OFF
                    telemetry.rpm == null -> IgnitionState.UNKNOWN
                    else -> IgnitionState.RUNNING // RPM==0 but engine hot = just stalled
                }

                // Emit combined derived metrics
                _derivedMetrics.value = DerivedMetrics(
                    instantKmL = fuelSnapshot.instantKmL,
                    rollingKmL = fuelSnapshot.rollingAverageKmL,
                    tripKmL = fuelSnapshot.tripAverageKmL,
                    tripTotalFuelL = fuelSnapshot.tripTotalFuelL,
                    dteKm = fuelSnapshot.dteKm,
                    isIdling = fuelSnapshot.isIdling,
                    fuelFlowLhr = fuelSnapshot.fuelFlowLhr,
                    crankingVerdict = batteryAnalyzer.crankingVerdict,
                    chargingVerdict = batteryAnalyzer.chargingVerdict,
                    currentGear = currentGearState,
                    clutchSlipDetected = clutchSlipDetector.isSlipDetected,
                    ignitionState = ignitionState
                )
            }
        }
    }

    /**
     * Debug-only helper injecting TVS Ronin 225 derived metrics for demo mode.
     */
    fun injectDebugDemoMetrics() {
        if (!BuildConfig.DEBUG) return
        isDemoMode = true
        _derivedMetrics.value = DerivedMetrics(
            instantKmL = 43.2,
            rollingKmL = 43.2,
            tripKmL = 43.2,
            tripTotalFuelL = 1.6,
            dteKm = 340.0,
            isIdling = false,
            fuelFlowLhr = 1.67,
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
            currentGear = GearState.Gear(4),
            clutchSlipDetected = false,
            ignitionState = IgnitionState.RUNNING
        )
    }

    /**
     * Resets all calculators for a new trip session.
     */
    fun resetForNewTrip() {
        fuelCalculator.resetTrip()
        batteryAnalyzer.reset()
        clutchSlipDetector.reset()
    }

    // ── Helpers ──────────────────────────────────────────────────────

    private var cachedGearRatios: Map<Int, Pair<Double, Double>> = emptyMap()

    private fun getGearRatioRange(gearNumber: Int): Pair<Double, Double>? {
        return cachedGearRatios[gearNumber]
    }

    /**
     * Parses gear ratios from the JSON string stored in BikeProfileEntity.
     * Format: `{"1": [0.012, 0.018], "2": [0.020, 0.028], ...}`
     */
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

    /**
     * Parses the supported PIDs JSON array from BikeProfileEntity.
     * Format: `["0103","0104","0105",...]`
     */
    private fun parseSupportedPids(json: String): Set<String> {
        return try {
            val arr = org.json.JSONArray(json)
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
data class DerivedMetrics(
    // Fuel economy
    val instantKmL: Double? = null,
    val rollingKmL: Double? = null,
    val tripKmL: Double? = null,
    val tripTotalFuelL: Double = 0.0,
    val dteKm: Double? = null,
    val isIdling: Boolean = false,
    val fuelFlowLhr: Double = 0.0,

    // Battery
    val crankingVerdict: BatteryVerdict? = null,
    val chargingVerdict: BatteryVerdict? = null,

    // Gear
    val currentGear: GearState = GearState.Uncalibrated,

    // Clutch
    val clutchSlipDetected: Boolean = false,

    // Ignition
    val ignitionState: IgnitionState = IgnitionState.UNKNOWN
)
