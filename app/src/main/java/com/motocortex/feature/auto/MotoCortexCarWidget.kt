package com.motocortex.feature.auto

import android.content.Context
import android.util.Log
import androidx.compose.runtime.Composable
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
import com.motocortex.core.bluetooth.Elm327Service
import com.motocortex.data.preferences.CockpitPreferences
import com.motocortex.data.preferences.TelemetrySurfaceSelectionMath
import com.motocortex.domain.metrics.DerivedMetricsEngine
import com.motocortex.domain.trip.SensorFusionManager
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
 * Jetpack Glance Home / Split-Screen car & handlebar widget displaying user-selected
 * telemetry attributes alongside navigation/maps apps.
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
        val trip = entry.tripManager().tripState.value
        val storedProfile = entry.bikeProfileDao().getActiveOnce()
        val activeDtcCount = entry.dtcHistoryDao().getActiveOnce().size
        val uiConfig = entry.cockpitPreferences().config.value

        val selectedMetrics = uiConfig.widgetMetrics
            .ifEmpty { TelemetrySurfaceSelectionMath.DEFAULT_WIDGET_METRICS }
            .take(TelemetrySurfaceSelectionMath.MAX_WIDGET_METRICS)

        val items = TelemetrySurfaceFormatter.formatAll(
            metrics = selectedMetrics,
            connectionState = conn,
            telemetry = telemetry,
            derived = derived,
            peaks = peaks,
            tripState = trip,
            storedProfile = storedProfile,
            activeDtcCount = activeDtcCount,
            powerUnitKw = uiConfig.powerUnitKw
        )

        val speedText = if (isOnline && telemetry.speedKmh != null) "${telemetry.speedKmh.toInt()} km/h" else "--"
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

            fun toneColor(tone: SurfaceAccentTone): Color = when (tone) {
                SurfaceAccentTone.CYAN -> accent
                SurfaceAccentTone.GREEN -> green
                SurfaceAccentTone.AMBER -> amber
                SurfaceAccentTone.RED -> red
                SurfaceAccentTone.MUTED -> subInk
            }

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

                val rows = items.chunked(2)
                rows.forEachIndexed { rowIdx, rowItems ->
                    if (rowIdx > 0) {
                        Spacer(modifier = GlanceModifier.height(6.dp))
                    }
                    Row(
                        modifier = GlanceModifier
                            .fillMaxWidth()
                            .defaultWeight()
                    ) {
                        rowItems.forEachIndexed { colIdx, item ->
                            if (colIdx > 0) {
                                Spacer(modifier = GlanceModifier.width(6.dp))
                            }
                            WidgetTile(
                                label = item.widgetLabel,
                                value = item.primaryValue,
                                sub = item.secondarySubtitle,
                                accentColor = toneColor(item.tone),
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
    }
}

@Composable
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
            .fillMaxSize()
            .background(cardBg)
            .cornerRadius(10.dp)
            .padding(8.dp)
    ) {
        Text(
            text = label,
            maxLines = 1,
            style = TextStyle(
                color = ColorProvider(subInk),
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold
            )
        )
        Spacer(modifier = GlanceModifier.height(2.dp))
        Text(
            text = value,
            maxLines = 1,
            style = TextStyle(
                color = ColorProvider(accentColor),
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold
            )
        )
        Text(
            text = sub,
            maxLines = 1,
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
 * (or immediately on Live/Disconnected transitions, DTE calibrations, or widget config changes).
 */
@Singleton
class WidgetUpdateBridge @Inject constructor(
    @ApplicationContext private val context: Context,
    private val elm327Service: Elm327Service,
    private val derivedMetricsEngine: DerivedMetricsEngine,
    private val sensorFusionManager: SensorFusionManager,
    private val cockpitPreferences: CockpitPreferences
) {
    companion object {
        private const val TAG = "WidgetUpdateBridge"
        private const val MIN_UPDATE_INTERVAL_MS = 15_000L
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var started = false
    private var lastUpdateMs = 0L
    private var lastWasLive: Boolean? = null
    private var lastWidgetKey: String? = null

    fun start() {
        if (started) return
        started = true
        scope.launch {
            combine(
                elm327Service.connectionState,
                derivedMetricsEngine.derivedMetrics,
                sensorFusionManager.dailyPeaks,
                cockpitPreferences.config
            ) { conn, _, _, cfg ->
                val isLive = conn is ConnectionState.Live || conn is ConnectionState.Reconnecting
                val widgetKey = "${TelemetrySurfaceSelectionMath.serialize(cfg.widgetMetrics)}|${cfg.powerUnitKw}"
                isLive to widgetKey
            }.collect { (isLive, widgetKey) ->
                val now = System.currentTimeMillis()
                val transitioned = lastWasLive != isLive
                val configChanged = lastWidgetKey != widgetKey
                if (transitioned || configChanged || now - lastUpdateMs >= MIN_UPDATE_INTERVAL_MS) {
                    lastWasLive = isLive
                    lastWidgetKey = widgetKey
                    lastUpdateMs = now
                    pushWidgetUpdate()
                }
            }
        }
    }

    fun triggerImmediateUpdate() {
        lastUpdateMs = System.currentTimeMillis()
        scope.launch {
            pushWidgetUpdate()
        }
    }

    private suspend fun pushWidgetUpdate() {
        try {
            MotoCortexCarWidget().updateAll(context)
        } catch (e: Exception) {
            Log.d(TAG, "Widget update skipped: ${e.message}")
        }
    }
}
