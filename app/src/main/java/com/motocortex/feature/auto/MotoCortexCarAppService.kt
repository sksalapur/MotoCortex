package com.motocortex.feature.auto

import android.content.Intent
import androidx.car.app.CarAppService
import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.Session
import androidx.car.app.model.Action
import androidx.car.app.model.CarColor
import androidx.car.app.model.CarIcon
import androidx.car.app.model.GridItem
import androidx.car.app.model.GridTemplate
import androidx.car.app.model.ItemList
import androidx.car.app.model.Pane
import androidx.car.app.model.PaneTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.car.app.validation.HostValidator
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.motocortex.core.bluetooth.ConnectionState
import com.motocortex.domain.trip.TripState
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Android Auto (`CarAppService`) IoT companion surface for MotoCortex.
 *
 * Designed for handlebar/car-screen Android Auto receivers (e.g. Chigee AIO-5, Carpuride, DHU):
 * - Primary Pane view shows Speed/Gear/RPM, Coolant/Power, Economy/DTE/Battery, Max Lean Today + Trip Start/Stop.
 * - Secondary 6-tile Grid view surfaces high-contrast single-glance cards.
 * - Disconnect-gated strictly on ConnectionState.Live / Reconnecting (`--` when offline).
 */
class MotoCortexCarAppService : CarAppService() {

    override fun createHostValidator(): HostValidator = HostValidator.ALLOW_ALL_HOSTS_VALIDATOR

    override fun onCreateSession(): Session = MotoCortexCarSession(this)

    private class MotoCortexCarSession(
        private val service: MotoCortexCarAppService
    ) : Session() {
        override fun onCreateScreen(intent: Intent): Screen {
            val entryPoint = EntryPointAccessors.fromApplication(
                service.applicationContext,
                MotoCortexAutoEntryPoint::class.java
            )
            return MotoCortexCarScreen(carContext, entryPoint)
        }
    }
}

private class MotoCortexCarScreen(
    carContext: CarContext,
    private val entry: MotoCortexAutoEntryPoint
) : Screen(carContext) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var refreshJob: Job? = null

    init {
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                refreshJob?.cancel()
                refreshJob = scope.launch {
                    while (true) {
                        invalidate()
                        delay(500L)
                    }
                }
            }

            override fun onStop(owner: LifecycleOwner) {
                refreshJob?.cancel()
                refreshJob = null
            }

            override fun onDestroy(owner: LifecycleOwner) {
                scope.cancel()
            }
        })
    }

    override fun onGetTemplate(): Template {
        val conn = entry.elm327Service().connectionState.value
        val isOnline = conn is ConnectionState.Live || conn is ConnectionState.Reconnecting
        val telemetry = entry.elm327Service().telemetryState.value
        val derived = entry.derivedMetricsEngine().derivedMetrics.value
        val peaks = entry.sensorFusionManager().dailyPeaks.value
        val trip = entry.tripManager().tripState.value

        val speedText = if (isOnline && telemetry.speedKmh != null) "${telemetry.speedKmh.toInt()} km/h" else "-- km/h"
        val rpmText = if (isOnline && telemetry.rpm != null) "${telemetry.rpm.toInt()} RPM" else "-- RPM"
        val gearText = if (isOnline) "Gear ${derived.currentGear.displayText()}" else "Gear --"
        val coolantText = if (isOnline && telemetry.coolantTempC != null) {
            val suffix = if (derived.isColdEngine) " (WARM-UP)" else ""
            "${telemetry.coolantTempC.toInt()}°C$suffix"
        } else "--°C"

        val powerText = if (isOnline) {
            "%.1f kW · %.1f Nm".format(derived.powerKw, derived.torqueNm)
        } else "-- kW · -- Nm"

        val economyText = if (isOnline && derived.rollingKmL != null) {
            "%.1f km/L".format(derived.rollingKmL)
        } else "-- km/L"

        val dteText = if (isOnline && derived.dteKm != null) {
            "%.0f km DTE".format(derived.dteKm)
        } else {
            derived.storedDteKm?.let { "%.0f km est.".format(it) } ?: "-- km DTE"
        }

        val voltText = if (isOnline && derived.correctedBatteryVoltageV != null) {
            "%.1fV".format(derived.correctedBatteryVoltageV)
        } else "--V"

        val leanText = "Max Lean Today: L %.1f° / R %.1f° · Peak %.2fg".format(
            peaks.maxLeftLeanDeg,
            peaks.maxRightLeanDeg,
            maxOf(peaks.peakBrakingG, peaks.peakLateralG)
        )

        val tripActionTitle = if (trip is TripState.Recording) "Stop Trip" else "Start Trip"
        val tripSubtitle = if (trip is TripState.Recording) {
            "Recording: %.1f km".format(trip.distanceKm)
        } else {
            when (conn) {
                is ConnectionState.Live -> "OBD Live · ${conn.protocol}"
                is ConnectionState.Reconnecting -> "Reconnecting (${conn.attempt}/5)…"
                is ConnectionState.Connecting -> "Connecting…"
                else -> "Adapter Disconnected"
            }
        }

        val pane = Pane.Builder()
            .addRow(
                Row.Builder()
                    .setTitle("$speedText  ·  $gearText  ·  $rpmText")
                    .addText(tripSubtitle)
                    .build()
            )
            .addRow(
                Row.Builder()
                    .setTitle("Engine $coolantText")
                    .addText("Output $powerText")
                    .build()
            )
            .addRow(
                Row.Builder()
                    .setTitle("$economyText  ·  $dteText")
                    .addText("Electrical $voltText")
                    .build()
            )
            .addRow(
                Row.Builder()
                    .setTitle(leanText)
                    .addText("Live chassis & lean peak memory")
                    .build()
            )
            .addAction(
                Action.Builder()
                    .setTitle(tripActionTitle)
                    .setBackgroundColor(if (trip is TripState.Recording) CarColor.RED else CarColor.GREEN)
                    .setOnClickListener {
                        if (entry.tripManager().tripState.value is TripState.Recording) {
                            entry.tripManager().stopTrip()
                        } else {
                            entry.tripManager().startTrip()
                        }
                        invalidate()
                    }
                    .build()
            )
            .addAction(
                Action.Builder()
                    .setTitle("Grid View")
                    .setOnClickListener {
                        screenManager.push(MotoCortexGridCarScreen(carContext, entry))
                    }
                    .build()
            )
            .build()

        return PaneTemplate.Builder(pane)
            .setTitle("MotoCortex Cockpit")
            .setHeaderAction(Action.APP_ICON)
            .build()
    }
}

