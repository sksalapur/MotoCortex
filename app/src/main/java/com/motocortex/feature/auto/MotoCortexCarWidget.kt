package com.motocortex.feature.auto

import android.content.Context
import android.util.Log
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.motocortex.MainActivity
import com.motocortex.core.bluetooth.ConnectionState
import com.motocortex.data.local.dao.BikeProfileDao
import com.motocortex.data.local.dao.DtcHistoryDao
import com.motocortex.domain.metrics.DerivedMetricsEngine
import com.motocortex.domain.trip.SensorFusionManager
import com.motocortex.core.bluetooth.Elm327Service
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Jetpack Glance split-screen / launcher widget displaying key ride telemetry:
 * DTE, Fuel Economy (km/L), Engine Temp + Warm-up status, Gear, Max Lean Today, and DTC Health.
 */
class MotoCortexCarWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val entry = EntryPointAccessors.fromApplication(
            context.applicationContext,
            MotoCortexAutoEntryPoint::class.java
        )

        val conn = entry.elm327Service().connectionState.value
        val isOnline = conn is ConnectionState.Live || conn is ConnectionState.Reconnecting
        val telemetry = entry.elm327Service().telemetryState.value
        val derived = entry.derivedMetricsEngine().derivedMetrics.value
        val peaks = entry.sensorFusionManager().dailyPeaks.value
        val storedProfile = entry.bikeProfileDao().getActiveOnce()
        val activeDtcCount = entry.dtcHistoryDao().getActiveOnce().size

        val dteValue = when {
            isOnline && derived.dteKm != null -> "%.0f km".format(derived.dteKm)
            derived.storedDteKm != null -> "%.0f km est".format(derived.storedDteKm)
            storedProfile != null && storedProfile.baselineMileageKmL > 0.0 ->
                "%.0f km est".format(storedProfile.remainingFuelL * storedProfile.baselineMileageKmL)
            else -> "-- km"
        }
        val economyValue = if (isOnline && derived.rollingKmL != null) {
            "%.1f km/L".format(derived.rollingKmL)
        } else {
            "-- km/L"
        }
        val coolantValue = if (isOnline && telemetry.coolantTempC != null) {
            "${telemetry.coolantTempC.toInt()}°C"
        } else {
            "--°C"
        }
        val isWarmUp = isOnline && derived.isColdEngine
        val gearText = if (isOnline) "G${derived.currentGear.displayText()}" else "--"
        val speedText = if (isOnline && telemetry.speedKmh != null) "${telemetry.speedKmh.toInt()} km/h" else "--"
        val leanText = "L %.0f° · R %.0f°".format(peaks.maxLeftLeanDeg, peaks.maxRightLeanDeg)
        val dtcLabel = if (activeDtcCount > 0) "$activeDtcCount ACTIVE DTC" else "ECU OK"

        provideContent {
            val canvasBg = Color(0xFF07090D)
            val cardBg = Color(0xFF10151E)
            val accent = Color(0xFF00E5FF)
            val green = Color(0xFF00E676)
            val amber = Color(0xFFFFB300)
            val red = Color(0xFFFF3D57)
            val ink = Color(0xFFF3F6FA)
            val subInk = Color(0xFF9AA5B4)

            Column(
                modifier = GlanceModifier
                    .fillMaxSize()
                    .background(canvasBg)
                    .padding(10.dp)
                    .clickable(actionStartActivity<MainActivity>())
            ) {
                Row(
                    modifier = GlanceModifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.Horizontal.Start,
                    verticalAlignment = Alignment.Vertical.CenterVertically
                ) {
                    Text(
                        text = "MOTOCORTEX",
                        style = TextStyle(
                            color = ColorProvider(accent),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    )
                    Spacer(modifier = GlanceModifier.defaultWeight())
                    Text(
                        text = if (isOnline) "LIVE · $speedText" else "OFFLINE",
                        style = TextStyle(
                            color = ColorProvider(if (isOnline) green else subInk),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                    )
                    Spacer(modifier = GlanceModifier.width(8.dp))
                    Text(
                        text = dtcLabel,
                        style = TextStyle(
                            color = ColorProvider(if (activeDtcCount > 0) red else green),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                    )
                }

                Spacer(modifier = GlanceModifier.height(6.dp))

                Row(modifier = GlanceModifier.fillMaxWidth()) {
                    WidgetTile(
                        label = "DTE / ECONOMY",
                        value = dteValue,
                        sub = economyValue,
                        accentColor = accent,
                        cardBg = cardBg,
                        ink = ink,
                        subInk = subInk,
                        modifier = GlanceModifier.defaultWeight()
                    )
                    Spacer(modifier = GlanceModifier.width(6.dp))
                    WidgetTile(
                        label = "ENGINE TEMP",
                        value = coolantValue,
                        sub = if (isWarmUp) "WARM-UP (<60°C)" else "Gear $gearText",
                        accentColor = if (isWarmUp) amber else green,
                        cardBg = cardBg,
                        ink = ink,
                        subInk = subInk,
                        modifier = GlanceModifier.defaultWeight()
                    )
                    Spacer(modifier = GlanceModifier.width(6.dp))
                    WidgetTile(
                        label = "MAX LEAN TODAY",
                        value = leanText,
                        sub = "Peak %.2fg".format(maxOf(peaks.peakBrakingG, peaks.peakLateralG)),
                        accentColor = accent,
                        cardBg = cardBg,
                        ink = ink,
                        subInk = subInk,
                        modifier = GlanceModifier.defaultWeight()
                    )
                }
            }
        }
    }
}

@androidx.compose.runtime.Composable
private fun WidgetTile(
    label: String,
    value: String,
    sub: String,
    accentColor: Color,
    cardBg: Color,
    ink: Color,
    subInk: Color,
    modifier: GlanceModifier = GlanceModifier
) {
    Column(
        modifier = modifier
            .background(cardBg)
            .cornerRadius(10.dp)
            .padding(8.dp)
    ) {
        Text(
            text = label,
            style = TextStyle(
                color = ColorProvider(subInk),
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold
            )
        )
        Spacer(modifier = GlanceModifier.height(2.dp))
        Text(
            text = value,
            style = TextStyle(
                color = ColorProvider(accentColor),
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold
            )
        )
        Text(
            text = sub,
            style = TextStyle(
                color = ColorProvider(ink),
                fontSize = 10.sp
            )
        )
    }
}

class MotoCortexCarWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MotoCortexCarWidget()
}

