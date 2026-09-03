package com.motocortex.feature.settings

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.motocortex.ui.theme.DarkBackground
import com.motocortex.ui.theme.PrimaryCyan
import com.motocortex.ui.theme.StatusGreen
import com.motocortex.ui.theme.StatusRed
import com.motocortex.ui.theme.SurfaceDark
import com.motocortex.ui.theme.TextDim
import com.motocortex.ui.theme.TextPrimary
import com.motocortex.ui.theme.TextSecondary

/**
 * Calibrate Phone Mount screen.
 *
 * Shows live accelerometer values, provides a CALIBRATE button
 * that records 3 seconds of orientation data to establish the
 * zero-reference for lean angle measurement.
 */
@Composable
fun CalibrateMountScreen(
    onComplete: () -> Unit,
    viewModel: CalibrateMountViewModel = hiltViewModel()
) {
    val rawAccel by viewModel.rawAccel.collectAsState()
    val calibrationState by viewModel.calibrationState.collectAsState()
    val isCalibrated by viewModel.isCalibrated.collectAsState()

    // Start/stop sensor listening with lifecycle
    DisposableEffect(Unit) {
        viewModel.startListening()
        onDispose { viewModel.stopListening() }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DarkBackground)
            .padding(20.dp)
    ) {
        // Header
        Text(
            text = "Calibrate Phone Mount",
            color = TextPrimary,
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold
        )

        Spacer(modifier = Modifier.height(16.dp))

        // Instructions
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(SurfaceDark, RoundedCornerShape(12.dp))
                .padding(16.dp)
        ) {
            Column {
                Text(
                    text = "Instructions",
                    color = PrimaryCyan,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "1. Place your phone on the mount in its riding position\n" +
                            "2. Keep the bike upright and stationary\n" +
                            "3. Tap CALIBRATE below",
                    color = TextSecondary,
                    fontSize = 13.sp,
                    lineHeight = 20.sp
                )
            }
        }

        Spacer(modifier = Modifier.height(24.dp))

        // Live accelerometer values
        Text(
            text = "LIVE ACCELEROMETER",
            color = TextDim,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.5.sp
        )
        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            AccelValue("X", rawAccel[0])
            AccelValue("Y", rawAccel[1])
            AccelValue("Z", rawAccel[2])
        }

        Spacer(modifier = Modifier.height(32.dp))

        // Calibration button / status
        when (val state = calibrationState) {
            is com.motocortex.domain.trip.CalibrationState.Idle -> {
                Button(
                    onClick = { viewModel.calibrate() },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = PrimaryCyan,
                        contentColor = DarkBackground
                    ),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Text(
                        text = if (isCalibrated) "RECALIBRATE" else "CALIBRATE",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            is com.motocortex.domain.trip.CalibrationState.Recording -> {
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
                            text = "Recording… Hold still",
                            color = PrimaryCyan,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }

            is com.motocortex.domain.trip.CalibrationState.Complete -> {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(StatusGreen.copy(alpha = 0.1f), RoundedCornerShape(16.dp))
                            .padding(20.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("✓", color = StatusGreen, fontSize = 40.sp, fontWeight = FontWeight.Bold)
                            Text(
                                text = "Calibrated",
                                color = StatusGreen,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "Roll offset: ${String.format("%.1f", state.rollOffset)}°\n" +
                                        "Pitch offset: ${String.format("%.1f", state.pitchOffset)}°",
                                color = TextSecondary,
                                fontSize = 12.sp,
                                textAlign = TextAlign.Center,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    Button(
                        onClick = onComplete,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = StatusGreen,
                            contentColor = DarkBackground
                        ),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Done", fontWeight = FontWeight.Bold)
                    }
                }
            }

            is com.motocortex.domain.trip.CalibrationState.Error -> {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = state.message,
                        color = StatusRed,
                        fontSize = 14.sp,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Button(
                        onClick = { viewModel.calibrate() },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = StatusRed,
                            contentColor = TextPrimary
                        )
                    ) {
                        Text("Retry")
                    }
                }
            }
        }

        Spacer(modifier = Modifier.weight(1f))

        // Calibration status
        if (isCalibrated) {
            Text(
                text = "✓ Phone mount is calibrated",
                color = StatusGreen,
                fontSize = 12.sp,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun AccelValue(axis: String, value: Float) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .background(SurfaceDark, RoundedCornerShape(8.dp))
            .padding(horizontal = 20.dp, vertical = 12.dp)
    ) {
        Text(text = axis, color = TextDim, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        Text(
            text = String.format("%+.2f", value),
            color = PrimaryCyan,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace
        )
        Text(text = "m/s²", color = TextDim, fontSize = 10.sp)
    }
}