private class MotoCortexGridCarScreen(
    carContext: CarContext,
    private val entry: MotoCortexAutoEntryPoint
) : Screen(carContext) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var refreshJob: Job? = null

    init {
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                refreshJob?.cancel()
                refreshJob = scope.launch {
                    while (true) {
                        invalidate()
                        delay(500L)
                    }
                }
            }

            override fun onStop(owner: LifecycleOwner) {
                refreshJob?.cancel()
                refreshJob = null
            }

            override fun onDestroy(owner: LifecycleOwner) {
                scope.cancel()
            }
        })
    }

    override fun onGetTemplate(): Template {
        val conn = entry.elm327Service().connectionState.value
        val isOnline = conn is ConnectionState.Live || conn is ConnectionState.Reconnecting
        val tel = entry.elm327Service().telemetryState.value
        val derived = entry.derivedMetricsEngine().derivedMetrics.value
        val peaks = entry.sensorFusionManager().dailyPeaks.value

        val listBuilder = ItemList.Builder()
            .addItem(
                GridItem.Builder()
                    .setTitle(if (isOnline && tel.speedKmh != null) "${tel.speedKmh.toInt()} km/h" else "-- km/h")
                    .setText("Gear ${if (isOnline) derived.currentGear.displayText() else "--"}")
                    .setImage(CarIcon.APP_ICON)
                    .build()
            )
            .addItem(
                GridItem.Builder()
                    .setTitle(if (isOnline && tel.rpm != null) "${tel.rpm.toInt()} RPM" else "-- RPM")
                    .setText(if (isOnline) "%.1f kW".format(derived.powerKw) else "-- kW")
                    .setImage(CarIcon.APP_ICON)
                    .build()
            )
            .addItem(
                GridItem.Builder()
                    .setTitle(if (isOnline && tel.coolantTempC != null) "${tel.coolantTempC.toInt()}°C" else "--°C")
                    .setText(if (isOnline && derived.isColdEngine) "Warm-Up Active" else "Engine Temp")
                    .setImage(CarIcon.APP_ICON)
                    .build()
            )
            .addItem(
                GridItem.Builder()
                    .setTitle(if (isOnline && derived.dteKm != null) "%.0f km DTE".format(derived.dteKm) else "-- km DTE")
                    .setText(if (isOnline && derived.rollingKmL != null) "%.1f km/L".format(derived.rollingKmL) else "-- km/L")
                    .setImage(CarIcon.APP_ICON)
                    .build()
            )
            .addItem(
                GridItem.Builder()
                    .setTitle(if (isOnline && derived.correctedBatteryVoltageV != null) "%.1f V".format(derived.correctedBatteryVoltageV) else "-- V")
                    .setText("Battery")
                    .setImage(CarIcon.APP_ICON)
                    .build()
            )
            .addItem(
                GridItem.Builder()
                    .setTitle("L %.0f° / R %.0f°".format(peaks.maxLeftLeanDeg, peaks.maxRightLeanDeg))
                    .setText("Max Lean Today")
                    .setImage(CarIcon.APP_ICON)
                    .build()
            )

        return GridTemplate.Builder()
            .setSingleList(listBuilder.build())
            .setTitle("MotoCortex Grid")
            .setHeaderAction(Action.BACK)
            .build()
    }
}
