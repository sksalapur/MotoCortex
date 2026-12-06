package com.motocortex.domain.alerts

import android.util.Log
import com.motocortex.core.bluetooth.ConnectionState
import com.motocortex.core.bluetooth.Elm327Service
import com.motocortex.core.model.AlertEvent
import com.motocortex.core.model.AlertType
import com.motocortex.domain.metrics.BatteryVerdict
import com.motocortex.domain.metrics.ChargingResult
import com.motocortex.domain.metrics.CrankingResult
import com.motocortex.domain.metrics.DerivedMetricsEngine
import com.motocortex.domain.metrics.GearState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Evaluates telemetry and derived metrics against alert rules on every
 * update, emitting [AlertEvent]s via a [SharedFlow] for the UI to display.
 */
@Singleton
class AlertEngine @Inject constructor(
    private val elm327Service: Elm327Service,
    private val derivedMetricsEngine: DerivedMetricsEngine
) {
    companion object {
        private const val TAG = "AlertEngine"

        private const val OVERHEAT_THRESHOLD_C = 105.0
        private const val LEAN_LTFT_THRESHOLD_PCT = 10.0
        private const val LEAN_SUSTAIN_MS = 30_000L
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val cooldownManager = AlertCooldownManager()

    private val _alerts = MutableSharedFlow<AlertEvent>(replay = 0, extraBufferCapacity = 16)
    val alerts: SharedFlow<AlertEvent> = _alerts.asSharedFlow()

    private var leanStartMs: Long = 0L
    private var lastCoolantBelowWarmUp = true

    init {
        startEvaluating()
    }

    private fun startEvaluating() {
        scope.launch {
            elm327Service.telemetryState.collect { telemetry ->
                if (elm327Service.connectionState.value !is ConnectionState.Live) return@collect

                val now = System.currentTimeMillis()
                val derived = derivedMetricsEngine.derivedMetrics.value
                val warmUpTargetC = derived.warmUpTempC

                // OVERHEAT
                telemetry.coolantTempC?.let { coolant ->
                    if (coolant > OVERHEAT_THRESHOLD_C) {
                        tryFire(
                            AlertType.OVERHEAT,
                            AlertPriority.CRITICAL,
                            "Engine Overheating!",
                            "Coolant: ${coolant.toInt()}°C — Pull over safely and let the engine cool.",
                            now
                        )
                    }

                    // WARM_UP_COMPLETE
                    if (coolant >= warmUpTargetC && lastCoolantBelowWarmUp) {
                        tryFire(
                            AlertType.WARM_UP_COMPLETE,
                            AlertPriority.INFORMATIONAL,
                            "Engine Warmed Up",
                            "Coolant reached ${coolant.toInt()}°C — Engine is at operating temperature.",
                            now
                        )
                    }
                    lastCoolantBelowWarmUp = coolant < warmUpTargetC
                }

                // LEAN_CONDITION (LTFT > 10% for 30s)
                telemetry.ltftPct?.let { ltft ->
                    if (ltft > LEAN_LTFT_THRESHOLD_PCT) {
                        if (leanStartMs == 0L) leanStartMs = now
                        if (now - leanStartMs >= LEAN_SUSTAIN_MS) {
                            tryFire(
                                AlertType.LEAN_CONDITION,
                                AlertPriority.ADVISORY,
                                "Lean Fuel Condition",
                                "Long-term fuel trim +${String.format(Locale.US, "%.1f", ltft)}% — Check for vacuum leaks or clogged injector.",
                                now
                            )
                        }
                    } else {
                        leanStartMs = 0L
                    }
                }
            }
        }

        scope.launch {
            derivedMetricsEngine.derivedMetrics.collect { derived ->
                if (elm327Service.connectionState.value !is ConnectionState.Live) return@collect
                val now = System.currentTimeMillis()
                val telemetry = elm327Service.telemetryState.value

                // COLD REVVING
                if (derived.isColdRevving) {
                    val rpmText = telemetry.rpm?.toInt()?.toString() ?: "high"
                    val tempText = telemetry.coolantTempC?.toInt()?.toString() ?: "<${derived.warmUpTempC.toInt()}"
                    tryFire(
                        AlertType.COLD_REVVING,
                        AlertPriority.ADVISORY,
                        "Cold Engine High RPM",
                        "$rpmText RPM at ${tempText}°C — Keep revs gentle until engine warms above ${derived.warmUpTempC.toInt()}°C.",
                        now
                    )
                }

                // OVER-REV / DOWNSHIFT OVER-REV
                if (derived.isOverRev) {
                    val rpmText = telemetry.rpm?.toInt()?.toString() ?: ">"
                    val title = if (derived.isDownshiftOverRev) "Downshift Over-Rev!" else "Redline Exceeded!"
                    val msg = if (derived.isDownshiftOverRev) {
                        "$rpmText RPM on closed throttle (redline ${derived.redlineRpm}) — Rev-match or upshift!"
                    } else {
                        "$rpmText RPM exceeds ${derived.redlineRpm} RPM redline — Upshift immediately."
                    }
                    tryFire(
                        AlertType.OVER_REV,
                        AlertPriority.CRITICAL,
                        title,
                        msg,
                        now
                    )
                }

                // ENGINE LUGGING
                if (derived.isEngineLugging) {
                    val gearNum = (derived.currentGear as? GearState.Gear)?.number ?: 0
                    val rpmText = telemetry.rpm?.toInt()?.toString() ?: "low"
                    tryFire(
                        AlertType.ENGINE_LUGGING,
                        AlertPriority.ADVISORY,
                        "Engine Lugging",
                        "High throttle at $rpmText RPM in Gear $gearNum — Downshift to prevent drivetrain knock.",
                        now
                    )
                }

                // BATTERY_WEAK
                val cranking = derived.crankingVerdict
                if (cranking is BatteryVerdict.Cranking &&
                    cranking.result == CrankingResult.BATTERY_CRITICAL
                ) {
                    tryFire(
                        AlertType.BATTERY_WEAK,
                        AlertPriority.CRITICAL,
                        "Battery Weak!",
                        "Cranking voltage ${String.format(Locale.US, "%.1f", cranking.adjustedVoltage)}V — Battery may fail soon.",
                        now
                    )
                }

                // CHARGING_FAILURE / OVERCHARGING
                val charging = derived.chargingVerdict
                if (charging is BatteryVerdict.Charging) {
                    when (charging.result) {
                        ChargingResult.CHARGING_FAILURE -> tryFire(
                            AlertType.CHARGING_FAILURE,
                            AlertPriority.CRITICAL,
                            "Charging System Failure!",
                            "Adjusted ${String.format(Locale.US, "%.1f", charging.adjustedVoltage)}V at RPM — Inspect stator or RR unit.",
                            now
                        )
                        ChargingResult.OVERCHARGING -> tryFire(
                            AlertType.OVERCHARGING,
                            AlertPriority.ADVISORY,
                            "Overcharging Detected",
                            "Adjusted ${String.format(Locale.US, "%.1f", charging.adjustedVoltage)}V — Regulator/rectifier may be failing.",
                            now
                        )
                        ChargingResult.CHARGING_OK -> Unit
                    }
                }

                // CLUTCH_SLIP
                if (derived.clutchSlipDetected) {
                    tryFire(
                        AlertType.CLUTCH_SLIP,
                        AlertPriority.ADVISORY,
                        "Clutch Slip Detected",
                        "RPM rising faster than wheel speed — Check clutch free-play or plates.",
                        now
                    )
                }
            }
        }
    }

    private fun tryFire(
        type: AlertType,
        priority: AlertPriority,
        title: String,
        message: String,
        now: Long
    ) {
        if (cooldownManager.shouldFire(type, priority, now)) {
            cooldownManager.recordFired(type, priority, now)
            val event = AlertEvent(type, priority, title, message, now)
            _alerts.tryEmit(event)
            Log.i(TAG, "Alert fired: $type ($priority) — $title")
        }
    }
}
