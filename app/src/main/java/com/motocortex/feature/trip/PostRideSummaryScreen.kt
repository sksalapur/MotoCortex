package com.motocortex.feature.trip

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.motocortex.data.local.entity.TelemetrySampleEntity
import com.motocortex.data.local.entity.TripSummaryEntity
import com.motocortex.ui.theme.DarkBackground
import com.motocortex.ui.theme.PrimaryCyan
import com.motocortex.ui.theme.StatusAmber
import com.motocortex.ui.theme.StatusGreen
import com.motocortex.ui.theme.StatusRed
import com.motocortex.ui.theme.SurfaceDark
import com.motocortex.ui.theme.SurfaceVariantDark
import com.motocortex.ui.theme.TextDim
import com.motocortex.ui.theme.TextPrimary
import com.motocortex.ui.theme.TextSecondary
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Post-Ride Summary screen with card-based layout:
 * A. Route Map (Canvas GPS trace)
 * B. Key Stats (2x3 grid)
 * C. Engine Health
 * D. Rider Profile (aggression gauge)
 * E. Share/Export buttons
 */
@Composable
fun PostRideSummaryScreen(
    onDismiss: () -> Unit,
    viewModel: PostRideSummaryViewModel = hiltViewModel()
) {
    val summary by viewModel.summary.collectAsState()
    val samples by viewModel.samples.collectAsState()

    if (summary == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(DarkBackground),
            contentAlignment = Alignment.Center
        ) {
            CircularProgressIndicator(color = PrimaryCyan)
        }
        return
    }

    val trip = summary!!
    val dateFormat = SimpleDateFormat("MMM dd, yyyy • HH:mm", Locale.getDefault())

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DarkBackground)
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        // ── Header ──────────────────────────────────────────────────
        Text(
            text = "Ride Summary",
            color = TextPrimary,
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = dateFormat.format(Date(trip.startTimestamp)),
            color = TextSecondary,
            fontSize = 13.sp
        )

        Spacer(modifier = Modifier.height(16.dp))

        // ═══════════════════════════════════════════════════════════
        // A. Route Map Card
        // ═══════════════════════════════════════════════════════════
        SummaryCard(title = "Route") {
            val gpsPoints = samples.filter { it.latitude != null && it.longitude != null }
            if (gpsPoints.size >= 2) {
                GpsTraceCanvas(
                    points = gpsPoints,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(160.dp)
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(100.dp)
                        .background(SurfaceVariantDark, RoundedCornerShape(8.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "GPS data unavailable",
                        color = TextDim,
                        fontSize = 13.sp
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // ═══════════════════════════════════════════════════════════
        // B. Key Stats Card
        // ═══════════════════════════════════════════════════════════
        SummaryCard(title = "Key Stats") {
            val durationMs = max(0L, trip.endTimestamp - trip.startTimestamp)
            val hours = (durationMs / 3600000).toInt()
            val minutes = ((durationMs % 3600000) / 60000).toInt()
            val durationStr = if (hours > 0) "${hours}h ${minutes}m" else "${minutes}m"

            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    StatItem("Distance", String.format("%.1f", trip.totalDistanceKm), "km")
                    StatItem("Duration", durationStr, "")
                    StatItem("Avg Speed", String.format("%.0f", trip.averageSpeedKmh), "km/h")
                }
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    StatItem("Max Speed", String.format("%.0f", trip.maxSpeedKmh), "km/h")
                    StatItem("Mileage", String.format("%.1f", trip.averageMileageKmL), "km/L")
                    StatItem("Fuel Used", String.format("%.2f", trip.totalFuelConsumedL), "L")
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // ═══════════════════════════════════════════════════════════
        // C. Engine Health Card
        // ═══════════════════════════════════════════════════════════
        SummaryCard(title = "Engine Health") {
            val maxCoolant = samples.maxOfOrNull { it.coolantTempC } ?: 0
            val avgLoadValue = if (samples.isNotEmpty()) {
                String.format("%.0f", samples.map { it.engineLoadPct.toDouble() }.average())
            } else {
                "--"
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                StatItem(
                    label = "Max Coolant",
                    value = if (samples.isNotEmpty()) "$maxCoolant" else "--",
                    unit = "°C",
                    valueColor = when {
                        samples.isEmpty() -> TextDim
                        maxCoolant > 105 -> StatusRed
                        maxCoolant > 90 -> StatusAmber
                        else -> StatusGreen
                    }
                )
                StatItem(
                    label = "Avg Load",
                    value = avgLoadValue,
                    unit = "%"
                )
                StatItem(
                    label = "Max RPM",
                    value = if (samples.isNotEmpty()) "${samples.maxOf { it.rpm }}" else "--",
                    unit = "rpm"
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // ═══════════════════════════════════════════════════════════
        // D. Rider Profile Card
        // ═══════════════════════════════════════════════════════════
        SummaryCard(title = "Rider Profile") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Aggression gauge
                AggressionGauge(
                    score = trip.riderAggressionScore,
                    modifier = Modifier.size(100.dp)
                )

                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    RiderStatRow(
                        label = "Max Lean",
                        value = String.format("%.1f°", trip.maxLeanAngleDeg)
                    )
                    RiderStatRow(
                        label = "Hard Brakes",
                        value = countHardBraking(samples).toString()
                    )
                    RiderStatRow(
                        label = "Style",
                        value = when {
                            trip.riderAggressionScore <= 30f -> "Eco"
                            trip.riderAggressionScore <= 60f -> "Balanced"
                            else -> "Sport"
                        },
                        valueColor = when {
                            trip.riderAggressionScore <= 30f -> StatusGreen
                            trip.riderAggressionScore <= 60f -> StatusAmber
                            else -> StatusRed
                        }
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // ═══════════════════════════════════════════════════════════
        // E. Action Buttons
        // ═══════════════════════════════════════════════════════════
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = { viewModel.exportGpx() },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = SurfaceDark,
                        contentColor = PrimaryCyan
                    ),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("GPX", fontWeight = FontWeight.Bold)
                }
                Button(
                    onClick = { viewModel.exportCsv() },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = SurfaceDark,
                        contentColor = PrimaryCyan
                    ),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("CSV", fontWeight = FontWeight.Bold)
                }
                Button(
                    onClick = { viewModel.shareSummary() },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = SurfaceDark,
                        contentColor = PrimaryCyan
                    ),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Share", fontWeight = FontWeight.Bold)
                }
            }
            Button(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = PrimaryCyan,
                    contentColor = DarkBackground
                ),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text("Done", fontWeight = FontWeight.Bold)
            }
        }

        Spacer(modifier = Modifier.height(80.dp))
    }
}

