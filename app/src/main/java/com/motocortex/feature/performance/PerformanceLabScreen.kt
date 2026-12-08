package com.motocortex.feature.performance

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.motocortex.BuildConfig
import com.motocortex.core.bluetooth.ConnectionState
import com.motocortex.data.local.entity.PerformanceRunEntity
import com.motocortex.domain.performance.PerformancePhase
import com.motocortex.domain.performance.PerformanceRunType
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
fun PerformanceLabScreen(
    onBack: (() -> Unit)? = null,
    viewModel: PerformanceLabViewModel = hiltViewModel()
) {
    val colors = LocalCockpitColors.current
    val connectionState by viewModel.connectionState.collectAsState()
    val telemetry by viewModel.telemetryState.collectAsState()
    val selectedType by viewModel.selectedRunType.collectAsState()
    val phase by viewModel.phase.collectAsState()
    val highSpeedActive by viewModel.highSpeedActive.collectAsState()
    val runs by viewModel.runs.collectAsState()
    val bests by viewModel.personalBests.collectAsState()

    val isLive = connectionState is ConnectionState.Live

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
                title = "Performance Lab",
                subtitle = if (highSpeedActive) "HIGH-SPEED 010D+010C POLLING + 50Hz IMU ACTIVE"
                else "High-speed OBD + 50 Hz longitudinal accel timing",
                onBack = onBack
            )
        }

        // Personal Bests Strip
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                BestMetricPill("PB 0–60", bests.zeroToSixtySec?.let { "%.2fs".format(it) } ?: "--")
                BestMetricPill("PB 0–100", bests.zeroToHundredSec?.let { "%.2fs".format(it) } ?: "--")
                BestMetricPill("PB 60–0", bests.sixtyToZeroSec?.let { "%.2fs".format(it) } ?: "--")
                BestMetricPill("1/4 MILE", bests.quarterMileSec?.let { "%.2fs".format(it) } ?: "--")
                BestMetricPill("TOP SPD", bests.topSpeedKmh?.let { "%.0f km/h".format(it) } ?: "--")
            }
        }

        // Mode Selector Pills
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PerformanceRunType.entries.forEach { type ->
                    val selected = type == selectedType
                    Column(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (selected) colors.accent else colors.surface)
                            .border(
                                0.75.dp,
                                if (selected) colors.accent else colors.hairlineBorder,
                                RoundedCornerShape(12.dp)
                            )
                            .clickable { viewModel.selectRunType(type) }
                            .padding(horizontal = 12.dp, vertical = 9.dp)
                    ) {
                        Text(
                            text = type.title,
                            color = if (selected) colors.canvas else colors.ink,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = type.subtitle,
                            color = if (selected) colors.canvas.copy(alpha = 0.8f) else colors.dimInk,
                            fontSize = 10.sp
                        )
                    }
                }
            }
        }

        // Live Chrono Stage Card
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
            val chronoAccent = if (phase is PerformancePhase.Running || phase is PerformancePhase.ReadyToBrake) {
                colors.accent
            } else {
                colors.secondary
            }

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
                                    chronoAccent.copy(alpha = if (colors.isDaylight) 0.24f else 0.28f),
                                    colors.surface.copy(alpha = 0.90f),
                                    colors.canvas
                                ),
                                center = Offset(120f, 40f),
                                radius = 720f
                            )
                        )
                )

                LiquidGlassSurface(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 18.dp,
                    borderColor = if (phase is PerformancePhase.Running || phase is PerformancePhase.ReadyToBrake) {
                        colors.accent
                    } else {
                        colors.hairlineBorder
                    },
                    backdropBlur = true,
                    backdrop = if (useHeroBackdrop) heroBackdrop else null,
                    contentPadding = PaddingValues(16.dp)
                ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = selectedType.title.uppercase(),
                        color = colors.accent,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp
                    )
                    if (highSpeedActive) {
                        Text(
                            text = "HI-SPEED OBD",
                            color = colors.secondary,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .background(colors.secondary.copy(alpha = 0.16f), RoundedCornerShape(4.dp))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                when (val current = phase) {
                    is PerformancePhase.Idle -> {
                        val speedDisp = if (isLive) "${(telemetry.speedKmh ?: 0.0).toInt()} km/h" else "-- km/h"
                        Text(
                            text = "0.00 s",
                            color = colors.dimInk,
                            style = TextStyle(fontSize = 44.sp, fontWeight = FontWeight.Black).tabular()
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = if (isLive) "Live speed $speedDisp · Tap Arm Run to pause slow PIDs for max sample rate"
                            else "Connect ELM327 adapter for live timed runs",
                            color = colors.subInk,
                            fontSize = 12.sp
                        )
                    }

                    is PerformancePhase.Armed -> {
                        Text(
                            text = "ARMED",
                            color = colors.warn,
                            style = TextStyle(fontSize = 38.sp, fontWeight = FontWeight.Black).tabular()
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(text = current.message, color = colors.ink, fontSize = 13.sp)
                    }

                    is PerformancePhase.ReadyToBrake -> {
                        Text(
                            text = "READY",
                            color = colors.danger,
                            style = TextStyle(fontSize = 38.sp, fontWeight = FontWeight.Black).tabular()
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(text = current.message, color = colors.ink, fontSize = 13.sp)
                    }

                    is PerformancePhase.Running -> {
                        Text(
                            text = "%.2f s".format(current.elapsedSec),
                            color = colors.accent,
                            style = TextStyle(fontSize = 46.sp, fontWeight = FontWeight.Black).tabular()
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            MiniReadout("SPEED", "${current.currentSpeedKmh.toInt()} km/h")
                            MiniReadout("PEAK", "${current.peakSpeedKmh.toInt()} km/h")
                            MiniReadout("DIST", "%.0f m".format(current.distanceMeters))
                            MiniReadout("POWER", "%.1f kW".format(current.peakPowerKw))
                        }
                    }

                    is PerformancePhase.Completed -> {
                        val res = current.result
                        val mainHeadline = if (res.runType == PerformanceRunType.TOP_SPEED) {
                            "%.1f km/h".format(res.peakSpeedKmh)
                        } else {
                            "%.2f s".format(res.timeSec)
                        }
                        Text(
                            text = mainHeadline,
                            color = colors.secondary,
                            style = TextStyle(fontSize = 44.sp, fontWeight = FontWeight.Black).tabular()
                        )
                        Text(
                            text = "Run archived cleanly to garage log",
                            color = colors.secondary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            MiniReadout("DIST", "%.1f m".format(res.distanceMeters))
                            MiniReadout("PEAK SPD", "%.1f km/h".format(res.peakSpeedKmh))
                            MiniReadout("PEAK RPM", "${res.peakRpm}")
                            MiniReadout("PEAK TRQ", "%.1f Nm".format(res.peakTorqueNm))
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    val isBusy = phase is PerformancePhase.Armed ||
                        phase is PerformancePhase.ReadyToBrake ||
                        phase is PerformancePhase.Running

                    if (!isBusy) {
                        Button(
                            onClick = { viewModel.armSelectedRun() },
                            enabled = isLive,
                            modifier = Modifier.weight(1f).height(46.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.accent,
                                contentColor = colors.canvas,
                                disabledContainerColor = colors.accentDim
                            ),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("Arm ${selectedType.title}", fontWeight = FontWeight.Bold)
                        }
                    } else if (selectedType == PerformanceRunType.TOP_SPEED && phase is PerformancePhase.Running) {
                        Button(
                            onClick = { viewModel.finishTopSpeedRun() },
                            modifier = Modifier.weight(1f).height(46.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.secondary,
                                contentColor = colors.canvas
                            ),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("Finish & Save", fontWeight = FontWeight.Bold)
                        }
                    } else {
                        OutlinedButton(
                            onClick = { viewModel.disarm() },
                            modifier = Modifier.weight(1f).height(46.dp),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("Cancel Run", color = colors.danger, fontWeight = FontWeight.Bold)
                        }
                    }

                    if (BuildConfig.DEBUG && !isBusy) {
                        OutlinedButton(
                            onClick = { viewModel.runDebugSimulatedRun() },
                            modifier = Modifier.height(46.dp),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("Sim", color = colors.accent, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
            }
        }

        // Archived Runs Header
        item {
            Text(
                text = "RUN HISTORY (${runs.size})",
                color = colors.subInk,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp
            )
        }

        if (runs.isEmpty()) {
            item {
                CockpitCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "No timed performance runs saved yet",
                        color = colors.ink,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Arm a sprint, 1/4 mile, braking distance, or top-speed session above to record fused telemetry benchmarks.",
                        color = colors.subInk,
                        fontSize = 12.sp
                    )
                }
            }
        } else {
            items(runs, key = { it.id }) { run ->
                PerformanceRunRow(run = run, bests = bests, onDelete = { viewModel.deleteRun(run.id) })
            }
        }
    }
}

@Composable
private fun BestMetricPill(label: String, value: String) {
    val colors = LocalCockpitColors.current
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(colors.surface)
            .border(0.75.dp, colors.hairlineBorder, RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Text(text = label, color = colors.dimInk, fontSize = 9.sp, fontWeight = FontWeight.Bold)
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = value,
            color = colors.accent,
            style = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Bold).tabular()
        )
    }
}

@Composable
private fun MiniReadout(label: String, value: String) {
    val colors = LocalCockpitColors.current
    Column {
        Text(text = label, color = colors.dimInk, fontSize = 9.sp, fontWeight = FontWeight.Bold)
        Text(
            text = value,
            color = colors.ink,
            style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Bold).tabular()
        )
    }
}

@Composable
private fun PerformanceRunRow(
    run: PerformanceRunEntity,
    bests: PersonalBests,
    onDelete: () -> Unit
) {
    val colors = LocalCockpitColors.current
    val fmt = remember { SimpleDateFormat("dd MMM · HH:mm", Locale.getDefault()) }
    val type = PerformanceRunType.fromCode(run.runType)

    val isPb = when (type) {
        PerformanceRunType.ZERO_TO_60 -> bests.zeroToSixtySec == run.timeSec
        PerformanceRunType.ZERO_TO_100 -> bests.zeroToHundredSec == run.timeSec
        PerformanceRunType.SIXTY_TO_ZERO -> bests.sixtyToZeroSec == run.timeSec
        PerformanceRunType.QUARTER_MILE -> bests.quarterMileSec == run.timeSec
        PerformanceRunType.TOP_SPEED -> bests.topSpeedKmh == run.peakSpeedKmh
    }

    CockpitCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = type.title,
                        color = colors.ink,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (isPb) {
                        Text(
                            text = "PB",
                            color = colors.secondary,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Black,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier
                                .background(colors.secondary.copy(alpha = 0.16f), RoundedCornerShape(4.dp))
                                .padding(horizontal = 5.dp, vertical = 1.dp)
                        )
                    }
                }
                Text(
                    text = fmt.format(Date(run.timestampMs)),
                    color = colors.dimInk,
                    fontSize = 11.sp
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = if (type == PerformanceRunType.TOP_SPEED) {
                        "%.1f km/h".format(run.peakSpeedKmh)
                    } else {
                        "%.2f s".format(run.timeSec)
                    },
                    color = colors.accent,
                    style = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.Black).tabular()
                )
                Text(
                    text = "%.0fm · %d RPM · %.1f kW".format(run.distanceMeters, run.peakRpm, run.peakPowerKw),
                    color = colors.subInk,
                    style = TextStyle(fontSize = 10.sp).tabular()
                )
            }

            Spacer(modifier = Modifier.width(6.dp))
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onDelete),
                contentAlignment = Alignment.Center
            ) {
                Text("×", color = colors.dimInk, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}
