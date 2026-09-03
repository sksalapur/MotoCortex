package com.motocortex.feature.settings

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.motocortex.ui.theme.DarkBackground
import com.motocortex.ui.theme.PrimaryCyan
import com.motocortex.ui.theme.PrimaryCyanDim
import com.motocortex.ui.theme.StatusGreen
import com.motocortex.ui.theme.StatusRed
import com.motocortex.ui.theme.SurfaceDark
import com.motocortex.ui.theme.SurfaceVariantDark
import com.motocortex.ui.theme.TextDim
import com.motocortex.ui.theme.TextPrimary
import com.motocortex.ui.theme.TextSecondary

/**
 * Settings screen with bike profile management, voltage calibration,
 * gear calibration navigation, and app info.
 */
@Composable
fun SettingsScreen(
    onNavigateToProfileSetup: () -> Unit,
    onNavigateToGearCalibration: () -> Unit,
    onNavigateToCalibrateMount: () -> Unit = {},
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val activeProfile by viewModel.activeProfile.collectAsState()
    val allProfiles by viewModel.allProfiles.collectAsState()
    val voltageOffset by viewModel.voltageOffset.collectAsState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DarkBackground)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        // ── Header ──────────────────────────────────────────────────
        Text(
            text = "Settings",
            color = TextPrimary,
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold
        )

        Spacer(modifier = Modifier.height(20.dp))

        // ═══════════════════════════════════════════════════════════
        // Bike Profile Section
        // ═══════════════════════════════════════════════════════════
        SectionHeader("Bike Profile")
        Spacer(modifier = Modifier.height(8.dp))

        // Active profile selector
        var profileDropdownExpanded by remember { mutableStateOf(false) }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(SurfaceDark, RoundedCornerShape(12.dp))
                .padding(16.dp)
        ) {
            Text(text = "Active Profile", color = TextDim, fontSize = 12.sp)
            Spacer(modifier = Modifier.height(4.dp))

            Box {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(SurfaceVariantDark)
                        .clickable { profileDropdownExpanded = true }
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = activeProfile?.bikeName ?: "No profile — tap to create",
                        color = if (activeProfile != null) TextPrimary else TextDim,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Text(text = "▼", color = TextDim, fontSize = 12.sp)
                }

                DropdownMenu(
                    expanded = profileDropdownExpanded,
                    onDismissRequest = { profileDropdownExpanded = false },
                    modifier = Modifier.background(SurfaceDark)
                ) {
                    allProfiles.forEach { profile ->
                        DropdownMenuItem(
                            text = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (profile.isActive) {
                                        Box(
                                            modifier = Modifier
                                                .size(8.dp)
                                                .clip(CircleShape)
                                                .background(StatusGreen)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                    }
                                    Text(
                                        text = profile.bikeName,
                                        color = TextPrimary,
                                        fontSize = 14.sp
                                    )
                                }
                            },
                            onClick = {
                                viewModel.switchProfile(profile.profileId)
                                profileDropdownExpanded = false
                            }
                        )
                    }
                }
            }

            // Profile details
            activeProfile?.let { profile ->
                Spacer(modifier = Modifier.height(8.dp))
                HorizontalDivider(color = SurfaceVariantDark)
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    DetailChip("Tank", "${profile.fuelTankCapacityL}L")
                    DetailChip("Gears", profile.gearCount.toString())
                    DetailChip("PIDs", countPids(profile.supportedPidsJson).toString())
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Add New Bike button
        Button(
            onClick = onNavigateToProfileSetup,
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(
                containerColor = PrimaryCyan,
                contentColor = DarkBackground
            ),
            shape = RoundedCornerShape(12.dp)
        ) {
            Text("＋ Add New Bike", fontWeight = FontWeight.Bold)
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Calibrate Gears button
        Button(
            onClick = onNavigateToGearCalibration,
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(
                containerColor = SurfaceDark,
                contentColor = PrimaryCyan
            ),
            shape = RoundedCornerShape(12.dp)
        ) {
            Text("⚙ Calibrate Gears", fontWeight = FontWeight.Bold)
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Calibrate Phone Mount button
        Button(
            onClick = onNavigateToCalibrateMount,
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(
                containerColor = SurfaceDark,
                contentColor = PrimaryCyan
            ),
            shape = RoundedCornerShape(12.dp)
        ) {
            Text("📱 Calibrate Phone Mount", fontWeight = FontWeight.Bold)
        }

        Spacer(modifier = Modifier.height(24.dp))

        // ═══════════════════════════════════════════════════════════
        // Voltage Calibration
        // ═══════════════════════════════════════════════════════════
        SectionHeader("Voltage Calibration")
        Spacer(modifier = Modifier.height(8.dp))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(SurfaceDark, RoundedCornerShape(12.dp))
                .padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Offset",
                    color = TextSecondary,
                    fontSize = 14.sp
                )
                Text(
                    text = String.format("+%.1fV", voltageOffset),
                    color = PrimaryCyan,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                )
            }
            Slider(
                value = voltageOffset,
                onValueChange = { viewModel.updateVoltageOffset(it) },
                valueRange = 0f..1f,
                steps = 9,
                colors = SliderDefaults.colors(
                    thumbColor = PrimaryCyan,
                    activeTrackColor = PrimaryCyan,
                    inactiveTrackColor = SurfaceVariantDark
                )
            )
            Text(
                text = "Compensates for voltage drop in the OBD wiring harness. " +
                        "Increase if battery readings appear lower than actual.",
                color = TextDim,
                fontSize = 11.sp
            )
        }

        Spacer(modifier = Modifier.height(24.dp))

        // ═══════════════════════════════════════════════════════════
        // About
        // ═══════════════════════════════════════════════════════════
        SectionHeader("About")
        Spacer(modifier = Modifier.height(8.dp))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(SurfaceDark, RoundedCornerShape(12.dp))
                .padding(16.dp)
        ) {
            AboutRow("App", "MotoCortex")
            AboutRow("Version", "1.0.0-alpha")
            AboutRow("License", "Apache 2.0")
            AboutRow("Min SDK", "26 (Android 8.0)")
            AboutRow("Target SDK", "35")
        }

        Spacer(modifier = Modifier.height(80.dp)) // Bottom nav clearance
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        text = title.uppercase(),
        color = PrimaryCyan,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 1.5.sp
    )
}

@Composable
private fun DetailChip(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text = value, color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        Text(text = label, color = TextDim, fontSize = 11.sp)
    }
}

@Composable
private fun AboutRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(text = label, color = TextDim, fontSize = 13.sp)
        Text(
            text = value,
            color = TextSecondary,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

private fun countPids(json: String): Int {
    return try {
        org.json.JSONArray(json).length()
    } catch (_: Exception) { 0 }
}
