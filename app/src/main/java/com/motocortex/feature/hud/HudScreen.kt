package com.motocortex.feature.hud

import android.widget.Toast
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.motocortex.core.bluetooth.ConnectionState
import com.motocortex.core.model.TelemetryState
import com.motocortex.data.preferences.CockpitUiConfig
import com.motocortex.feature.hud.overlays.ShiftLightOverlay
import com.motocortex.feature.hud.overlays.WarmUpOverlay
import com.motocortex.feature.hud.themes.ApexTachHudTheme
import com.motocortex.feature.hud.themes.FighterCockpitHudTheme
import com.motocortex.feature.hud.themes.NeoHudTheme
import com.motocortex.feature.hud.themes.TrackGForceHudTheme
import com.motocortex.domain.trip.TripState
import com.motocortex.ui.components.CockpitPillButton
import com.motocortex.ui.components.MotoIcons
import com.motocortex.ui.theme.HudLayout
import com.motocortex.ui.theme.HudPalette
import com.motocortex.ui.theme.LiquidGlassMode
import com.motocortex.ui.theme.LocalBottomDockClearance
import com.motocortex.ui.theme.LocalCockpitColors
import com.motocortex.ui.theme.LocalLiquidGlassEnv
import com.motocortex.ui.theme.liquidGlass
import com.motocortex.ui.theme.tabular

/**
 * Primary Motorsport Cockpit HUD container hosting 4 pluggable Compose Canvas themes,
 * universal Shift Light & Warm-Up overlays, quick theme/palette/RIDE-mode switcher,
 * and trip recording controls.
 */
