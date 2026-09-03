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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Evaluates telemetry and derived metrics against alert rules on every
 * update, emitting [AlertEvent]s via a [SharedFlow] for the UI to display.
 *
 * All rules are checked against [AlertCooldownManager] before emitting
 * to prevent alert fatigue.
 */
@Singleton
class AlertEngine @Inject constructor(
    private val elm327Service: Elm327Service,
    private val derivedMetricsEngine: DerivedMetricsEngine
) {
    companion object {
        private const val TAG = "AlertEngine"

        // Thresholds
        private const val OVERHEAT_THRESHOLD_C = 105.0
        private const val WARM_UP_THRESHOLD_C = 75.0
        private const val LEAN_LTFT_THRESHOLD_PCT = 10.0
        private const val LEAN_SUSTAIN_MS = 30_000L
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val cooldownManager = AlertCooldownManager()

    private val _alerts = MutableSharedFlow<AlertEvent>(replay = 0, extraBufferCapacity = 10)
    /** Emits alert events for the HUD banner system. */
    val alerts: SharedFlow<AlertEvent> = _alerts.asSharedFlow()

    // ── Lean condition tracking ─────────────────────────────────────
    private var leanStartMs: Long = 0L

    // ── Warm-up tracking ────────────────────────────────────────────
    private var lastCoolantBelowThreshold = true

    init {
        startEvaluating()
    }

    private fun startEvaluating() {
        // Observe telemetry for temperature-based alerts
        scope.launch {
            elm327Service.telemetryState.collect { telemetry ->
                if (elm327Service.connectionState.value !is ConnectionState.Live) return@collect

                val now = System.currentTimeMillis()

                // ── Rule: OVERHEAT ──────────────────────────────────
                telemetry.coolantTempC?.let { coolant ->
                    if (coolant > OVERHEAT_THRESHOLD_C) {
                        tryFire(
                            AlertType.OVERHEAT,
                            AlertPriority.CRITICAL,
                            "Engine Overheating!",
                            "Coolant: ${coolant.toInt()}°C — Pull over safely and let the engine cool. Check coolant level.",
                            now
                        )
                    }

                    // ── Rule: WARM_UP_COMPLETE ──────────────────────
                    if (coolant >= WARM_UP_THRESHOLD_C && lastCoolantBelowThreshold) {
                        tryFire(
                            AlertType.WARM_UP_COMPLETE,
                            AlertPriority.INFORMATIONAL,
                            "Engine Warmed Up",
                            "Coolant reached ${coolant.toInt()}°C — Engine is at optimal temperature.",
                            now
                        )
                    }
                    lastCoolantBelowThreshold = coolant < WARM_UP_THRESHOLD_C
                }

                // ── Rule: LEAN_CONDITION (LTFT > 10% for 30s) ──────
                telemetry.ltftPct?.let { ltft ->
                    if (ltft > LEAN_LTFT_THRESHOLD_PCT) {
                        if (leanStartMs == 0L) leanStartMs = now
                        if (now - leanStartMs >= LEAN_SUSTAIN_MS) {
                            tryFire(
                                AlertType.LEAN_CONDITION,
                                AlertPriority.ADVISORY,
                                "Lean Fuel Condition",
                                "Fuel trim +${String.format("%.1f", ltft)}% for ${(now - leanStartMs) / 1000}s — Check for vacuum leaks or clogged injector.",
                                now
                            )
                        }
                    } else {
                        leanStartMs = 0L
                    }
                }
            }
        }

        // Observe derived metrics for battery and clutch alerts
        scope.launch {
            derivedMetricsEngine.derivedMetrics.collect { derived ->
                val now = System.currentTimeMillis()

                // ── Rule: BATTERY_WEAK ──────────────────────────────
                val cranking = derived.crankingVerdict
                if (cranking is BatteryVerdict.Cranking &&
                    cranking.result == CrankingResult.BATTERY_CRITICAL
                ) {
                    tryFire(
                        AlertType.BATTERY_WEAK,
                        AlertPriority.CRITICAL,
                        "Battery Weak!",
                        "Cranking voltage ${String.format("%.1f", cranking.adjustedVoltage)}V — Battery may fail. Replace soon.",
                        now
                    )
                }

                // ── Rule: CHARGING_FAILURE ──────────────────────────
                val charging = derived.chargingVerdict
                if (charging is BatteryVerdict.Charging) {
                    when (charging.result) {
                        ChargingResult.CHARGING_FAILURE -> {
                            tryFire(
                                AlertType.CHARGING_FAILURE,
                                AlertPriority.CRITICAL,
                                "Charging System Failure!",
                                "Only ${String.format("%.1f", charging.rawVoltage)}V at RPM — Stator or rectifier may be failing.",
                                now
                            )
                        }
                        ChargingResult.OVERCHARGING -> {
                            tryFire(
                                AlertType.OVERCHARGING,
                                AlertPriority.ADVISORY,
                                "Overcharging Detected",
                                "${String.format("%.1f", charging.rawVoltage)}V — Regulator/rectifier may be failing. Get it checked.",
                                now
                            )
                        }
                        ChargingResult.CHARGING_OK -> { /* No alert needed */ }
                    }
                }

                // ── Rule: CLUTCH_SLIP ───────────────────────────────
                if (derived.clutchSlipDetected) {
                    tryFire(
                        AlertType.CLUTCH_SLIP,
                        AlertPriority.ADVISORY,
                        "Clutch Slip Detected",
                        "RPM rising faster than wheel speed — Clutch may need adjustment or replacement.",
                        now
                    )
                }
            }
        }
    }

    /**
     * Attempts to fire an alert, respecting cooldown rules.
     */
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
