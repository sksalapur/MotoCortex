package com.motocortex.feature.trip

import android.graphics.Color as AndroidColor
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.navigation.compose.hiltViewModel
import com.motocortex.data.local.entity.TelemetrySampleEntity
import com.motocortex.data.preferences.RouteMapPreference
import com.motocortex.domain.trip.RiderScoreBreakdown
import com.motocortex.ui.components.CockpitCard
import com.motocortex.ui.components.CockpitPageHeader
import com.motocortex.ui.components.MotoIcons
import com.motocortex.ui.theme.LiquidGlassBox
import com.motocortex.ui.theme.LiquidGlassMode
import com.motocortex.ui.theme.LocalCockpitColors
import com.motocortex.ui.theme.LocalLiquidGlassEnv
import com.motocortex.ui.theme.backdrop.backdrops.layerBackdrop
import com.motocortex.ui.theme.backdrop.backdrops.rememberLayerBackdrop
import com.motocortex.ui.theme.isGlassSupported
import com.motocortex.ui.theme.tabular
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.pow

/**
 * Post-Ride Summary screen:
 * A. Route Map (OSMDroid tiles when online + Speed-Color Canvas fallback) + Place Names
 * B. Key Stats (Distance, Duration, Avg/Max Speed, Mileage, Fuel)
 * C. Dynamics & Power (Peak kW, Torque, Max Brake G, Max Lat G, Max Lean)
 * D. Engine Health
 * E. 4-Dimension Rider Rating (0–100) + Trend Shortcut
 * F. Share/Export (GPX, CSV, Summary)
 */
