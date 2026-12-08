package com.motocortex.feature.trip

import android.graphics.Color as AndroidColor
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.navigation.compose.hiltViewModel
import com.motocortex.data.local.entity.TelemetrySampleEntity
import com.motocortex.domain.trip.RiderScoreBreakdown
import com.motocortex.ui.components.CockpitCard
import com.motocortex.ui.components.CockpitPageHeader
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
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max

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
    var useOsmMap by remember(isOnline) { mutableStateOf(isOnline) }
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
                            label = if (isOnline) "Live Map" else "OSM Map",
                            selected = useOsmMap,
                            onClick = { useOsmMap = true }
                        )
                        MapToggleChip(
                            label = "Speed Trace",
                            selected = !useOsmMap,
                            onClick = { useOsmMap = false }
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
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .then(if (useMapBackdrop) Modifier.layerBackdrop(mapBackdrop) else Modifier)
                    ) {
                        if (useOsmMap && isOnline) {
                            OsmRouteMap(
                                points = gpsPoints,
                                lineColorArgb = colors.accent.toArgb(),
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            GpsTraceCanvas(
                                points = gpsPoints,
                                modifier = Modifier.fillMaxSize()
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
                        surfaceAlpha = if (colors.isDaylight) 0.52f else 0.44f,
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
}

@Composable
private fun OsmRouteMap(
    points: List<TelemetrySampleEntity>,
    lineColorArgb: Int,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val geoPoints = remember(points) {
        points.mapNotNull { sample ->
            val lat = sample.latitude
            val lon = sample.longitude
            if (lat != null && lon != null) GeoPoint(lat, lon) else null
        }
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
                setMultiTouchControls(true)
                onResume()

                val polyline = Polyline().apply {
                    outlinePaint.color = lineColorArgb
                    outlinePaint.strokeWidth = 9f
                    setPoints(geoPoints)
                }
                overlays.add(polyline)

                if (geoPoints.isNotEmpty()) {
                    val startMarker = Marker(this).apply {
                        position = geoPoints.first()
                        title = "Start"
                        setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                    }
                    val endMarker = Marker(this).apply {
                        position = geoPoints.last()
                        title = "Finish"
                        setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                    }
                    overlays.add(startMarker)
                    overlays.add(endMarker)

                    val box = BoundingBox.fromGeoPoints(geoPoints)
                    post {
                        zoomToBoundingBox(box.increaseByScale(1.5f), false, 64)
                    }
                }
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
private fun GpsTraceCanvas(
    points: List<TelemetrySampleEntity>,
    modifier: Modifier = Modifier
) {
    val colors = LocalCockpitColors.current
    val lats = points.mapNotNull { it.latitude }
    val lons = points.mapNotNull { it.longitude }
    if (lats.isEmpty() || lons.isEmpty()) return

    val minLat = lats.min()
    val maxLat = lats.max()
    val minLon = lons.min()
    val maxLon = lons.max()

    Canvas(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(colors.canvas)
            .border(0.75.dp, colors.hairlineBorder, RoundedCornerShape(10.dp))
    ) {
        val padding = 24f
        val drawWidth = size.width - padding * 2
        val drawHeight = size.height - padding * 2
        val latRange = max(maxLat - minLat, 0.0001)
        val lonRange = max(maxLon - minLon, 0.0001)

        fun mapX(lon: Double): Float = (padding + ((lon - minLon) / lonRange * drawWidth)).toFloat()
        fun mapY(lat: Double): Float = (padding + ((maxLat - lat) / latRange * drawHeight)).toFloat()

        for (i in 1 until points.size) {
            val p1 = points[i - 1]
            val p2 = points[i]
            if (p1.latitude != null && p1.longitude != null && p2.latitude != null && p2.longitude != null) {
                val speed = p2.speedKmh
                val lineColor = when {
                    speed > 65 -> colors.danger
                    speed > 35 -> colors.warn
                    else -> colors.secondary
                }
                drawLine(
                    color = lineColor,
                    start = Offset(mapX(p1.longitude!!), mapY(p1.latitude!!)),
                    end = Offset(mapX(p2.longitude!!), mapY(p2.latitude!!)),
                    strokeWidth = 5f,
                    cap = StrokeCap.Round
                )
            }
        }

        val start = points.first()
        val end = points.last()
        if (start.latitude != null && start.longitude != null) {
            drawCircle(
                color = colors.secondary,
                radius = 7f,
                center = Offset(mapX(start.longitude!!), mapY(start.latitude!!))
            )
        }
        if (end.latitude != null && end.longitude != null) {
            drawCircle(
                color = colors.danger,
                radius = 7f,
                center = Offset(mapX(end.longitude!!), mapY(end.latitude!!))
            )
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
