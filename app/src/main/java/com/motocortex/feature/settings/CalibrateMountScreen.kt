package com.motocortex.feature.settings

import androidx.compose.foundation.background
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.motocortex.domain.trip.CalibrationState
import com.motocortex.ui.components.CockpitCard
import com.motocortex.ui.components.CockpitPageHeader
import com.motocortex.ui.theme.LiquidGlassSurface
import com.motocortex.ui.theme.LocalCockpitColors
import com.motocortex.ui.theme.tabular

/**
 * Calibrate Phone Mount screen with Liquid Glass calibration cards and active theme support.
 */
@Composable
fun CalibrateMountScreen(
    onComplete: () -> Unit,
    viewModel: CalibrateMountViewModel = hiltViewModel()
) {
    val colors = LocalCockpitColors.current
    val rawAccel by viewModel.rawAccel.collectAsState()
    val calibrationState by viewModel.calibrationState.collectAsState()
    val isCalibrated by viewModel.isCalibrated.collectAsState()

    DisposableEffect(Unit) {
        viewModel.startListening()
        onDispose { viewModel.stopListening() }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas)
            .padding(20.dp)
    ) {
        CockpitPageHeader(
            title = "Calibrate Phone Mount",
            subtitle = "Zero-reference lean & chassis G alignment",
            onBack = onComplete
        )

        Spacer(modifier = Modifier.height(8.dp))

        LiquidGlassSurface(
            modifier = Modifier.fillMaxWidth(),
            cornerRadius = 18.dp,
            borderColor = colors.accent.copy(alpha = 0.35f),
            backdropBlur = true,
            contentPadding = PaddingValues(16.dp)
        ) {
            Text(
                text = "MOUNT ALIGNMENT STEPS",
                color = colors.accent,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.2.sp
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "1. Lock your phone in its handlebar/stem riding mount\n" +
                    "2. Hold the motorcycle upright and stationary\n" +
                    "3. Tap CALIBRATE below for a 3-second zero capture",
                color = colors.subInk,
                fontSize = 13.sp,
                lineHeight = 20.sp
            )
        }

        Spacer(modifier = Modifier.height(22.dp))

        Text(
            text = "LIVE ACCELEROMETER",
            color = colors.dimInk,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.5.sp
        )
        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            AccelValue("X", rawAccel[0], Modifier.weight(1f))
            AccelValue("Y", rawAccel[1], Modifier.weight(1f))
            AccelValue("Z", rawAccel[2], Modifier.weight(1f))
        }

        Spacer(modifier = Modifier.height(28.dp))

        when (val state = calibrationState) {
            is CalibrationState.Idle -> {
                Button(
                    onClick = { viewModel.calibrate() },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.accent,
                        contentColor = colors.canvas
                    ),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Text(
                        text = if (isCalibrated) "RECALIBRATE" else "CALIBRATE",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }

            is CalibrationState.Recording -> {
                CockpitCard(
                    modifier = Modifier.fillMaxWidth(),
                    borderColor = colors.accent
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(
                            color = colors.accent,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.size(12.dp))
                        Text(
                            text = "Recording 3s baseline… Hold steady",
                            color = colors.accent,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            is CalibrationState.Complete -> {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    LiquidGlassSurface(
                        modifier = Modifier.fillMaxWidth(),
                        cornerRadius = 18.dp,
                        borderColor = colors.secondary,
                        tintColor = colors.secondary,
                        contentPadding = PaddingValues(20.dp)
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text("OK", color = colors.secondary, fontSize = 26.sp, fontWeight = FontWeight.Black)
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Mount Calibrated",
                                color = colors.secondary,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Roll offset: ${String.format(java.util.Locale.US, "%.1f", state.rollOffset)}° · Pitch offset: ${String.format(java.util.Locale.US, "%.1f", state.pitchOffset)}°",
                                color = colors.subInk,
                                style = TextStyle(fontSize = 12.sp).tabular(),
                                textAlign = TextAlign.Center
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    Button(
                        onClick = onComplete,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.secondary,
                            contentColor = colors.canvas
                        ),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Done", fontWeight = FontWeight.Bold)
                    }
                }
            }

            is CalibrationState.Error -> {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = state.message,
                        color = colors.danger,
                        fontSize = 14.sp,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Button(
                        onClick = { viewModel.calibrate() },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.danger,
                            contentColor = colors.ink
                        ),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Retry")
                    }
                }
            }
        }

        Spacer(modifier = Modifier.weight(1f))

        if (isCalibrated) {
            Text(
                text = "Chassis mount calibration active",
                color = colors.secondary,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun AccelValue(axis: String, value: Float, modifier: Modifier = Modifier) {
    val colors = LocalCockpitColors.current
    CockpitCard(
        modifier = modifier,
        cornerRadius = 12.dp,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(text = axis, color = colors.dimInk, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            Text(
                text = String.format(java.util.Locale.US, "%+.2f", value),
                color = colors.accent,
                style = TextStyle(fontSize = 19.sp, fontWeight = FontWeight.Black).tabular()
            )
            Text(text = "m/s²", color = colors.dimInk, fontSize = 10.sp)
        }
    }
}