/**
 * Background bridge throttling Glance widget IPC updates to at most every 15 seconds
 * (or immediately on Live/Disconnected transitions) so home/car split-screen widgets stay fresh
 * without starving battery or CPU.
 */
@Singleton
class WidgetUpdateBridge @Inject constructor(
    @ApplicationContext private val context: Context,
    private val elm327Service: Elm327Service,
    private val derivedMetricsEngine: DerivedMetricsEngine,
    private val sensorFusionManager: SensorFusionManager
) {
    companion object {
        private const val TAG = "WidgetUpdateBridge"
        private const val MIN_UPDATE_INTERVAL_MS = 15_000L
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var started = false
    private var lastUpdateMs = 0L
    private var lastWasLive: Boolean? = null

    fun start() {
        if (started) return
        started = true
        scope.launch {
            combine(
                elm327Service.connectionState,
                derivedMetricsEngine.derivedMetrics,
                sensorFusionManager.dailyPeaks
            ) { conn, _, _ ->
                conn is ConnectionState.Live || conn is ConnectionState.Reconnecting
            }.collect { isLive ->
                val now = System.currentTimeMillis()
                val transitioned = lastWasLive != isLive
                if (transitioned || now - lastUpdateMs >= MIN_UPDATE_INTERVAL_MS) {
                    lastWasLive = isLive
                    lastUpdateMs = now
                    try {
                        MotoCortexCarWidget().updateAll(context)
                    } catch (e: Exception) {
                        Log.d(TAG, "Widget update skipped: ${e.message}")
                    }
                }
            }
        }
    }
}
