package com.motocortex.feature.auto

import android.content.Intent
import androidx.car.app.CarAppService
import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.Session
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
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
import com.motocortex.data.local.entity.BikeProfileEntity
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
 * Appears inside the Android Auto app drawer when Unknown Sources / Play install checks allow it,
 * rendering the exact user-selected telemetry attributes configured in Settings → Visuals → Auto & Widgets
 * alongside quick Start/Stop Trip actions and a Grid view.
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
    private var profileJob: Job? = null
    private var dtcJob: Job? = null

    @Volatile
    private var cachedProfile: BikeProfileEntity? = null

    @Volatile
    private var cachedActiveDtcCount: Int = 0

    init {
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                profileJob?.cancel()
                profileJob = scope.launch {
                    entry.bikeProfileDao().getActive().collect {
                        cachedProfile = it
                        invalidate()
                    }
                }
                dtcJob?.cancel()
                dtcJob = scope.launch {
                    entry.dtcHistoryDao().getActive().collect {
                        cachedActiveDtcCount = it.size
                        invalidate()
                    }
                }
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
                profileJob?.cancel()
                dtcJob?.cancel()
                refreshJob = null
                profileJob = null
                dtcJob = null
            }

            override fun onDestroy(owner: LifecycleOwner) {
                scope.cancel()
            }
        })
    }

    override fun onGetTemplate(): Template {
        val conn = entry.elm327Service().connectionState.value
        val telemetry = entry.elm327Service().telemetryState.value
        val derived = entry.derivedMetricsEngine().derivedMetrics.value
        val peaks = entry.sensorFusionManager().dailyPeaks.value
        val trip = entry.tripManager().tripState.value
        val config = entry.cockpitPreferences().config.value

        val items = TelemetrySurfaceFormatter.formatAll(
            metrics = config.autoAppMetrics,
            connectionState = conn,
            telemetry = telemetry,
            derived = derived,
            peaks = peaks,
            tripState = trip,
            storedProfile = cachedProfile,
            activeDtcCount = cachedActiveDtcCount,
            powerUnitKw = config.powerUnitKw
        )

        val paneBuilder = Pane.Builder()
        // Android Auto PaneTemplate permits at most 4 rows; pair items cleanly when > 4 selected
        val groups = packIntoAtMostFourRows(items)
        groups.forEach { group ->
            if (group.size == 1) {
                val item = group[0]
                paneBuilder.addRow(
                    Row.Builder()
                        .setTitle("${item.title}: ${item.primaryValue}")
                        .addText(item.secondarySubtitle)
                        .build()
                )
            } else {
                val title = group.joinToString("  ·  ") { it.primaryValue }
                val sub = group.joinToString("  ·  ") { "${it.title}: ${it.secondarySubtitle}" }
                paneBuilder.addRow(
                    Row.Builder()
                        .setTitle(title)
                        .addText(sub)
                        .build()
                )
            }
        }

        val tripActionTitle = if (trip is TripState.Recording) "Stop Trip" else "Start Trip"
        paneBuilder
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
                    .setTitle("Grid (${items.size})")
                    .setOnClickListener {
                        screenManager.push(MotoCortexGridCarScreen(carContext, entry))
                    }
                    .build()
            )

        val headerStatus = when (conn) {
            is ConnectionState.Live -> "MotoCortex · Live"
            is ConnectionState.Reconnecting -> "MotoCortex · Reconnecting"
            is ConnectionState.Connecting -> "MotoCortex · Connecting"
            else -> "MotoCortex Cockpit"
        }

        return PaneTemplate.Builder(paneBuilder.build())
            .setTitle(headerStatus)
            .setHeaderAction(Action.APP_ICON)
            .build()
    }

    private fun packIntoAtMostFourRows(items: List<SurfaceMetricItem>): List<List<SurfaceMetricItem>> {
        if (items.size <= 4) return items.map { listOf(it) }
        val result = MutableList(4) { mutableListOf<SurfaceMetricItem>() }
        items.forEachIndexed { idx, item ->
            result[idx % 4].add(item)
        }
        return result.filter { it.isNotEmpty() }
    }
}

private class MotoCortexGridCarScreen(
    carContext: CarContext,
    private val entry: MotoCortexAutoEntryPoint
) : Screen(carContext) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var refreshJob: Job? = null
    private var profileJob: Job? = null
    private var dtcJob: Job? = null

    @Volatile
    private var cachedProfile: BikeProfileEntity? = null

    @Volatile
    private var cachedActiveDtcCount: Int = 0

    init {
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                profileJob?.cancel()
                profileJob = scope.launch {
                    entry.bikeProfileDao().getActive().collect {
                        cachedProfile = it
                        invalidate()
                    }
                }
                dtcJob?.cancel()
                dtcJob = scope.launch {
                    entry.dtcHistoryDao().getActive().collect {
                        cachedActiveDtcCount = it.size
                        invalidate()
                    }
                }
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
                profileJob?.cancel()
                dtcJob?.cancel()
                refreshJob = null
                profileJob = null
                dtcJob = null
            }

            override fun onDestroy(owner: LifecycleOwner) {
                scope.cancel()
            }
        })
    }

    override fun onGetTemplate(): Template {
        val conn = entry.elm327Service().connectionState.value
        val telemetry = entry.elm327Service().telemetryState.value
        val derived = entry.derivedMetricsEngine().derivedMetrics.value
        val peaks = entry.sensorFusionManager().dailyPeaks.value
        val trip = entry.tripManager().tripState.value
        val config = entry.cockpitPreferences().config.value

        val items = TelemetrySurfaceFormatter.formatAll(
            metrics = config.autoAppMetrics,
            connectionState = conn,
            telemetry = telemetry,
            derived = derived,
            peaks = peaks,
            tripState = trip,
            storedProfile = cachedProfile,
            activeDtcCount = cachedActiveDtcCount,
            powerUnitKw = config.powerUnitKw
        )

        // Car App GridTemplate caps safely at 6 GridItems across all API levels
        val listBuilder = ItemList.Builder()
        items.take(6).forEach { item ->
            listBuilder.addItem(
                GridItem.Builder()
                    .setTitle(item.primaryValue)
                    .setText("${item.title} · ${item.secondarySubtitle}")
                    .setImage(CarIcon.APP_ICON)
                    .build()
            )
        }

        val tripActionTitle = if (trip is TripState.Recording) "Stop Trip" else "Start Trip"
        val actionStrip = ActionStrip.Builder()
            .addAction(
                Action.Builder()
                    .setTitle(tripActionTitle)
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
            .build()

        return GridTemplate.Builder()
            .setSingleList(listBuilder.build())
            .setTitle("MotoCortex Grid")
            .setHeaderAction(Action.BACK)
            .setActionStrip(actionStrip)
            .build()
    }
}
