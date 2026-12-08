package com.motocortex.feature.settings

import android.widget.Toast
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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.motocortex.core.bluetooth.ConnectionState
import androidx.compose.foundation.layout.PaddingValues
import com.motocortex.ui.components.CockpitCard
import com.motocortex.ui.components.CockpitPageHeader
import com.motocortex.ui.components.CockpitPillButton
import com.motocortex.ui.components.CockpitSectionHeader
import com.motocortex.ui.components.MotoIcons
import com.motocortex.ui.theme.HudLayout
import com.motocortex.ui.theme.HudPalette
import com.motocortex.ui.theme.LiquidGlassMode
import com.motocortex.ui.theme.LiquidGlassSurface
import com.motocortex.ui.theme.LocalCockpitColors
import com.motocortex.ui.theme.tabular

/**
 * Motorsport Settings & Garage Configuration Console.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    onNavigateToProfileSetup: () -> Unit,
    onNavigateToGearCalibration: () -> Unit,
    onNavigateToCalibrateMount: () -> Unit = {},
    onNavigateToServiceLog: () -> Unit = {},
    onNavigateToPerformanceLab: () -> Unit = {},
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val colors = LocalCockpitColors.current
    val activeProfile by viewModel.activeProfile.collectAsState()
    val allProfiles by viewModel.allProfiles.collectAsState()
    val voltageOffset by viewModel.voltageOffset.collectAsState()
    val backupStatus by viewModel.backupStatus.collectAsState()
    val connectionState by viewModel.connectionState.collectAsState()
    val telemetryState by viewModel.telemetryState.collectAsState()
    val dailyPeaks by viewModel.dailyPeaks.collectAsState()
    val externalImuStatus by viewModel.externalImuStatus.collectAsState()
    val uiConfig by viewModel.uiConfig.collectAsState()

    var showTpsWizard by remember { mutableStateOf(false) }
    var showRefuelDialog by remember { mutableStateOf(false) }

    val context = LocalContext.current

    LaunchedEffect(backupStatus) {
        backupStatus?.let { msg ->
            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
            viewModel.dismissBackupStatus()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        CockpitPageHeader(
            title = "Cockpit & Garage",
            subtitle = "Bike calibration, HUD themes & local storage"
        )

        // ── Cockpit Appearance & Overlays ─────────────────────────────
        CockpitSectionHeader("HUD Layout & Palette")
        Spacer(modifier = Modifier.height(8.dp))
        CockpitCard(modifier = Modifier.fillMaxWidth()) {
            Text(text = "Layout Mode", color = colors.subInk, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(6.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                HudLayout.entries.forEach { layout ->
                    CockpitPillButton(
                        text = layout.displayName,
                        selected = uiConfig.hudLayout == layout,
                        onClick = { viewModel.setHudLayout(layout) }
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            Text(text = "Color Palette", color = colors.subInk, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(6.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                HudPalette.entries.forEach { palette ->
                    CockpitPillButton(
                        text = palette.displayName,
                        selected = uiConfig.hudPalette == palette,
                        onClick = { viewModel.setHudPalette(palette) }
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            Text(text = "Liquid Glass Effects", color = colors.subInk, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(6.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LiquidGlassMode.entries.forEach { glassMode ->
                    CockpitPillButton(
                        text = glassMode.displayName,
                        selected = uiConfig.liquidGlassMode == glassMode,
                        onClick = { viewModel.setLiquidGlassMode(glassMode) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            HorizontalDivider(color = colors.hairlineBorder)
            Spacer(modifier = Modifier.height(6.dp))
            SettingsToggleRow("Top Shift Light LED Bar", uiConfig.shiftLightEnabled, viewModel::setShiftLightEnabled)
            SettingsToggleRow("G-Force & Max Lean Pod", uiConfig.showGForcePod, viewModel::setShowGForcePod)
            SettingsToggleRow("RIDE Mode (Simplify >30 km/h)", uiConfig.rideModeEnabled, viewModel::setRideModeEnabled)
            SettingsToggleRow("Show Power in kW (off = HP)", uiConfig.powerUnitKw, viewModel::setPowerUnitKw)
            SettingsToggleRow(
                label = "Remote IMU (camellia · UDP :${externalImuStatus.port})",
                checked = uiConfig.externalImuEnabled,
                onCheckedChange = viewModel::setExternalImuEnabled
            )
            if (uiConfig.externalImuEnabled) {
                Text(
                    text = if (externalImuStatus.active) {
                        "LIVE UDP STREAM · ${externalImuStatus.packetCount} pkts (<500ms fallback armed)"
                    } else {
                        "Listening on UDP :${externalImuStatus.port} · Using phone IMU fallback until packets arrive"
                    },
                    color = if (externalImuStatus.active) colors.secondary else colors.dimInk,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        // ── Bike Profile & Garage ─────────────────────────────────────
        CockpitSectionHeader("Bike Profile & Calibration")
        Spacer(modifier = Modifier.height(8.dp))

        var profileDropdownExpanded by remember { mutableStateOf(false) }

        CockpitCard(modifier = Modifier.fillMaxWidth()) {
            Text(text = "Active Machine", color = colors.dimInk, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(6.dp))

            Box {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { profileDropdownExpanded = true },
                    color = colors.surfaceVariant,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, colors.hairlineBorder)
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = activeProfile?.bikeName ?: "No profile — tap Add New Bike",
                            color = if (activeProfile != null) colors.ink else colors.dimInk,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(text = "SELECT", color = colors.accent, fontSize = 10.sp, fontWeight = FontWeight.Black)
                    }
                }

                DropdownMenu(
                    expanded = profileDropdownExpanded,
                    onDismissRequest = { profileDropdownExpanded = false },
                    modifier = Modifier.background(colors.surface)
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
                                                .background(colors.secondary)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                    }
                                    Text(text = profile.bikeName, color = colors.ink, fontSize = 14.sp)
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

            activeProfile?.let { profile ->
                Spacer(modifier = Modifier.height(10.dp))
                HorizontalDivider(color = colors.hairlineBorder)
                Spacer(modifier = Modifier.height(10.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    DetailChip("Tank", "${profile.fuelTankCapacityL}L")
                    DetailChip("Gears", profile.gearCount.toString())
                    DetailChip("Disp.", "${profile.displacementCc.toInt()}cc")
                    DetailChip("Odo", "${profile.currentOdometerKm.toInt()}km")
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    DetailChip("Fuel", "${String.format(java.util.Locale.US, "%.1f", profile.remainingFuelL)}L")
                    DetailChip("TPS", "${profile.tpsIdlePct.toInt()}-${profile.tpsWotPct.toInt()}%")
                    DetailChip("VE", "x${String.format(java.util.Locale.US, "%.2f", profile.veCorrectionFactor)}")
                    DetailChip("PIDs", countPids(profile.supportedPidsJson).toString())
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Button(
            onClick = onNavigateToProfileSetup,
            modifier = Modifier
                .fillMaxWidth()
                .height(46.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = colors.accent,
                contentColor = colors.canvas
            ),
            shape = RoundedCornerShape(12.dp)
        ) {
            Text("+ Add New Bike Profile", fontWeight = FontWeight.ExtraBold)
        }

        Spacer(modifier = Modifier.height(8.dp))

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CockpitPillButton(
                text = "Gears",
                icon = MotoIcons.SettingsGear,
                onClick = onNavigateToGearCalibration,
                modifier = Modifier.weight(1f)
            )
            CockpitPillButton(
                text = "Calibrate TPS",
                icon = MotoIcons.ThrottleDial,
                onClick = { showTpsWizard = true },
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CockpitPillButton(
                text = "Mount IMU",
                icon = MotoIcons.ImuAxis,
                onClick = onNavigateToCalibrateMount,
                modifier = Modifier.weight(1f)
            )
            CockpitPillButton(
                text = "Log Refuel",
                icon = MotoIcons.FuelDrop,
                accent = colors.secondary,
                selected = true,
                onClick = { showRefuelDialog = true },
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CockpitPillButton(
                text = "Service Log",
                icon = MotoIcons.Diagnostics,
                onClick = onNavigateToServiceLog,
                modifier = Modifier.weight(1f)
            )
            CockpitPillButton(
                text = "Perf Lab",
                icon = MotoIcons.BoltPower,
                onClick = onNavigateToPerformanceLab,
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(modifier = Modifier.height(20.dp))

        // ── Daily Lean & G Peaks ──────────────────────────────────────
        CockpitSectionHeader("Daily Lean & G Peaks (${dailyPeaks.dateKey})")
        Spacer(modifier = Modifier.height(8.dp))
        CockpitCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                DetailChip("Max Left", "${String.format(java.util.Locale.US, "%.1f", dailyPeaks.maxLeftLeanDeg)}°")
                DetailChip("Max Right", "${String.format(java.util.Locale.US, "%.1f", dailyPeaks.maxRightLeanDeg)}°")
                DetailChip("Peak G", String.format(java.util.Locale.US, "%.2fg", maxOf(dailyPeaks.peakBrakingG, dailyPeaks.peakLateralG)))
                TextButton(onClick = { viewModel.resetDailyLeanPeaks() }) {
                    Text("Reset", color = colors.warn, fontWeight = FontWeight.Bold)
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        // ── Voltage Calibration ───────────────────────────────────────
        CockpitSectionHeader("Voltage Harness Calibration")
        Spacer(modifier = Modifier.height(8.dp))
        CockpitCard(modifier = Modifier.fillMaxWidth()) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(text = "Harness Offset", color = colors.subInk, fontSize = 14.sp)
                Text(
                    text = String.format(java.util.Locale.US, "+%.1fV", voltageOffset),
                    color = colors.accent,
                    style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Bold).tabular()
                )
            }
            Slider(
                value = voltageOffset,
                onValueChange = { viewModel.updateVoltageOffset(it) },
                valueRange = 0f..1f,
                steps = 9,
                colors = SliderDefaults.colors(
                    thumbColor = colors.accent,
                    activeTrackColor = colors.accent,
                    inactiveTrackColor = colors.surfaceVariant
                )
            )
            Text(
                text = "Compensates for OBD-II harness voltage drop across ignition/ground lines.",
                color = colors.dimInk,
                fontSize = 11.sp
            )
        }

        Spacer(modifier = Modifier.height(20.dp))

        // ── Data Backup ───────────────────────────────────────────────
        CockpitSectionHeader("Offline Data Backup")
        Spacer(modifier = Modifier.height(8.dp))
        CockpitCard(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "Export Room SQLite database & calibrations to Downloads, or restore a previous backup.",
                color = colors.subInk,
                fontSize = 12.sp,
                lineHeight = 17.sp
            )
            Spacer(modifier = Modifier.height(12.dp))

            var showImportDialog by remember { mutableStateOf(false) }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CockpitPillButton(
                    text = "Export Backup",
                    onClick = { viewModel.exportData(context) },
                    modifier = Modifier.weight(1f)
                )
                CockpitPillButton(
                    text = "Import Backup",
                    accent = colors.warn,
                    onClick = { showImportDialog = true },
                    modifier = Modifier.weight(1f)
                )
            }

            if (showImportDialog) {
                var folderName by remember { mutableStateOf("") }
                AlertDialog(
                    onDismissRequest = { showImportDialog = false },
                    containerColor = colors.surface,
                    title = { Text("Import Data", color = colors.ink) },
                    text = {
                        Column {
                            Text(
                                "Enter the backup folder name in Downloads (e.g. MotoCortex_Backup_...). This overwrites current data.",
                                color = colors.subInk,
                                fontSize = 13.sp
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            OutlinedTextField(
                                value = folderName,
                                onValueChange = { folderName = it },
                                label = { Text("Folder Name", color = colors.dimInk) },
                                singleLine = true,
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedTextColor = colors.ink,
                                    unfocusedTextColor = colors.ink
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
                            Text("Cancel", color = colors.dimInk)
                        }
                    }
                )
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        // ── About ─────────────────────────────────────────────────────
        CockpitSectionHeader("System Info")
        Spacer(modifier = Modifier.height(8.dp))
        CockpitCard(modifier = Modifier.fillMaxWidth()) {
            AboutRow("App", "MotoCortex v2")
            AboutRow("Schema", "Room v2 (Offline SQLite)")
            AboutRow("License", "Apache 2.0")
            AboutRow("Min / Target SDK", "26 / 35")
        }

        Spacer(modifier = Modifier.height(104.dp))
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
private fun SettingsToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val colors = LocalCockpitColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = colors.ink,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(1f)
        )
        Spacer(modifier = Modifier.width(12.dp))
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

@Composable
private fun DetailChip(label: String, value: String) {
    val colors = LocalCockpitColors.current
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            color = colors.ink,
            style = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Bold).tabular()
        )
        Text(text = label, color = colors.dimInk, fontSize = 10.sp)
    }
}

@Composable
private fun AboutRow(label: String, value: String) {
    val colors = LocalCockpitColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(text = label, color = colors.dimInk, fontSize = 12.sp)
        Text(text = value, color = colors.subInk, fontSize = 12.sp, fontWeight = FontWeight.Medium)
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
    val colors = LocalCockpitColors.current
    var idlePct by remember { mutableDoubleStateOf(initialIdle) }
    var wotPct by remember { mutableDoubleStateOf(initialWot) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        title = { Text("TPS Calibration Wizard", color = colors.ink, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = if (isLive) {
                        "Live Raw PID 0111: ${rawTps?.let { String.format(java.util.Locale.US, "%.1f%%", it) } ?: "Waiting…"}"
                    } else {
                        "Connect ECU (Key ON, Engine OFF) to capture live raw TPS, or inspect bounds below."
                    },
                    color = if (isLive) colors.accent else colors.warn,
                    style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Bold).tabular()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Idle Closed TPS", color = colors.subInk, fontSize = 12.sp)
                        Text(
                            "${String.format(java.util.Locale.US, "%.1f", idlePct)}%",
                            color = colors.ink,
                            style = TextStyle(fontWeight = FontWeight.Bold).tabular()
                        )
                    }
                    Button(
                        onClick = { rawTps?.let { idlePct = it } },
                        enabled = rawTps != null,
                        colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.canvas)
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
                        Text("WOT Full-Open TPS", color = colors.subInk, fontSize = 12.sp)
                        Text(
                            "${String.format(java.util.Locale.US, "%.1f", wotPct)}%",
                            color = colors.ink,
                            style = TextStyle(fontWeight = FontWeight.Bold).tabular()
                        )
                    }
                    Button(
                        onClick = { rawTps?.let { wotPct = it } },
                        enabled = rawTps != null,
                        colors = ButtonDefaults.buttonColors(containerColor = colors.warn, contentColor = colors.canvas)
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
                colors = ButtonDefaults.buttonColors(containerColor = colors.secondary, contentColor = colors.canvas)
            ) {
                Text("Save Bounds", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = colors.dimInk)
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LogRefuelDialog(
    currentOdometer: Double,
    tankCapacityL: Double,
    remainingFuelL: Double,
    onDismiss: () -> Unit,
    onConfirm: (odometerKm: Double, litres: Double, isFullTank: Boolean, costInr: Double, applyVe: Boolean) -> Unit
) {
    val colors = LocalCockpitColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var isFullTank by remember { mutableStateOf(true) }
    var litresText by remember {
        mutableStateOf(String.format(java.util.Locale.US, "%.2f", (tankCapacityL - remainingFuelL).coerceAtLeast(1.0)))
    }
    var odometerText by remember { mutableStateOf(String.format(java.util.Locale.US, "%.1f", currentOdometer)) }
    var costText by remember { mutableStateOf("0") }
    var applyVe by remember { mutableStateOf(true) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = androidx.compose.ui.graphics.Color.Transparent,
        dragHandle = null
    ) {
        LiquidGlassSurface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            cornerRadius = 24.dp,
            borderColor = colors.secondary.copy(alpha = 0.5f),
            tintColor = colors.secondary,
            backdropBlur = true,
            contentPadding = PaddingValues(18.dp)
        ) {
            Text("Log Refuel", color = colors.ink, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold)
            Spacer(modifier = Modifier.height(10.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Full Tank Fill-Up", color = colors.ink, fontSize = 14.sp)
                    Switch(
                        checked = isFullTank,
                        onCheckedChange = { isFullTank = it },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = colors.canvas,
                            checkedTrackColor = colors.secondary
                        )
                    )
                }
                OutlinedTextField(
                    value = litresText,
                    onValueChange = { litresText = it },
                    label = { Text("Litres Added (L)", color = colors.dimInk) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = colors.accent,
                        unfocusedBorderColor = colors.hairlineBorder,
                        focusedTextColor = colors.ink,
                        unfocusedTextColor = colors.ink
                    )
                )
                OutlinedTextField(
                    value = odometerText,
                    onValueChange = { odometerText = it },
                    label = { Text("Odometer (km)", color = colors.dimInk) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = colors.accent,
                        unfocusedBorderColor = colors.hairlineBorder,
                        focusedTextColor = colors.ink,
                        unfocusedTextColor = colors.ink
                    )
                )
                OutlinedTextField(
                    value = costText,
                    onValueChange = { costText = it },
                    label = { Text("Cost (INR)", color = colors.dimInk) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = colors.accent,
                        unfocusedBorderColor = colors.hairlineBorder,
                        focusedTextColor = colors.ink,
                        unfocusedTextColor = colors.ink
                    )
                )
                if (isFullTank) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = applyVe,
                            onCheckedChange = { applyVe = it },
                            colors = CheckboxDefaults.colors(checkedColor = colors.accent)
                        )
                        Text("Calibrate Speed-Density VE factor", color = colors.subInk, fontSize = 12.sp)
                    }
                }
            }
            Spacer(modifier = Modifier.height(14.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TextButton(onClick = onDismiss, modifier = Modifier.weight(1f)) {
                    Text("Cancel", color = colors.subInk, fontWeight = FontWeight.Bold)
                }
                Button(
                    onClick = {
                        val litres = litresText.toDoubleOrNull() ?: 0.0
                        val odo = odometerText.toDoubleOrNull() ?: currentOdometer
                        val cost = costText.toDoubleOrNull() ?: 0.0
                        onConfirm(odo, litres, isFullTank, cost, applyVe)
                    },
                    modifier = Modifier.weight(1.4f),
                    colors = ButtonDefaults.buttonColors(containerColor = colors.secondary, contentColor = colors.canvas),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Save Fill", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

private fun countPids(json: String): Int {
    return try {
        org.json.JSONArray(json).length()
    } catch (_: Exception) {
        0
    }
}
