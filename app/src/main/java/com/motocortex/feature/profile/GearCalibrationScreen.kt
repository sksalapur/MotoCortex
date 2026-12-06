package com.motocortex.feature.profile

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.motocortex.core.bluetooth.ConnectionState
import com.motocortex.ui.theme.DarkBackground
import java.util.Locale
import com.motocortex.ui.theme.PrimaryCyan
import com.motocortex.ui.theme.PrimaryCyanDim
import com.motocortex.ui.theme.StatusAmber
import com.motocortex.ui.theme.StatusGreen
import com.motocortex.ui.theme.StatusRed
import com.motocortex.ui.theme.SurfaceDark
import com.motocortex.ui.theme.TextDim
import com.motocortex.ui.theme.TextPrimary
import com.motocortex.ui.theme.TextSecondary

/**
 * Gear calibration screen that captures Speed/RPM ratios per gear
 * while riding, then computes and stores ratio ranges.
 */
@Composable
fun GearCalibrationScreen(
    onComplete: () -> Unit,
    viewModel: GearCalibrationViewModel = hiltViewModel()
) {
    val connectionState by viewModel.connectionState.collectAsState()
    val telemetry by viewModel.telemetryState.collectAsState()
    val totalGears by viewModel.totalGears.collectAsState()
    val currentGear by viewModel.currentGear.collectAsState()
    val captureState by viewModel.captureState.collectAsState()
    val capturedRatios by viewModel.capturedRatios.collectAsState()
    val gearRanges by viewModel.gearRanges.collectAsState()
    val isComplete by viewModel.isComplete.collectAsState()
    val isSaved by viewModel.isSaved.collectAsState()

    val isConnected = connectionState is ConnectionState.Live

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DarkBackground)
            .padding(20.dp)
    ) {
        // ── Header ──────────────────────────────────────────────────
        Text(
            text = "Gear Calibration",
            color = TextPrimary,
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold
        )

        if (!isConnected) {
            Spacer(modifier = Modifier.height(16.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(StatusRed.copy(alpha = 0.15f), RoundedCornerShape(12.dp))
                    .padding(12.dp)
            ) {
                Text(
                    text = "⚠ Connect to ECU via Bluetooth to calibrate gears",
                    color = StatusRed,
                    fontSize = 13.sp
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        if (!isComplete) {
            // ── Capture UI ──────────────────────────────────────────
            // Instructions
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(SurfaceDark, RoundedCornerShape(12.dp))
                    .padding(16.dp)
            ) {
                Column {
                    Text(
                        text = "Ride in Gear $currentGear at a steady speed",
                        color = PrimaryCyan,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Tap CAPTURE when speed and RPM are stable",
                        color = TextSecondary,
                        fontSize = 13.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Live telemetry display
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                LiveMetric(
                    label = "Speed",
                    value = telemetry.speedKmh?.let { String.format(Locale.US, "%.0f", it) } ?: "--",
                    unit = "km/h"
                )
                LiveMetric(
                    label = "RPM",
                    value = telemetry.rpm?.let { String.format(Locale.US, "%.0f", it) } ?: "--",
                    unit = "rev/min"
                )
                LiveMetric(
                    label = "Ratio",
                    value = if (telemetry.speedKmh != null && telemetry.rpm != null && telemetry.rpm!! > 0) {
                        String.format(Locale.US, "%.4f", telemetry.speedKmh!! / telemetry.rpm!!)
                    } else "--",
                    unit = "spd/rpm"
                )
            }

            Spacer(modifier = Modifier.height(20.dp))

            // Gear progress dots
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                for (gear in 1..totalGears) {
                    val isCaptured = gear in capturedRatios
                    val isCurrent = gear == currentGear
                    Box(
                        modifier = Modifier
                            .size(if (isCurrent) 32.dp else 24.dp)
                            .clip(CircleShape)
                            .background(
                                when {
                                    isCaptured -> StatusGreen
                                    isCurrent -> PrimaryCyan
                                    else -> SurfaceDark
                                }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = gear.toString(),
                            color = if (isCaptured || isCurrent) DarkBackground else TextDim,
                            fontSize = if (isCurrent) 16.sp else 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    if (gear < totalGears) {
                        Spacer(modifier = Modifier.size(8.dp))
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            // Capture button
            when (captureState) {
                is CaptureState.WaitingForCapture -> {
                    Button(
                        onClick = { viewModel.captureGear() },
                        enabled = isConnected,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = PrimaryCyan,
                            contentColor = DarkBackground,
                            disabledContainerColor = PrimaryCyanDim
                        ),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Text(
                            text = "CAPTURE GEAR $currentGear",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                is CaptureState.Capturing -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(
                                color = PrimaryCyan,
                                modifier = Modifier.size(24.dp)
                            )
                            Spacer(modifier = Modifier.size(12.dp))
                            Text(
                                text = "Sampling…",
                                color = PrimaryCyan,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
                is CaptureState.Captured -> {
                    val ratio = (captureState as CaptureState.Captured).ratio
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp)
                            .background(StatusGreen.copy(alpha = 0.1f), RoundedCornerShape(16.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "✓ Captured: ${String.format(Locale.US, "%.5f", ratio)}",
                            color = StatusGreen,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                is CaptureState.Failed -> {
                    val msg = (captureState as CaptureState.Failed).message
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(text = msg, color = StatusAmber, fontSize = 13.sp, textAlign = TextAlign.Center)
                        Spacer(modifier = Modifier.height(8.dp))
                        Button(
                            onClick = { viewModel.captureGear() },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = StatusAmber,
                                contentColor = DarkBackground
                            )
                        ) { Text("Retry") }
                    }
                }
                is CaptureState.AllCaptured -> { /* Handled by isComplete branch */ }
            }
        } else {
            // ── Summary Table ───────────────────────────────────────
            Text(
                text = "Calibration Complete",
                color = StatusGreen,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(12.dp))

            // Table header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(SurfaceDark, RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Text("Gear", color = TextDim, fontSize = 12.sp, modifier = Modifier.weight(1f))
                Text("Ratio Range", color = TextDim, fontSize = 12.sp, modifier = Modifier.weight(2f))
                Text("Midpoint", color = TextDim, fontSize = 12.sp, modifier = Modifier.weight(1f))
            }

            LazyColumn(modifier = Modifier.weight(1f)) {
                val sortedGears = gearRanges.entries.sortedBy { it.key }
                items(sortedGears) { (gear, range) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(DarkBackground)
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = gear.toString(),
                            color = PrimaryCyan,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "${String.format(Locale.US, "%.5f", range.first)} – ${String.format(Locale.US, "%.5f", range.second)}",
                            color = TextPrimary,
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier.weight(2f)
                        )
                        Text(
                            text = capturedRatios[gear]?.let { String.format(Locale.US, "%.5f", it) } ?: "--",
                            color = TextSecondary,
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Save button
            Button(
                onClick = {
                    if (!isSaved) viewModel.saveAndApply() else onComplete()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isSaved) StatusGreen else PrimaryCyan,
                    contentColor = DarkBackground
                ),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text(
                    text = if (isSaved) "Done ✓" else "Save & Apply",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun LiveMetric(label: String, value: String, unit: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text = label, color = TextDim, fontSize = 11.sp)
        Text(
            text = value,
            color = TextPrimary,
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace
        )
        Text(text = unit, color = TextDim, fontSize = 10.sp)
    }
}
