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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.motocortex.core.bluetooth.ConnectionState
import com.motocortex.ui.theme.DarkBackground
import com.motocortex.ui.theme.PrimaryCyan
import com.motocortex.ui.theme.PrimaryCyanDim
import com.motocortex.ui.theme.StatusAmber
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
    val backupStatus by viewModel.backupStatus.collectAsState()
    val connectionState by viewModel.connectionState.collectAsState()
    val telemetryState by viewModel.telemetryState.collectAsState()
    val dailyPeaks by viewModel.dailyPeaks.collectAsState()

    var showTpsWizard by remember { mutableStateOf(false) }
    var showRefuelDialog by remember { mutableStateOf(false) }

    val context = LocalContext.current

    LaunchedEffect(backupStatus) {
        backupStatus?.let { msg ->
            android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_LONG).show()
            viewModel.dismissBackupStatus()
        }
    }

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
                    DetailChip("Disp.", "${profile.displacementCc.toInt()}cc")
                    DetailChip("Odo", "${profile.currentOdometerKm.toInt()}km")
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    DetailChip("Fuel", "${String.format("%.1f", profile.remainingFuelL)}L")
                    DetailChip("TPS", "${profile.tpsIdlePct.toInt()}-${profile.tpsWotPct.toInt()}%")
                    DetailChip("VE", "x${String.format("%.2f", profile.veCorrectionFactor)}")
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

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = onNavigateToGearCalibration,
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.buttonColors(
                    containerColor = SurfaceDark,
                    contentColor = PrimaryCyan
                ),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text("⚙ Gears", fontWeight = FontWeight.Bold)
            }
            Button(
                onClick = { showTpsWizard = true },
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.buttonColors(
                    containerColor = SurfaceDark,
                    contentColor = PrimaryCyan
                ),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text("🎛 Calibrate TPS", fontWeight = FontWeight.Bold)
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = onNavigateToCalibrateMount,
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.buttonColors(
                    containerColor = SurfaceDark,
                    contentColor = PrimaryCyan
                ),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text("📱 Mount IMU", fontWeight = FontWeight.Bold)
            }
            Button(
                onClick = { showRefuelDialog = true },
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.buttonColors(
                    containerColor = SurfaceDark,
                    contentColor = StatusGreen
                ),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text("⛽ Log Refuel", fontWeight = FontWeight.Bold)
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        SectionHeader("Daily Lean & G Peaks (${dailyPeaks.dateKey})")
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(SurfaceDark, RoundedCornerShape(12.dp))
                .padding(14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            DetailChip("Max Left", "${String.format("%.1f", dailyPeaks.maxLeftLeanDeg)}°")
            DetailChip("Max Right", "${String.format("%.1f", dailyPeaks.maxRightLeanDeg)}°")
            DetailChip("Peak G", String.format("%.2fg", maxOf(dailyPeaks.peakBrakingG, dailyPeaks.peakLateralG)))
            TextButton(onClick = { viewModel.resetDailyLeanPeaks() }) {
                Text("Reset", color = StatusAmber, fontWeight = FontWeight.Bold)
            }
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
        // Data Backup (Local Offline Export/Import)
        // ═══════════════════════════════════════════════════════════
        SectionHeader("Data Backup")
        Spacer(modifier = Modifier.height(8.dp))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(SurfaceDark, RoundedCornerShape(12.dp))
                .padding(16.dp)
        ) {
            Text(
                text = "Export all MotoCortex data (profiles, calibrations, and trips) to your Downloads folder, or import a previous backup.",
                color = TextSecondary,
                fontSize = 13.sp,
                lineHeight = 18.sp
            )
            Spacer(modifier = Modifier.height(16.dp))

            var showImportDialog by remember { mutableStateOf(false) }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Button(
                    onClick = { viewModel.exportData(context) },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = SurfaceVariantDark,
                        contentColor = PrimaryCyan
                    ),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Export")
                }

                Button(
                    onClick = { showImportDialog = true },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = SurfaceVariantDark,
                        contentColor = StatusAmber
                    ),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Import")
                }
            }

            if (showImportDialog) {
                var folderName by remember { mutableStateOf("") }
                AlertDialog(
                    onDismissRequest = { showImportDialog = false },
                    containerColor = SurfaceDark,
                    title = { Text("Import Data", color = TextPrimary) },
                    text = {
                        Column {
                            Text(
                                "Enter the backup folder name (e.g. MotoCortex_Backup_2026...) located in your Downloads folder. This will OVERWRITE current data. App restart required.",
                                color = TextSecondary,
                                fontSize = 14.sp
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            OutlinedTextField(
                                value = folderName,
                                onValueChange = { folderName = it },
                                label = { Text("Folder Name", color = TextDim) },
                                singleLine = true,
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedTextColor = TextPrimary,
                                    unfocusedTextColor = TextPrimary
                                )
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Button(
                                onClick = {
                                    viewModel.importData(context, folderName)
                                    showImportDialog = false
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Confirm Import")
                            }
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = { showImportDialog = false }) {
                            Text("Cancel", color = TextDim)
                        }
                    }
                )
            }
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

    if (showTpsWizard) {
        TpsCalibrationDialog(
            isLive = connectionState is ConnectionState.Live,
            rawTps = telemetryState.rawThrottlePct,
            initialIdle = activeProfile?.tpsIdlePct ?: 12.0,
            initialWot = activeProfile?.tpsWotPct ?: 88.0,
            onDismiss = { showTpsWizard = false },
            onSave = { idle, wot ->
                viewModel.saveTpsBounds(idle, wot)
                showTpsWizard = false
            }
        )
    }

    if (showRefuelDialog) {
        LogRefuelDialog(
            currentOdometer = activeProfile?.currentOdometerKm ?: 0.0,
            tankCapacityL = activeProfile?.fuelTankCapacityL ?: 14.0,
            remainingFuelL = activeProfile?.remainingFuelL ?: 14.0,
            onDismiss = { showRefuelDialog = false },
            onConfirm = { odo, litres, fullTank, cost, applyVe ->
                viewModel.logRefuel(odo, litres, fullTank, cost, applyVe)
                showRefuelDialog = false
            }
        )
    }
}

@Composable
private fun TpsCalibrationDialog(
    isLive: Boolean,
    rawTps: Double?,
    initialIdle: Double,
    initialWot: Double,
    onDismiss: () -> Unit,
    onSave: (Double, Double) -> Unit
) {
    var idlePct by remember { mutableDoubleStateOf(initialIdle) }
    var wotPct by remember { mutableDoubleStateOf(initialWot) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceDark,
        title = { Text("TPS Calibration Wizard", color = TextPrimary, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = if (isLive) {
                        "Live Raw PID 0111: ${rawTps?.let { String.format("%.1f%%", it) } ?: "Waiting…"}"
                    } else {
                        "Connect ECU (Key ON, Engine OFF) to capture live raw TPS, or inspect bounds below."
                    },
                    color = if (isLive) PrimaryCyan else StatusAmber,
                    fontSize = 13.sp,
                    fontFamily = FontFamily.Monospace
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Idle Closed TPS", color = TextSecondary, fontSize = 12.sp)
                        Text("${String.format("%.1f", idlePct)}%", color = TextPrimary, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                    }
                    Button(
                        onClick = { rawTps?.let { idlePct = it } },
                        enabled = rawTps != null,
                        colors = ButtonDefaults.buttonColors(containerColor = PrimaryCyan, contentColor = DarkBackground)
                    ) {
                        Text("Capture Idle")
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("WOT Full-Open TPS", color = TextSecondary, fontSize = 12.sp)
                        Text("${String.format("%.1f", wotPct)}%", color = TextPrimary, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                    }
                    Button(
                        onClick = { rawTps?.let { wotPct = it } },
                        enabled = rawTps != null,
                        colors = ButtonDefaults.buttonColors(containerColor = StatusAmber, contentColor = DarkBackground)
                    ) {
                        Text("Capture WOT")
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(idlePct, wotPct) },
                enabled = wotPct > idlePct + 1.0,
                colors = ButtonDefaults.buttonColors(containerColor = StatusGreen, contentColor = DarkBackground)
            ) {
                Text("Save Bounds", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = TextDim)
            }
        }
    )
}

@Composable
private fun LogRefuelDialog(
    currentOdometer: Double,
    tankCapacityL: Double,
    remainingFuelL: Double,
    onDismiss: () -> Unit,
    onConfirm: (odometerKm: Double, litres: Double, isFullTank: Boolean, costInr: Double, applyVe: Boolean) -> Unit
) {
    var isFullTank by remember { mutableStateOf(true) }
    var litresText by remember {
        mutableStateOf(String.format("%.2f", (tankCapacityL - remainingFuelL).coerceAtLeast(1.0)))
    }
    var odometerText by remember { mutableStateOf(String.format("%.1f", currentOdometer)) }
    var costText by remember { mutableStateOf("0") }
    var applyVe by remember { mutableStateOf(true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceDark,
        title = { Text("Log Refuel", color = TextPrimary, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Full Tank Fill-Up", color = TextPrimary, fontSize = 14.sp)
                    Switch(
                        checked = isFullTank,
                        onCheckedChange = { isFullTank = it },
                        colors = SwitchDefaults.colors(checkedThumbColor = PrimaryCyan)
                    )
                }
                OutlinedTextField(
                    value = litresText,
                    onValueChange = { litresText = it },
                    label = { Text("Litres Added (L)", color = TextDim) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(focusedTextColor = TextPrimary, unfocusedTextColor = TextPrimary)
                )
                OutlinedTextField(
                    value = odometerText,
                    onValueChange = { odometerText = it },
                    label = { Text("Odometer (km)", color = TextDim) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(focusedTextColor = TextPrimary, unfocusedTextColor = TextPrimary)
                )
                OutlinedTextField(
                    value = costText,
                    onValueChange = { costText = it },
                    label = { Text("Cost (INR)", color = TextDim) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(focusedTextColor = TextPrimary, unfocusedTextColor = TextPrimary)
                )
                if (isFullTank) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = applyVe,
                            onCheckedChange = { applyVe = it },
                            colors = CheckboxDefaults.colors(checkedColor = PrimaryCyan)
                        )
                        Text("Calibrate Speed-Density VE factor", color = TextSecondary, fontSize = 12.sp)
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val litres = litresText.toDoubleOrNull() ?: 0.0
                    val odo = odometerText.toDoubleOrNull() ?: currentOdometer
                    val cost = costText.toDoubleOrNull() ?: 0.0
                    onConfirm(odo, litres, isFullTank, cost, applyVe)
                },
                colors = ButtonDefaults.buttonColors(containerColor = StatusGreen, contentColor = DarkBackground)
            ) {
                Text("Save Fill", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = TextDim)
            }
        }
    )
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