@Composable
fun PostRideSummaryScreen(
    onDismiss: () -> Unit,
    onNavigateToRiderTrends: () -> Unit = {},
    viewModel: PostRideSummaryViewModel = hiltViewModel()
) {
    val colors = LocalCockpitColors.current
    val summary by viewModel.summary.collectAsState()
    val samples by viewModel.samples.collectAsState()
    val isOnline by viewModel.isOnline.collectAsState()

    if (summary == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.canvas),
            contentAlignment = Alignment.Center
        ) {
            CircularProgressIndicator(color = colors.accent)
        }
        return
    }

    val trip = summary!!
    val dateFormat = remember { SimpleDateFormat("MMM dd, yyyy • HH:mm", Locale.getDefault()) }
    val gpsPoints = remember(samples) {
        samples.filter { it.latitude != null && it.longitude != null }
    }
    val routeMapPreference by viewModel.routeMapPreference.collectAsState()
    var isRouteExpanded by rememberSaveable { mutableStateOf(false) }
    val isOsmSelected = when (routeMapPreference) {
        RouteMapPreference.AUTO -> isOnline
        RouteMapPreference.OSM_MAP -> true
        RouteMapPreference.SPEED_TRACE -> false
    }
    val showLiveOsmMap = isOsmSelected && isOnline
    val breakdown = remember(trip.riderScoreBreakdownJson) {
        RiderScoreBreakdown.fromJson(trip.riderScoreBreakdownJson)
    }

    val routeSubtitle = listOfNotNull(
        trip.startLocationName?.takeIf { it.isNotBlank() },
        trip.endLocationName?.takeIf { it.isNotBlank() }
    ).takeIf { it.isNotEmpty() }?.joinToString(" → ") ?: dateFormat.format(Date(trip.startTimestamp))

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas)
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        CockpitPageHeader(
            title = "Ride Summary",
            subtitle = routeSubtitle
        )

        if (trip.startLocationName != null || trip.endLocationName != null) {
            Text(
                text = dateFormat.format(Date(trip.startTimestamp)),
                color = colors.dimInk,
                fontSize = 11.sp
            )
            Spacer(modifier = Modifier.height(10.dp))
        }

        // ── A. Route Map Card ───────────────────────────────────────
        CockpitCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "ROUTE",
                    color = colors.accent,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.4.sp
                )
                if (gpsPoints.size >= 2) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(colors.canvas)
                            .border(0.75.dp, colors.hairlineBorder, RoundedCornerShape(8.dp))
                            .padding(2.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        MapToggleChip(
                            label = if (isOnline) "Live Map" else "OSM (Offline)",
                            selected = isOsmSelected,
                            onClick = { viewModel.setRouteMapPreference(RouteMapPreference.OSM_MAP) }
                        )
                        MapToggleChip(
                            label = "Speed Trace",
                            selected = !isOsmSelected,
                            onClick = { viewModel.setRouteMapPreference(RouteMapPreference.SPEED_TRACE) }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            if (gpsPoints.size >= 2) {
                val glassEnv = LocalLiquidGlassEnv.current
                val useMapBackdrop = glassEnv.effectiveMode != LiquidGlassMode.OFF && isGlassSupported()
                val mapBackdropDraw: androidx.compose.ui.graphics.drawscope.ContentDrawScope.() -> Unit =
                    remember(colors.surfaceVariant) {
                        {
                            drawRect(colors.surfaceVariant)
                            drawContent()
                        }
                    }
                val mapBackdrop = rememberLayerBackdrop(onDraw = mapBackdropDraw)

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(195.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(role = Role.Button) { isRouteExpanded = true }
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .then(if (useMapBackdrop) Modifier.layerBackdrop(mapBackdrop) else Modifier)
                    ) {
                        if (showLiveOsmMap) {
                            OsmRouteMap(
                                points = gpsPoints,
                                lineColorArgb = colors.accent.toArgb(),
                                interactive = false,
                                modifier = Modifier.fillMaxSize()
                            )
                            // Intercept touch inside preview card so AndroidView never blocks click or vertical scroll
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clickable(role = Role.Button) { isRouteExpanded = true }
                            )
                        } else {
                            GpsTraceCanvas(
                                points = gpsPoints,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }

                    if (!isOnline && isOsmSelected) {
                        Surface(
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(8.dp),
                            color = colors.surface.copy(alpha = 0.90f),
                            shape = RoundedCornerShape(8.dp),
                            border = androidx.compose.foundation.BorderStroke(
                                0.75.dp,
                                colors.warn.copy(alpha = 0.55f)
                            )
                        ) {
                            Text(
                                text = "Offline · Showing Trace",
                                color = colors.warn,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }

                    Surface(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(8.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(role = Role.Button) { isRouteExpanded = true },
                        color = colors.surface.copy(alpha = 0.90f),
                        shape = RoundedCornerShape(8.dp),
                        border = androidx.compose.foundation.BorderStroke(
                            0.75.dp,
                            colors.accent.copy(alpha = 0.45f)
                        )
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = MotoIcons.Expand,
                                contentDescription = "Open interactive route viewer",
                                tint = colors.accent,
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                text = "Expand",
                                color = colors.ink,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    // Floating Liquid Glass Stat Bar refracting live route map / GPS trace underneath
                    LiquidGlassBox(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        cornerRadius = 14.dp,
                        borderColor = colors.accent.copy(alpha = 0.42f),
                        surfaceAlpha = if (colors.isDaylight) 0.58f else 0.52f,
                        backdropBlur = true,
                        backdrop = if (useMapBackdrop) mapBackdrop else null
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 7.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            MapOverlayStat("DIST", "%.1f km".format(trip.totalDistanceKm))
                            MapOverlayStat("AVG", "%.0f km/h".format(trip.averageSpeedKmh))
                            MapOverlayStat("MAX LEAN", "%.1f°".format(trip.maxLeanAngleDeg))
                        }
                    }
                }
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(100.dp)
                        .background(colors.surfaceVariant, RoundedCornerShape(10.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "GPS route trace unavailable for this ride",
                        color = colors.dimInk,
                        fontSize = 13.sp
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // ── B. Key Stats Card ───────────────────────────────────────
        CockpitCard(modifier = Modifier.fillMaxWidth()) {
            val durationMs = max(0L, trip.endTimestamp - trip.startTimestamp)
            val hours = (durationMs / 3600000).toInt()
            val minutes = ((durationMs % 3600000) / 60000).toInt()
            val durationStr = if (hours > 0) "${hours}h ${minutes}m" else "${minutes}m"

            Text(
                text = "KEY METRICS",
                color = colors.accent,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.4.sp
            )
            Spacer(modifier = Modifier.height(12.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                StatItem("Distance", "%.1f".format(trip.totalDistanceKm), "km")
                StatItem("Duration", durationStr, "")
                StatItem("Avg Speed", "%.0f".format(trip.averageSpeedKmh), "km/h")
            }
            Spacer(modifier = Modifier.height(12.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                StatItem("Max Speed", "%.0f".format(trip.maxSpeedKmh), "km/h")
                StatItem("Mileage", "%.1f".format(trip.averageMileageKmL), "km/L")
                StatItem("Fuel Used", "%.2f".format(trip.totalFuelConsumedL), "L")
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // ── C. Performance & Dynamics Card ──────────────────────────
        CockpitCard(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "CHASSIS & POWER PEAKS",
                color = colors.accent,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.4.sp
            )
            Spacer(modifier = Modifier.height(12.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                StatItem("Peak Power", "%.1f".format(trip.peakPowerKw), "kW")
                StatItem("Peak Torque", "%.1f".format(trip.peakTorqueNm), "Nm")
                StatItem("Max Lean", "%.1f°".format(trip.maxLeanAngleDeg), "")
            }
            Spacer(modifier = Modifier.height(12.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                StatItem("Max Brake", "%.2f".format(trip.maxBrakingG), "g")
                StatItem("Max Corner", "%.2f".format(trip.maxLateralG), "g")
                val maxCoolant = samples.maxOfOrNull { it.coolantTempC } ?: 0
                StatItem(
                    label = "Max Coolant",
                    value = if (samples.isNotEmpty()) "$maxCoolant" else "--",
                    unit = "°C",
                    valueColor = when {
                        samples.isEmpty() -> colors.dimInk
                        maxCoolant > 105 -> colors.danger
                        maxCoolant > 90 -> colors.warn
                        else -> colors.secondary
                    }
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // ── D. 4-Dimension Rider Rating Card ────────────────────────
        CockpitCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "RIDER RATING",
                    color = colors.accent,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.4.sp
                )
                Text(
                    text = "View Trends →",
                    color = colors.accent,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.clickable(onClick = onNavigateToRiderTrends)
                )
            }
            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AggressionGauge(
                    score = trip.riderAggressionScore,
                    modifier = Modifier.size(96.dp)
                )

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (breakdown != null) {
                        ScoreAxisBar("Smoothness", breakdown.smoothnessScore, colors.accent)
                        ScoreAxisBar("RPM & Warm-Up", breakdown.disciplineScore, colors.secondary)
                        ScoreAxisBar("Cornering Safety", breakdown.corneringScore, colors.warn)
                        ScoreAxisBar("Fuel & Care", breakdown.efficiencyCareScore, colors.accent)
                    } else {
                        RiderStatRow("Max Lean", "%.1f°".format(trip.maxLeanAngleDeg))
                        RiderStatRow("Hard Brakes", countHardBraking(samples).toString())
                        RiderStatRow(
                            "Band",
                            when {
                                trip.riderAggressionScore >= 85f -> "Precision"
                                trip.riderAggressionScore >= 65f -> "Balanced"
                                else -> "Spirited"
                            }
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // ── E. Action Buttons ───────────────────────────────────────
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = { viewModel.exportGpx() },
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text("GPX", color = colors.accent, fontWeight = FontWeight.Bold)
            }
            OutlinedButton(
                onClick = { viewModel.exportCsv() },
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text("CSV", color = colors.accent, fontWeight = FontWeight.Bold)
            }
            OutlinedButton(
                onClick = { viewModel.shareSummary() },
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text("Share", color = colors.accent, fontWeight = FontWeight.Bold)
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Button(
            onClick = onDismiss,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = colors.accent,
                contentColor = colors.canvas
            ),
            shape = RoundedCornerShape(12.dp)
        ) {
            Text("Done", fontWeight = FontWeight.Bold)
        }

        Spacer(modifier = Modifier.height(64.dp))
    }

    if (isRouteExpanded && gpsPoints.size >= 2) {
        ExpandedRouteViewerDialog(
            trip = trip,
            gpsPoints = gpsPoints,
            routeSubtitle = routeSubtitle,
            isOnline = isOnline,
            isOsmSelected = isOsmSelected,
            onSelectOsm = { viewModel.setRouteMapPreference(RouteMapPreference.OSM_MAP) },
            onSelectTrace = { viewModel.setRouteMapPreference(RouteMapPreference.SPEED_TRACE) },
            onDismiss = { isRouteExpanded = false }
        )
    }
}

@Composable
private fun OsmRouteMap(
    points: List<TelemetrySampleEntity>,
    lineColorArgb: Int,
    modifier: Modifier = Modifier,
    interactive: Boolean = true,
    onMapReady: ((MapView, BoundingBox?) -> Unit)? = null
) {
    val context = LocalContext.current
    val geoPoints = remember(points) {
        points.mapNotNull { sample ->
            val lat = sample.latitude
            val lon = sample.longitude
            if (lat != null && lon != null) GeoPoint(lat, lon) else null
        }
    }
    val peakSample = remember(points) {
        val idx = RouteViewportMath.findPeakSpeedIndex(points)
        if (idx >= 0) points[idx] else null
    }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            val config = Configuration.getInstance()
            config.userAgentValue = ctx.packageName
            config.osmdroidBasePath = File(ctx.cacheDir, "osmdroid")
            config.osmdroidTileCache = File(ctx.cacheDir, "osmdroid/tiles")

            MapView(ctx).apply {
                setTileSource(TileSourceFactory.MAPNIK)
                setTilesScaledToDpi(true)
                zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
                setMultiTouchControls(interactive)
                isClickable = interactive
                isFocusable = interactive
                onResume()

                val polyline = Polyline().apply {
                    outlinePaint.color = lineColorArgb
                    outlinePaint.strokeWidth = if (interactive) 10f else 8f
                    outlinePaint.isAntiAlias = true
                    setPoints(geoPoints)
                }
                overlays.add(polyline)

                var routeBox: BoundingBox? = null
                if (geoPoints.isNotEmpty()) {
                    val startMarker = Marker(this).apply {
                        position = geoPoints.first()
                        title = "Start"
                        setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                    }
                    overlays.add(startMarker)

                    val peakLat = peakSample?.latitude
                    val peakLon = peakSample?.longitude
                    if (interactive && peakLat != null && peakLon != null && peakSample.speedKmh > 0) {
                        val peakMarker = Marker(this).apply {
                            position = GeoPoint(peakLat, peakLon)
                            title = "Peak Speed: ${peakSample.speedKmh} km/h"
                            snippet = "${peakSample.rpm} RPM"
                            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                        }
                        overlays.add(peakMarker)
                    }

                    val endMarker = Marker(this).apply {
                        position = geoPoints.last()
                        title = "Finish"
                        setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                    }
                    overlays.add(endMarker)

                    val rawBox = BoundingBox.fromGeoPoints(geoPoints)
                    routeBox = rawBox
                    val paddingPx = if (interactive) 110 else 56
                    val scaleFactor = if (interactive) 1.35 else 1.45
                    post {
                        zoomToBoundingBox(rawBox.increaseByScale(scaleFactor.toFloat()), false, paddingPx)
                    }
                }
                onMapReady?.invoke(this, routeBox)
            }
        },
        onRelease = { mapView ->
            mapView.onPause()
            mapView.onDetach()
        }
    )
}

@Composable
private fun MapOverlayStat(label: String, value: String) {
    val colors = LocalCockpitColors.current
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text = label, color = colors.subInk, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp)
        Text(
            text = value,
            color = colors.ink,
            style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.ExtraBold).tabular()
        )
    }
}

@Composable
private fun MapToggleChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val colors = LocalCockpitColors.current
    Text(
        text = label,
        color = if (selected) colors.canvas else colors.subInk,
        fontSize = 10.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(if (selected) colors.accent else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp)
    )
}

@Composable
private fun ScoreAxisBar(label: String, value: Float, color: Color) {
    val colors = LocalCockpitColors.current
    Column {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(text = label, color = colors.subInk, fontSize = 10.sp)
            Text(
                text = "%.1f/25".format(value),
                color = colors.ink,
                style = TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Bold).tabular()
            )
        }
        Spacer(modifier = Modifier.height(2.dp))
        LinearProgressIndicator(
            progress = { (value / 25f).coerceIn(0f, 1f) },
            modifier = Modifier
                .fillMaxWidth()
                .height(5.dp)
                .clip(RoundedCornerShape(3.dp)),
            color = color,
            trackColor = colors.surfaceVariant,
            strokeCap = StrokeCap.Round
        )
    }
}

@Composable
private fun StatItem(
    label: String,
    value: String,
    unit: String,
    valueColor: Color? = null
) {
    val colors = LocalCockpitColors.current
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            color = valueColor ?: colors.ink,
            style = TextStyle(fontSize = 21.sp, fontWeight = FontWeight.Bold).tabular()
        )
        if (unit.isNotEmpty()) {
            Text(text = unit, color = colors.dimInk, fontSize = 10.sp)
        }
        Text(text = label, color = colors.subInk, fontSize = 11.sp)
    }
}

@Composable
private fun RiderStatRow(
    label: String,
    value: String,
    valueColor: Color? = null
) {
    val colors = LocalCockpitColors.current
    Row(
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(text = label, color = colors.dimInk, fontSize = 12.sp)
        Text(
            text = value,
            color = valueColor ?: colors.ink,
            style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Bold).tabular()
        )
    }
}

@Composable
private fun AggressionGauge(score: Float, modifier: Modifier = Modifier) {
    val colors = LocalCockpitColors.current
    val sweepAngle = (score.coerceIn(0f, 100f) / 100f) * 240f
    val gaugeColor = when {
        score >= 85f -> colors.secondary
        score >= 65f -> colors.warn
        else -> colors.danger
    }

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokeWidth = 10f
            val radius = (size.minDimension - strokeWidth) / 2
            val topLeft = Offset((size.width - radius * 2) / 2, (size.height - radius * 2) / 2)
            val arcSize = androidx.compose.ui.geometry.Size(radius * 2, radius * 2)

            drawArc(
                color = colors.surfaceVariant,
                startAngle = 150f,
                sweepAngle = 240f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
            )

            drawArc(
                color = gaugeColor,
                startAngle = 150f,
                sweepAngle = sweepAngle,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
            )
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "%.0f".format(score),
                color = gaugeColor,
                style = TextStyle(fontSize = 26.sp, fontWeight = FontWeight.Black).tabular()
            )
            Text(
                text = "RATING",
                color = colors.dimInk,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun ExpandedRouteViewerDialog(
    trip: com.motocortex.data.local.entity.TripSummaryEntity,
    gpsPoints: List<TelemetrySampleEntity>,
    routeSubtitle: String,
    isOnline: Boolean,
    isOsmSelected: Boolean,
    onSelectOsm: () -> Unit,
    onSelectTrace: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LocalCockpitColors.current
    val showLiveOsm = isOsmSelected && isOnline
    val durationMs = max(0L, trip.endTimestamp - trip.startTimestamp)
    val durationMin = (durationMs / 60000L).toInt()
    val durationSec = ((durationMs % 60000L) / 1000L).toInt()
    val durationStr = if (durationMin > 0) "${durationMin}m ${durationSec}s" else "${durationSec}s"

    var traceZoom by rememberSaveable { mutableFloatStateOf(1f) }
    var tracePanX by rememberSaveable { mutableFloatStateOf(0f) }
    var tracePanY by rememberSaveable { mutableFloatStateOf(0f) }
    var viewportSize by remember { mutableStateOf(IntSize.Zero) }
    var osmMapRef by remember { mutableStateOf<MapView?>(null) }
    var osmBoundsRef by remember { mutableStateOf<BoundingBox?>(null) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = colors.canvas
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .onSizeChanged { viewportSize = it }
            ) {
                if (showLiveOsm) {
                    OsmRouteMap(
                        points = gpsPoints,
                        lineColorArgb = colors.accent.toArgb(),
                        interactive = true,
                        onMapReady = { map, bounds ->
                            osmMapRef = map
                            osmBoundsRef = bounds
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    GpsTraceCanvas(
                        points = gpsPoints,
                        zoom = traceZoom,
                        panX = tracePanX,
                        panY = tracePanY,
                        showGridAndLabels = true,
                        interactive = true,
                        onTransform = { centroid, panChange, zoomChange ->
                            val w = viewportSize.width.toFloat().coerceAtLeast(1f)
                            val h = viewportSize.height.toFloat().coerceAtLeast(1f)
                            val updated = RouteViewportMath.updateTransform(
                                currentZoom = traceZoom,
                                currentPanX = tracePanX,
                                currentPanY = tracePanY,
                                zoomFactor = zoomChange,
                                panDeltaX = panChange.x,
                                panDeltaY = panChange.y,
                                focalX = centroid.x,
                                focalY = centroid.y,
                                viewportWidth = w,
                                viewportHeight = h
                            )
                            traceZoom = updated.zoom
                            tracePanX = updated.panX
                            tracePanY = updated.panY
                        },
                        onDoubleTap = { tapOffset ->
                            val w = viewportSize.width.toFloat().coerceAtLeast(1f)
                            val h = viewportSize.height.toFloat().coerceAtLeast(1f)
                            if (traceZoom >= 2f) {
                                traceZoom = 1f
                                tracePanX = 0f
                                tracePanY = 0f
                            } else {
                                val updated = RouteViewportMath.updateTransform(
                                    currentZoom = traceZoom,
                                    currentPanX = tracePanX,
                                    currentPanY = tracePanY,
                                    zoomFactor = 3.2f / traceZoom,
                                    panDeltaX = 0f,
                                    panDeltaY = 0f,
                                    focalX = tapOffset.x,
                                    focalY = tapOffset.y,
                                    viewportWidth = w,
                                    viewportHeight = h
                                )
                                traceZoom = updated.zoom
                                tracePanX = updated.panX
                                tracePanY = updated.panY
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                }

                // ── Top Floating Bar ─────────────────────────────────
                Column(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .systemBarsPadding()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        color = colors.surface.copy(alpha = 0.92f),
                        shape = RoundedCornerShape(16.dp),
                        border = androidx.compose.foundation.BorderStroke(
                            1.dp,
                            colors.accent.copy(alpha = 0.35f)
                        ),
                        shadowElevation = 6.dp
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "ROUTE INSPECTOR",
                                        color = colors.accent,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = 1.4.sp
                                    )
                                    Text(
                                        text = routeSubtitle,
                                        color = colors.ink,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Surface(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .clickable(role = Role.Button, onClick = onDismiss),
                                    color = colors.surfaceVariant,
                                    shape = CircleShape,
                                    border = androidx.compose.foundation.BorderStroke(
                                        1.dp,
                                        colors.hairlineBorder
                                    )
                                ) {
                                    Text(
                                        text = "✕",
                                        color = colors.ink,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(colors.canvas)
                                        .border(0.75.dp, colors.hairlineBorder, RoundedCornerShape(8.dp))
                                        .padding(2.dp),
                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    MapToggleChip(
                                        label = if (isOnline) "Live Map" else "OSM (Offline)",
                                        selected = isOsmSelected,
                                        onClick = onSelectOsm
                                    )
                                    MapToggleChip(
                                        label = "Speed Trace",
                                        selected = !isOsmSelected,
                                        onClick = onSelectTrace
                                    )
                                }

                                Text(
                                    text = if (showLiveOsm) {
                                        "Pinch & drag map"
                                    } else {
                                        "Pinch, drag or double-tap · %.1f×".format(traceZoom)
                                    },
                                    color = colors.subInk,
                                    style = TextStyle(fontSize = 10.sp).tabular()
                                )
                            }
                        }
                    }

                    if (!isOnline && isOsmSelected) {
                        Surface(
                            color = colors.surface.copy(alpha = 0.92f),
                            shape = RoundedCornerShape(10.dp),
                            border = androidx.compose.foundation.BorderStroke(
                                0.75.dp,
                                colors.warn.copy(alpha = 0.55f)
                            )
                        ) {
                            Text(
                                text = "Internet offline — OSM tiles unavailable. Displaying interactive GPS Speed Trace.",
                                color = colors.warn,
                                fontSize = 11.sp,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }
                }

                // ── Right-Edge Floating Zoom Controls (+ / − / Fit) ──
                Surface(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = 12.dp),
                    color = colors.surface.copy(alpha = 0.92f),
                    shape = RoundedCornerShape(14.dp),
                    border = androidx.compose.foundation.BorderStroke(
                        1.dp,
                        colors.accent.copy(alpha = 0.35f)
                    ),
                    shadowElevation = 6.dp
                ) {
                    Column(
                        modifier = Modifier.padding(4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        ZoomControlButton(
                            label = "+",
                            onClick = {
                                if (showLiveOsm) {
                                    osmMapRef?.controller?.zoomIn()
                                } else {
                                    val w = viewportSize.width.toFloat().coerceAtLeast(1f)
                                    val h = viewportSize.height.toFloat().coerceAtLeast(1f)
                                    val updated = RouteViewportMath.updateTransform(
                                        currentZoom = traceZoom,
                                        currentPanX = tracePanX,
                                        currentPanY = tracePanY,
                                        zoomFactor = 1.45f,
                                        panDeltaX = 0f,
                                        panDeltaY = 0f,
                                        focalX = w * 0.5f,
                                        focalY = h * 0.5f,
                                        viewportWidth = w,
                                        viewportHeight = h
                                    )
                                    traceZoom = updated.zoom
                                    tracePanX = updated.panX
                                    tracePanY = updated.panY
                                }
                            }
                        )
                        ZoomControlButton(
                            label = "−",
                            onClick = {
                                if (showLiveOsm) {
                                    osmMapRef?.controller?.zoomOut()
                                } else {
                                    val w = viewportSize.width.toFloat().coerceAtLeast(1f)
                                    val h = viewportSize.height.toFloat().coerceAtLeast(1f)
                                    val updated = RouteViewportMath.updateTransform(
                                        currentZoom = traceZoom,
                                        currentPanX = tracePanX,
                                        currentPanY = tracePanY,
                                        zoomFactor = 1f / 1.45f,
                                        panDeltaX = 0f,
                                        panDeltaY = 0f,
                                        focalX = w * 0.5f,
                                        focalY = h * 0.5f,
                                        viewportWidth = w,
                                        viewportHeight = h
                                    )
                                    traceZoom = updated.zoom
                                    tracePanX = updated.panX
                                    tracePanY = updated.panY
                                }
                            }
                        )
                        ZoomControlButton(
                            label = "Fit",
                            onClick = {
                                if (showLiveOsm) {
                                    val map = osmMapRef
                                    val box = osmBoundsRef
                                    if (map != null && box != null) {
                                        map.zoomToBoundingBox(box.increaseByScale(1.35f), true, 110)
                                    }
                                } else {
                                    traceZoom = 1f
                                    tracePanX = 0f
                                    tracePanY = 0f
                                }
                            }
                        )
                    }
                }

                // ── Bottom Floating Legend + Route Stats Bar ─────────
                val bottomSysPad = WindowInsets.systemBars.asPaddingValues().calculateBottomPadding()
                Surface(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 12.dp, bottom = bottomSysPad + 10.dp),
                    color = colors.surface.copy(alpha = 0.92f),
                    shape = RoundedCornerShape(16.dp),
                    border = androidx.compose.foundation.BorderStroke(
                        1.dp,
                        colors.accent.copy(alpha = 0.35f)
                    ),
                    shadowElevation = 6.dp
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (showLiveOsm) {
                                LegendDot(colors.secondary, "Start / End")
                                LegendDot(Color(0xFF38BDF8), "Peak")
                                LegendDot(colors.accent, "Route")
                            } else {
                                LegendDot(colors.secondary, "≤35")
                                LegendDot(colors.warn, "35–65")
                                LegendDot(colors.danger, ">65")
                                LegendDot(Color(0xFF38BDF8), "Peak")
                                LegendDot(colors.danger, "End")
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            MapOverlayStat("DIST", "%.2f km".format(trip.totalDistanceKm))
                            MapOverlayStat("TIME", durationStr)
                            MapOverlayStat("AVG", "%.0f km/h".format(trip.averageSpeedKmh))
                            MapOverlayStat("MAX", "%.0f km/h".format(trip.maxSpeedKmh))
                            MapOverlayStat(
                                "LEAN",
                                "%.1f°".format(trip.maxLeanAngleDeg)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ZoomControlButton(
    label: String,
    onClick: () -> Unit
) {
    val colors = LocalCockpitColors.current
    Surface(
        modifier = Modifier
            .size(width = 42.dp, height = 38.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(role = Role.Button, onClick = onClick),
        color = colors.surfaceVariant,
        shape = RoundedCornerShape(10.dp),
        border = androidx.compose.foundation.BorderStroke(0.75.dp, colors.hairlineBorder)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label,
                color = colors.ink,
                fontSize = if (label.length > 1) 11.sp else 18.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun LegendDot(color: Color, label: String) {
    val colors = LocalCockpitColors.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color)
        )
        Text(
            text = label,
            color = colors.subInk,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun GpsTraceCanvas(
    points: List<TelemetrySampleEntity>,
    modifier: Modifier = Modifier,
    zoom: Float = 1f,
    panX: Float = 0f,
    panY: Float = 0f,
    showGridAndLabels: Boolean = false,
    interactive: Boolean = false,
    onTransform: ((centroid: Offset, panChange: Offset, zoomChange: Float) -> Unit)? = null,
    onDoubleTap: ((Offset) -> Unit)? = null
) {
    val colors = LocalCockpitColors.current
    val bounds = remember(points) { RouteViewportMath.computeBounds(points) } ?: return
    val peakIndex = remember(points) { RouteViewportMath.findPeakSpeedIndex(points) }
    val textMeasurer = rememberTextMeasurer()

    val gestureMod = if (interactive) {
        Modifier
            .pointerInput(points) {
                detectTransformGestures { centroid, pan, gestureZoom, _ ->
                    onTransform?.invoke(centroid, pan, gestureZoom)
                }
            }
            .pointerInput(points) {
                detectTapGestures(
                    onDoubleTap = { offset -> onDoubleTap?.invoke(offset) }
                )
            }
    } else {
        Modifier
    }

    Canvas(
        modifier = modifier
            .clip(RoundedCornerShape(if (interactive) 0.dp else 10.dp))
            .background(colors.canvas)
            .then(
                if (interactive) Modifier else Modifier.border(
                    0.75.dp,
                    colors.hairlineBorder,
                    RoundedCornerShape(10.dp)
                )
            )
            .then(gestureMod)
    ) {
        val basePadding = if (showGridAndLabels) {
            minOf(size.width, size.height) * 0.14f
        } else {
            24f
        }

        fun screenPoint(lat: Double, lon: Double): Offset {
            val base = RouteViewportMath.projectBase(
                lat = lat,
                lon = lon,
                bounds = bounds,
                width = size.width,
                height = size.height,
                padding = basePadding
            )
            val transformed = RouteViewportMath.applyTransformToScreen(
                baseX = base.baseX,
                baseY = base.baseY,
                viewportWidth = size.width,
                viewportHeight = size.height,
                zoom = zoom,
                panX = panX,
                panY = panY
            )
            return Offset(transformed.baseX, transformed.baseY)
        }

        if (showGridAndLabels) {
            val gridSteps = 5
            val gridColor = colors.hairlineBorder.copy(alpha = 0.55f)
            for (g in 0..gridSteps) {
                val frac = g / gridSteps.toFloat()
                val gx = size.width * 0.1f + frac * size.width * 0.8f
                val gy = size.height * 0.14f + frac * size.height * 0.72f
                val tStartX = size.width * 0.5f + (gx - size.width * 0.5f) * zoom + panX
                val tStartY = size.height * 0.5f + (gy - size.height * 0.5f) * zoom + panY
                drawLine(gridColor, Offset(tStartX, 0f), Offset(tStartX, size.height), strokeWidth = 1f)
                drawLine(gridColor, Offset(0f, tStartY), Offset(size.width, tStartY), strokeWidth = 1f)
            }
        }

        val strokePx = if (interactive) {
            (7.5f / zoom.pow(0.45f)).coerceIn(2.5f, 8f)
        } else {
            5f
        }

        for (i in 1 until points.size) {
            val p1 = points[i - 1]
            val p2 = points[i]
            val lat1 = p1.latitude
            val lon1 = p1.longitude
            val lat2 = p2.latitude
            val lon2 = p2.longitude
            if (lat1 != null && lon1 != null && lat2 != null && lon2 != null) {
                val speed = p2.speedKmh
                val lineColor = when {
                    speed > 65 -> colors.danger
                    speed > 35 -> colors.warn
                    else -> colors.secondary
                }
                drawLine(
                    color = lineColor,
                    start = screenPoint(lat1, lon1),
                    end = screenPoint(lat2, lon2),
                    strokeWidth = strokePx,
                    cap = StrokeCap.Round
                )
            }
        }

        val dotRadius = if (interactive) 9f else 7f
        val start = points.first()
        val end = points.last()
        val startOffset = if (start.latitude != null && start.longitude != null) {
            screenPoint(start.latitude!!, start.longitude!!).also { pos ->
                drawCircle(color = colors.secondary, radius = dotRadius, center = pos)
                drawCircle(color = colors.canvas, radius = dotRadius * 0.42f, center = pos)
            }
        } else null

        val endOffset = if (end.latitude != null && end.longitude != null) {
            screenPoint(end.latitude!!, end.longitude!!).also { pos ->
                drawCircle(color = colors.danger, radius = dotRadius, center = pos)
                drawCircle(color = colors.canvas, radius = dotRadius * 0.42f, center = pos)
            }
        } else null

        val peakColor = Color(0xFF38BDF8)
        val peak = if (peakIndex in points.indices) points[peakIndex] else null
        val peakOffset = if (showGridAndLabels && peak?.latitude != null && peak.longitude != null && peak.speedKmh > 0) {
            screenPoint(peak.latitude!!, peak.longitude!!).also { pos ->
                drawCircle(color = peakColor, radius = dotRadius * 1.1f, center = pos)
                drawCircle(color = colors.canvas, radius = dotRadius * 0.45f, center = pos)
            }
        } else null

        if (showGridAndLabels) {
            val placedBoxes = mutableListOf<androidx.compose.ui.geometry.Rect>()
            fun drawTag(text: String, pos: Offset, accent: Color, preferredYOffsetPx: Float) {
                val layout = textMeasurer.measure(
                    text = text,
                    style = TextStyle(color = accent, fontSize = 10.sp, fontWeight = FontWeight.Bold).tabular()
                )
                val boxW = layout.size.width + 12f
                val boxH = layout.size.height + 6f
                // Keep clear of right zoom controls (~140px) and top/bottom floating bars
                val maxRight = (size.width - boxW - 140f).coerceAtLeast(16f)
                val minTop = 260f.coerceAtMost(size.height * 0.35f)
                val maxBottom = (size.height - boxH - 220f).coerceAtLeast(minTop + 10f)

                val tx = (pos.x - layout.size.width * 0.5f - 6f).coerceIn(16f, maxRight)
                var ty = (pos.y + preferredYOffsetPx - 3f).coerceIn(minTop, maxBottom)
                var candidate = androidx.compose.ui.geometry.Rect(tx, ty, tx + boxW, ty + boxH)
                if (placedBoxes.any { it.overlaps(candidate) }) {
                    val altTy = if (preferredYOffsetPx >= 0f) {
                        (pos.y - boxH - 14f).coerceIn(minTop, maxBottom)
                    } else {
                        (pos.y + 18f).coerceIn(minTop, maxBottom)
                    }
                    val altBox = androidx.compose.ui.geometry.Rect(tx, altTy, tx + boxW, altTy + boxH)
                    if (placedBoxes.none { it.overlaps(altBox) }) {
                        ty = altTy
                        candidate = altBox
                    } else {
                        ty = (ty + boxH + 6f).coerceIn(minTop, maxBottom)
                        candidate = androidx.compose.ui.geometry.Rect(tx, ty, tx + boxW, ty + boxH)
                    }
                }
                placedBoxes += candidate

                drawRoundRect(
                    color = colors.surface.copy(alpha = 0.92f),
                    topLeft = Offset(tx, ty),
                    size = androidx.compose.ui.geometry.Size(boxW, boxH),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(8f, 8f)
                )
                drawText(textLayoutResult = layout, topLeft = Offset(tx + 6f, ty + 3f))
            }

            startOffset?.let { drawTag("START", it, colors.secondary, -40f) }
            peakOffset?.let { if (peak != null) drawTag("MAX ${peak.speedKmh} km/h", it, peakColor, -38f) }
            endOffset?.let { drawTag("FINISH", it, colors.danger, 16f) }
        }
    }
}

private fun countHardBraking(samples: List<TelemetrySampleEntity>): Int {
    var count = 0
    for (i in 1 until samples.size) {
        val timeDelta = (samples[i].timestampMs - samples[i - 1].timestampMs) / 1000.0
        if (timeDelta > 0) {
            val speedDelta = (samples[i - 1].speedKmh - samples[i].speedKmh) / 3.6
            val gForce = speedDelta / timeDelta / 9.81
            if (gForce > 0.55) count++
        }
    }
    return count
}
