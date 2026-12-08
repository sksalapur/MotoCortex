package com.motocortex.feature.trip

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.motocortex.data.local.entity.TripSummaryEntity
import com.motocortex.ui.components.CockpitCard
import com.motocortex.ui.components.CockpitPageHeader
import com.motocortex.ui.theme.LiquidGlassMode
import com.motocortex.ui.theme.LiquidGlassSurface
import com.motocortex.ui.theme.LocalCockpitColors
import com.motocortex.ui.theme.LocalLiquidGlassEnv
import com.motocortex.ui.theme.backdrop.backdrops.layerBackdrop
import com.motocortex.ui.theme.backdrop.backdrops.rememberLayerBackdrop
import com.motocortex.ui.theme.isGlassSupported
import com.motocortex.ui.theme.tabular
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun RiderScoreScreen(
    onBack: (() -> Unit)? = null,
    onOpenTripSummary: (String) -> Unit = {},
    viewModel: RiderScoreViewModel = hiltViewModel()
) {
    val colors = LocalCockpitColors.current
    val state by viewModel.uiState.collectAsState()

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas)
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 14.dp, bottom = 88.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            CockpitPageHeader(
                title = "Rider Rating & Trends",
                subtitle = "4-axis telemetry discipline, cornering & care",
                onBack = onBack
            )
        }

        // Composite Score + 4-Axis Breakdown Card
        item {
            val glassEnv = LocalLiquidGlassEnv.current
            val useHeroBackdrop = glassEnv.effectiveMode != LiquidGlassMode.OFF && isGlassSupported()
            val heroDraw: androidx.compose.ui.graphics.drawscope.ContentDrawScope.() -> Unit =
                remember(colors.canvas) {
                    {
                        drawRect(colors.canvas)
                        drawContent()
                    }
                }
            val heroBackdrop = rememberLayerBackdrop(onDraw = heroDraw)

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
            ) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .then(if (useHeroBackdrop) Modifier.layerBackdrop(heroBackdrop) else Modifier)
                        .background(
                            Brush.radialGradient(
                                colors = listOf(
                                    colors.accent.copy(alpha = if (colors.isDaylight) 0.22f else 0.26f),
                                    colors.surface.copy(alpha = 0.88f),
                                    colors.canvas
                                ),
                                center = Offset(100f, 120f),
                                radius = 640f
                            )
                        )
                )

                LiquidGlassSurface(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 18.dp,
                    borderColor = colors.accent.copy(alpha = 0.40f),
                    backdropBlur = true,
                    backdrop = if (useHeroBackdrop) heroBackdrop else null,
                    contentPadding = PaddingValues(16.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RatingArcBadge(
                            score = state.averageRating,
                            modifier = Modifier.size(110.dp)
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            DimensionProgressRow("Smoothness", state.avgSmoothness, colors.accent)
                            DimensionProgressRow("RPM & Warm-Up", state.avgDiscipline, colors.secondary)
                            DimensionProgressRow("Cornering Safety", state.avgCornering, colors.warn)
                            DimensionProgressRow("Fuel & Engine Care", state.avgEfficiency, colors.accent)
                        }
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = state.coachingTip,
                        color = colors.subInk,
                        fontSize = 12.sp,
                        lineHeight = 17.sp
                    )
                }
            }
        }

        // Trend Line Chart
        if (state.trips.size >= 2) {
            item {
                CockpitCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "RECENT SCORE TREND (OLDEST → NEWEST)",
                        color = colors.accent,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    ScoreTrendChart(
                        scores = state.trips.take(12).reversed().map { it.riderAggressionScore },
                        lineColor = colors.accent,
                        gridColor = colors.hairlineBorder,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(120.dp)
                    )
                }
            }
        }

        // Per-ride scorecards
        item {
            Text(
                text = "SCORED RIDES (${state.trips.size})",
                color = colors.subInk,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp
            )
        }

        if (state.trips.isEmpty()) {
            item {
                CockpitCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "No completed trips recorded yet",
                        color = colors.ink,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Your 0–100 Rider Rating across Smoothness, RPM Discipline, Cornering Safety, and Fuel/Engine Care will build automatically after each trip.",
                        color = colors.subInk,
                        fontSize = 12.sp
                    )
                }
            }
        } else {
            items(state.trips, key = { it.tripId }) { trip ->
                ScoredTripCard(trip = trip, onClick = { onOpenTripSummary(trip.tripId) })
            }
        }
    }
}