// ═══════════════════════════════════════════════════════════════════════
// Components
// ═══════════════════════════════════════════════════════════════════════

@Composable
private fun SummaryCard(title: String, content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(SurfaceDark, RoundedCornerShape(16.dp))
            .padding(16.dp)
    ) {
        Text(
            text = title.uppercase(),
            color = PrimaryCyan,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.5.sp
        )
        Spacer(modifier = Modifier.height(12.dp))
        content()
    }
}

@Composable
private fun StatItem(
    label: String,
    value: String,
    unit: String,
    valueColor: Color = TextPrimary
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            color = valueColor,
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace
        )
        if (unit.isNotEmpty()) {
            Text(text = unit, color = TextDim, fontSize = 10.sp)
        }
        Text(text = label, color = TextSecondary, fontSize = 11.sp)
    }
}

@Composable
private fun RiderStatRow(
    label: String,
    value: String,
    valueColor: Color = TextPrimary
) {
    Row(
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxWidth(0.5f)
    ) {
        Text(text = label, color = TextDim, fontSize = 12.sp)
        Text(
            text = value,
            color = valueColor,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

/**
 * Circular arc gauge showing aggression score 0–100.
 * Green (Eco) → Amber (Balanced) → Red (Sport).
 */
@Composable
private fun AggressionGauge(score: Float, modifier: Modifier = Modifier) {
    val sweepAngle = score / 100f * 240f // 240° arc
    val gaugeColor = when {
        score <= 30f -> StatusGreen
        score <= 60f -> StatusAmber
        else -> StatusRed
    }

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokeWidth = 10f
            val radius = (size.minDimension - strokeWidth) / 2
            val topLeft = Offset(
                (size.width - radius * 2) / 2,
                (size.height - radius * 2) / 2
            )
            val arcSize = androidx.compose.ui.geometry.Size(radius * 2, radius * 2)

            // Background arc
            drawArc(
                color = SurfaceVariantDark,
                startAngle = 150f,
                sweepAngle = 240f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
            )

            // Value arc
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

        // Score text
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = String.format("%.0f", score),
                color = gaugeColor,
                fontSize = 28.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace
            )
            Text(
                text = "score",
                color = TextDim,
                fontSize = 9.sp
            )
        }
    }
}

/**
 * Draws GPS trace points as a connected polyline on a Canvas.
 * Auto-scales to fit the entire route within the canvas bounds.
 */
@Composable
private fun GpsTraceCanvas(
    points: List<TelemetrySampleEntity>,
    modifier: Modifier = Modifier
) {
    val lats = points.mapNotNull { it.latitude }
    val lons = points.mapNotNull { it.longitude }

    if (lats.isEmpty() || lons.isEmpty()) return

    val minLat = lats.min()
    val maxLat = lats.max()
    val minLon = lons.min()
    val maxLon = lons.max()

    Canvas(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(SurfaceVariantDark)
    ) {
        val padding = 20f
        val drawWidth = size.width - padding * 2
        val drawHeight = size.height - padding * 2

        val latRange = max(maxLat - minLat, 0.0001)
        val lonRange = max(maxLon - minLon, 0.0001)

        fun mapX(lon: Double): Float =
            (padding + ((lon - minLon) / lonRange * drawWidth)).toFloat()

        fun mapY(lat: Double): Float =
            (padding + ((maxLat - lat) / latRange * drawHeight)).toFloat() // Invert Y

        // Draw connected line segments
        for (i in 1 until points.size) {
            val p1 = points[i - 1]
            val p2 = points[i]
            if (p1.latitude != null && p1.longitude != null &&
                p2.latitude != null && p2.longitude != null
            ) {
                // Color by speed
                val speed = p2.speedKmh
                val lineColor = when {
                    speed > 60 -> StatusRed
                    speed > 30 -> StatusAmber
                    else -> StatusGreen
                }

                drawLine(
                    color = lineColor,
                    start = Offset(mapX(p1.longitude!!), mapY(p1.latitude!!)),
                    end = Offset(mapX(p2.longitude!!), mapY(p2.latitude!!)),
                    strokeWidth = 3f,
                    cap = StrokeCap.Round
                )
            }
        }

        // Draw start (green) and end (red) markers
        if (points.isNotEmpty()) {
            val start = points.first()
            val end = points.last()

            if (start.latitude != null && start.longitude != null) {
                drawCircle(
                    color = StatusGreen,
                    radius = 6f,
                    center = Offset(mapX(start.longitude!!), mapY(start.latitude!!))
                )
            }
            if (end.latitude != null && end.longitude != null) {
                drawCircle(
                    color = StatusRed,
                    radius = 6f,
                    center = Offset(mapX(end.longitude!!), mapY(end.latitude!!))
                )
            }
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
            if (gForce > 0.5) count++
        }
    }
    return count
}