@Composable
fun HudScreen(
    onNavigateToDevicePicker: () -> Unit = {},
    onNavigateToDetail: () -> Unit = {},
    onTripEnded: (tripId: String) -> Unit = {},
    viewModel: HudViewModel = hiltViewModel()
) {
    val colors = LocalCockpitColors.current
    val connectionState by viewModel.connectionState.collectAsState()
    val telemetry by viewModel.telemetryState.collectAsState()
    val derived by viewModel.derivedMetrics.collectAsState()
    val tripState by viewModel.tripState.collectAsState()
    val sensorData by viewModel.sensorData.collectAsState()
    val dailyPeaks by viewModel.dailyPeaks.collectAsState()
    val config by viewModel.uiConfig.collectAsState()

    var showCockpitSwitcher by remember { mutableStateOf(false) }

    val hasActiveStream = connectionState is ConnectionState.Live ||
        connectionState is ConnectionState.Reconnecting
    val gatedTelemetry = if (hasActiveStream) telemetry else TelemetryState()

    val snapshot = HudSnapshot(
        connectionState = connectionState,
        hasActiveStream = hasActiveStream,
        telemetry = gatedTelemetry,
        derived = derived,
        sensorData = sensorData,
        dailyPeaks = dailyPeaks,
        tripState = tripState,
        config = config
    )

    LaunchedEffect(tripState) {
        val ended = tripState as? TripState.Ended
        if (ended != null) {
            onTripEnded(ended.tripId)
        }
    }

    val bottomDockClearance = LocalBottomDockClearance.current
    val glassEnv = LocalLiquidGlassEnv.current
    val showAmbientHalo = glassEnv.effectiveMode != LiquidGlassMode.OFF

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas)
            .then(
                if (showAmbientHalo) {
                    Modifier.drawBehind {
                        drawRect(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    colors.accent.copy(alpha = if (colors.isDaylight) 0.08f else 0.09f),
                                    Color.Transparent
                                ),
                                center = Offset(size.width * 0.5f, size.height * 0.94f),
                                radius = size.maxDimension * 0.65f
                            )
                        )
                        drawRect(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    colors.secondary.copy(alpha = if (colors.isDaylight) 0.05f else 0.05f),
                                    Color.Transparent
                                ),
                                center = Offset(size.width * 0.18f, size.height * 0.12f),
                                radius = size.maxDimension * 0.55f
                            )
                        )
                    }
                } else {
                    Modifier
                }
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = bottomDockClearance)
                .padding(horizontal = 14.dp, vertical = 6.dp)
        ) {
            // Universal top-edge progressive Shift Light overlay across all HUD themes
            ShiftLightOverlay(
                rpm = snapshot.rpm,
                shiftRpm = derived.shiftRpm,
                redlineRpm = derived.redlineRpm,
                enabled = config.shiftLightEnabled,
                isLive = hasActiveStream
            )

            TopStatusBar(
                connectionState = connectionState,
                voltage = snapshot.voltageV,
                layoutLabel = config.hudLayout.displayName,
                rideSimplified = snapshot.isRideModeSimplified,
                onStatusClick = onNavigateToDevicePicker,
                onLayoutClick = { showCockpitSwitcher = true }
            )

            AlertBanner(
                alertFlow = viewModel.alerts,
                modifier = Modifier.padding(vertical = 3.dp)
            )

            WarmUpOverlay(
                visible = hasActiveStream && derived.isColdEngine && !snapshot.isRideModeSimplified,
                coolantTempC = snapshot.coolantTempC,
                warmUpTargetC = derived.warmUpTempC,
                isColdRevving = derived.isColdRevving,
                modifier = Modifier.padding(vertical = 3.dp)
            )

            val recording = tripState as? TripState.Recording
            if (recording != null) {
                TripRecordingStrip(recording = recording)
                Spacer(modifier = Modifier.height(4.dp))
            }

            // Pluggable HUD theme surface
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(vertical = 4.dp)
            ) {
                when (config.hudLayout) {
                    HudLayout.NEO -> NeoHudTheme(
                        snapshot = snapshot,
                        onTogglePowerUnit = viewModel::togglePowerUnit,
                        onResetDailyPeaks = viewModel::resetDailyPeaks
                    )
                    HudLayout.APEX_TACH -> ApexTachHudTheme(
                        snapshot = snapshot,
                        onTogglePowerUnit = viewModel::togglePowerUnit,
                        onResetDailyPeaks = viewModel::resetDailyPeaks
                    )
                    HudLayout.FIGHTER_COCKPIT -> FighterCockpitHudTheme(
                        snapshot = snapshot,
                        onTogglePowerUnit = viewModel::togglePowerUnit,
                        onResetDailyPeaks = viewModel::resetDailyPeaks
                    )
                    HudLayout.TRACK_GFORCE -> TrackGForceHudTheme(
                        snapshot = snapshot,
                        onResetDailyPeaks = viewModel::resetDailyPeaks
                    )
                }
            }

            // Bottom tactical status strip + Trip FAB
            BottomActionBar(
                snapshot = snapshot,
                tripState = tripState,
                onNavigateToHealth = onNavigateToDetail,
                onStartTrip = viewModel::startTrip,
                onStopTrip = viewModel::stopTrip
            )
        }
    }

    if (showCockpitSwitcher) {
        HudCockpitSwitcherDialog(
            config = config,
            onDismiss = { showCockpitSwitcher = false },
            onSelectLayout = viewModel::setHudLayout,
            onSelectPalette = viewModel::setHudPalette,
            onSelectGlassMode = viewModel::setLiquidGlassMode,
            onToggleShiftLight = viewModel::setShiftLightEnabled,
            onToggleGForce = viewModel::setShowGForcePod,
            onToggleRideMode = viewModel::setRideModeEnabled
        )
    }
}

@Composable
private fun TopStatusBar(
    connectionState: ConnectionState,
    voltage: Double?,
    layoutLabel: String,
    rideSimplified: Boolean,
    onStatusClick: () -> Unit,
    onLayoutClick: () -> Unit
) {
    val colors = LocalCockpitColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        ConnectionPill(state = connectionState, onClick = onStatusClick)

        // Quick Theme / Palette switcher pill
        Row(
            modifier = Modifier
                .liquidGlass(cornerRadius = 14.dp)
                .clickable { onLayoutClick() }
                .padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (rideSimplified) "RIDE • $layoutLabel" else layoutLabel,
                color = colors.accent,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
        }

        // Voltage badge
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = MotoIcons.BoltPower,
                contentDescription = "Voltage",
                tint = when {
                    voltage != null && voltage < 12.0 -> colors.danger
                    voltage != null && voltage > 14.8 -> colors.warn
                    voltage != null -> colors.secondary
                    else -> colors.dimInk
                },
                modifier = Modifier.size(15.dp)
            )
            Spacer(modifier = Modifier.width(3.dp))
            Text(
                text = voltage?.let { String.format(java.util.Locale.US, "%.1fV", it) } ?: "--V",
                color = when {
                    voltage != null && voltage < 12.0 -> colors.danger
                    voltage != null && voltage > 14.8 -> colors.warn
                    voltage != null -> colors.ink
                    else -> colors.dimInk
                },
                style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.ExtraBold).tabular()
            )
        }
    }
}