@Composable
private fun RatingArcBadge(score: Float, modifier: Modifier = Modifier) {
    val colors = LocalCockpitColors.current
    val arcColor = when {
        score >= 85f -> colors.secondary
        score >= 65f -> colors.warn
        score > 0f -> colors.danger
        else -> colors.dimInk
    }

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokeWidth = 10.dp.toPx()
            val inset = strokeWidth / 2f
            val arcSize = androidx.compose.ui.geometry.Size(size.width - strokeWidth, size.height - strokeWidth)
            drawArc(
                color = colors.surfaceVariant,
                startAngle = 145f,
                sweepAngle = 250f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
            )
            drawArc(
                color = arcColor,
                startAngle = 145f,
                sweepAngle = (score.coerceIn(0f, 100f) / 100f) * 250f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = if (score > 0f) score.toInt().toString() else "--",
                color = arcColor,
                style = TextStyle(fontSize = 28.sp, fontWeight = FontWeight.Black).tabular()
            )
            Text(
                text = "/ 100",
                color = colors.dimInk,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun DimensionProgressRow(label: String, value: Float, barColor: Color) {
    val colors = LocalCockpitColors.current
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(text = label, color = colors.subInk, fontSize = 11.sp)
            Text(
                text = "${String.format(Locale.US, "%.1f", value)}/25",
                color = colors.ink,
                style = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Bold).tabular()
            )
        }
        Spacer(modifier = Modifier.height(3.dp))
        LinearProgressIndicator(
            progress = { (value / 25f).coerceIn(0f, 1f) },
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp)),
            color = barColor,
            trackColor = colors.surfaceVariant,
            strokeCap = StrokeCap.Round
        )
    }
}

@Composable
private fun ScoreTrendChart(
    scores: List<Float>,
    lineColor: Color,
    gridColor: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val pad = 12.dp.toPx()
        val w = size.width - pad * 2f
        val h = size.height - pad * 2f

        for (ratio in listOf(0.25f, 0.5f, 0.75f)) {
            val y = pad + h * ratio
            drawLine(gridColor, Offset(pad, y), Offset(pad + w, y), strokeWidth = 1f)
        }

        if (scores.size < 2) return@Canvas
        val path = Path()
        scores.forEachIndexed { idx, s ->
            val x = pad + (idx.toFloat() / (scores.size - 1)) * w
            val y = pad + (1f - (s.coerceIn(0f, 100f) / 100f)) * h
            if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
            drawCircle(color = lineColor, radius = 4.dp.toPx(), center = Offset(x, y))
        }
        drawPath(
            path = path,
            color = lineColor,
            style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round)
        )
    }
}

@Composable
private fun ScoredTripCard(trip: TripSummaryEntity, onClick: () -> Unit) {
    val colors = LocalCockpitColors.current
    val fmt = remember { SimpleDateFormat("dd MMM · HH:mm", Locale.getDefault()) }
    val scoreColor = when {
        trip.riderAggressionScore >= 85f -> colors.secondary
        trip.riderAggressionScore >= 65f -> colors.warn
        else -> colors.danger
    }

    CockpitCard(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                val routeTitle = listOfNotNull(trip.startLocationName, trip.endLocationName)
                    .takeIf { it.isNotEmpty() }
                    ?.joinToString(" → ")
                    ?: fmt.format(Date(trip.startTimestamp))
                Text(
                    text = routeTitle,
                    color = colors.ink,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "${fmt.format(Date(trip.startTimestamp))} · %.1f km · %.1f° max lean".format(
                        trip.totalDistanceKm,
                        trip.maxLeanAngleDeg
                    ),
                    color = colors.dimInk,
                    style = TextStyle(fontSize = 11.sp).tabular()
                )
            }
            Text(
                text = "${trip.riderAggressionScore.toInt()}/100",
                color = scoreColor,
                style = TextStyle(fontSize = 19.sp, fontWeight = FontWeight.Black).tabular()
            )
        }
    }
}