@Composable
private fun ConnectionPill(
    state: ConnectionState,
    onClick: () -> Unit
) {
    val colors = LocalCockpitColors.current
    val (text, color, isPulsing) = when (state) {
        is ConnectionState.Disconnected -> Triple("OFFLINE", colors.danger, false)
        is ConnectionState.Connecting -> Triple("CONNECTING", colors.warn, true)
        is ConnectionState.Initializing -> Triple("INIT ${state.step}", colors.warn, true)
        is ConnectionState.Live -> Triple("LIVE", colors.secondary, false)
        is ConnectionState.Reconnecting -> Triple("RETRY ${state.attempt}/${state.maxAttempts}", colors.warn, true)
        is ConnectionState.Error -> Triple("ERROR", colors.danger, false)
    }

    val animatedAlpha = if (isPulsing) {
        val transition = rememberInfiniteTransition(label = "pillPulse")
        val a by transition.animateFloat(
            initialValue = 1f,
            targetValue = 0.35f,
            animationSpec = infiniteRepeatable(tween(550), RepeatMode.Reverse),
            label = "pillA"
        )
        a
    } else 1f

    Row(
        modifier = Modifier
            .alpha(animatedAlpha)
            .liquidGlass(
                cornerRadius = 14.dp,
                borderColor = color.copy(alpha = 0.55f),
                tintColor = color,
                surfaceAlpha = if (colors.isDaylight) 0.90f else 0.24f
            )
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(color)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = text,
            color = color,
            fontSize = 11.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 0.6.sp,
            maxLines = 1
        )
    }
}

@Composable
private fun TripRecordingStrip(recording: TripState.Recording) {
    val colors = LocalCockpitColors.current
    val elapsedSec = (recording.elapsedMs / 1000).toInt()
    val hours = elapsedSec / 3600
    val minutes = (elapsedSec % 3600) / 60
    val seconds = elapsedSec % 60
    val timeStr = if (hours > 0) String.format(java.util.Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    else String.format(java.util.Locale.US, "%02d:%02d", minutes, seconds)

    val infiniteTransition = rememberInfiniteTransition(label = "recDot")
    val dotAlpha by infiniteTransition.animateFloat(
        initialValue = 0.3f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(600), RepeatMode.Reverse),
        label = "dotAlpha"
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .liquidGlass(
                cornerRadius = 10.dp,
                borderColor = colors.danger.copy(alpha = 0.48f),
                tintColor = colors.danger,
                surfaceAlpha = if (colors.isDaylight) 0.88f else 0.22f
            )
            .padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .alpha(dotAlpha)
                    .background(colors.danger)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text("REC", color = colors.danger, fontSize = 10.sp, fontWeight = FontWeight.Black)
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = timeStr,
                color = colors.ink,
                style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Bold).tabular()
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = "${String.format(java.util.Locale.US, "%.1f", recording.distanceKm)} km",
                color = colors.subInk,
                style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.SemiBold).tabular()
            )
            Text(
                text = "${String.format(java.util.Locale.US, "%.2f", recording.currentFuelL)} L",
                color = colors.subInk,
                style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.SemiBold).tabular()
            )
        }
    }
}

@Composable
private fun BottomActionBar(
    snapshot: HudSnapshot,
    tripState: TripState,
    onNavigateToHealth: () -> Unit,
    onStartTrip: () -> Unit,
    onStopTrip: () -> Unit
) {
    val colors = LocalCockpitColors.current
    val context = LocalContext.current
    val isRecording = tripState is TripState.Recording

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .liquidGlass(cornerRadius = 14.dp)
                .clickable { onNavigateToHealth() }
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            MiniChip("LOAD", snapshot.telemetry.engineLoadPct?.let { "${it.toInt()}%" } ?: "--")
            MiniChip("IAT", snapshot.telemetry.intakeAirTempC?.let { "${it.toInt()}°" } ?: "--")
            if (snapshot.config.hudLayout == HudLayout.TRACK_GFORCE) {
                val pwrStr = if (snapshot.hasActiveStream && snapshot.derived.powerKw > 0.05) {
                    String.format(java.util.Locale.US, "%.1fkW", snapshot.derived.powerKw)
                } else "--"
                MiniChip("PWR", pwrStr)
            } else {
                MiniChip("MAX L/R", "${snapshot.dailyPeaks.maxLeftLeanDeg.toInt()}°/${snapshot.dailyPeaks.maxRightLeanDeg.toInt()}°")
            }
        }

        FloatingActionButton(
            onClick = {
                if (isRecording) {
                    onStopTrip()
                } else if (snapshot.connectionState is ConnectionState.Live) {
                    onStartTrip()
                } else {
                    Toast.makeText(
                        context,
                        "Cannot start trip: ELM327 not connected",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            },
            modifier = Modifier.size(46.dp),
            containerColor = if (isRecording) colors.danger else colors.accent,
            contentColor = if (isRecording) colors.ink else colors.canvas,
            shape = RoundedCornerShape(14.dp)
        ) {
            Text(
                text = if (isRecording) "STOP" else "REC",
                fontSize = 11.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 0.6.sp
            )
        }
    }
}

@Composable
private fun MiniChip(label: String, value: String) {
    val colors = LocalCockpitColors.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(text = "$label ", color = colors.dimInk, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        Text(
            text = value,
            color = colors.ink,
            style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Bold).tabular()
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HudCockpitSwitcherDialog(
    config: CockpitUiConfig,
    onDismiss: () -> Unit,
    onSelectLayout: (HudLayout) -> Unit,
    onSelectPalette: (HudPalette) -> Unit,
    onSelectGlassMode: (LiquidGlassMode) -> Unit,
    onToggleShiftLight: (Boolean) -> Unit,
    onToggleGForce: (Boolean) -> Unit,
    onToggleRideMode: (Boolean) -> Unit
) {
    val colors = LocalCockpitColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        title = {
            Text("Cockpit Configuration", color = colors.ink, fontWeight = FontWeight.Bold)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("HUD LAYOUT", color = colors.accent, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    HudLayout.entries.forEach { layout ->
                        CockpitPillButton(
                            text = layout.displayName,
                            selected = config.hudLayout == layout,
                            onClick = { onSelectLayout(layout) }
                        )
                    }
                }

                Text("COLOR PALETTE", color = colors.accent, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    HudPalette.entries.forEach { palette ->
                        CockpitPillButton(
                            text = palette.displayName,
                            selected = config.hudPalette == palette,
                            onClick = { onSelectPalette(palette) }
                        )
                    }
                }

                Text("LIQUID GLASS EFFECTS", color = colors.accent, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    LiquidGlassMode.entries.forEach { mode ->
                        CockpitPillButton(
                            text = mode.displayName,
                            selected = config.liquidGlassMode == mode,
                            onClick = { onSelectGlassMode(mode) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                QuickToggleRow("Top Shift Light Bar", config.shiftLightEnabled, onToggleShiftLight)
                QuickToggleRow("G-Force & Max Lean Pod", config.showGForcePod, onToggleGForce)
                QuickToggleRow("RIDE Mode (>30 km/h minimal)", config.rideModeEnabled, onToggleRideMode)
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Done", color = colors.accent, fontWeight = FontWeight.Bold)
            }
        }
    )
}

@Composable
private fun QuickToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val colors = LocalCockpitColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = label, color = colors.ink, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = colors.canvas,
                checkedTrackColor = colors.accent,
                uncheckedThumbColor = colors.subInk,
                uncheckedTrackColor = colors.surfaceVariant
            )
        )
    }
}
