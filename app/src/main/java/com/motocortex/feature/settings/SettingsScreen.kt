package com.motocortex.feature.settings

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.text.input.KeyboardType
import com.motocortex.data.repository.DteCalibrationMath
import java.util.Locale
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.motocortex.core.bluetooth.ConnectionState
import androidx.compose.foundation.layout.PaddingValues
import com.motocortex.data.preferences.TelemetrySurfaceMetric
import com.motocortex.data.preferences.TelemetrySurfaceSelectionMath
import com.motocortex.ui.components.CockpitCard
import com.motocortex.ui.components.CockpitPageHeader
import com.motocortex.ui.components.CockpitPillButton
import com.motocortex.ui.components.MotoIcons
import com.motocortex.ui.theme.HudLayout
import com.motocortex.ui.theme.HudPalette
import com.motocortex.ui.theme.LiquidGlassMode
import com.motocortex.ui.theme.LiquidGlassSurface
import com.motocortex.ui.theme.LocalCockpitColors
import com.motocortex.ui.theme.tabular

private enum class SettingsCategory(
    val title: String,
    val subtitle: String
) {
    VISUALS("Visuals & HUD", "Layout, palette, Liquid Glass & overlays"),
    BIKE_CALIBRATION("Bike & Calibrations", "Active machine, gears, TPS, range/DTE & Mount IMU"),
    GARAGE_TOOLS("Garage & Chrono", "Refuel log, service intervals & chrono tests"),
    BACKUP("Backup & Restore", "Full .zip export & file-picker restore"),
    SYSTEM("System Info", "App version, storage & SDK targets")
}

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
    val latestExportResult by viewModel.latestExportResult.collectAsState()
    val restoreSummary by viewModel.restoreSummary.collectAsState()
    val backupBusy by viewModel.backupBusy.collectAsState()

    var selectedCategory by rememberSaveable { mutableStateOf<SettingsCategory?>(null) }
    var showTpsWizard by remember { mutableStateOf(false) }
    var showDteCalibrationDialog by remember { mutableStateOf(false) }
    var showRefuelDialog by remember { mutableStateOf(false) }
    var showAutoWidgetSheet by remember { mutableStateOf(false) }

    val context = LocalContext.current

    BackHandler(enabled = selectedCategory != null) {
        selectedCategory = null
    }

    val zipPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importDataFromUri(context, uri)
        }
    }

    LaunchedEffect(backupStatus) {
        backupStatus?.let { msg ->
            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
            viewModel.dismissBackupStatus()
        }
    }

    AnimatedContent(
        targetState = selectedCategory,
        transitionSpec = {
            if (targetState != null) {
                (slideInHorizontally { it / 5 } + fadeIn()) togetherWith
                    (slideOutHorizontally { -it / 6 } + fadeOut())
            } else {
                (slideInHorizontally { -it / 5 } + fadeIn()) togetherWith
                    (slideOutHorizontally { it / 6 } + fadeOut())
            }
        },
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas),
        label = "settingsCategoryTransition"
    ) { category ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            when (category) {
                null -> {
                    CockpitPageHeader(
                        title = "Settings",
                        subtitle = "Select a category to configure"
                    )

                    SettingsHubTile(
                        title = SettingsCategory.VISUALS.title,
                        subtitle = "${uiConfig.hudLayout.displayName} · ${uiConfig.hudPalette.displayName} · Glass ${uiConfig.liquidGlassMode.displayName}",
                        icon = MotoIcons.HudGauge,
                        accent = colors.accent,
                        onClick = { selectedCategory = SettingsCategory.VISUALS }
                    )
                    Spacer(modifier = Modifier.height(10.dp))

                    SettingsHubTile(
                        title = SettingsCategory.BIKE_CALIBRATION.title,
                        subtitle = activeProfile?.let {
                            "${it.bikeName} · ${it.currentOdometerKm.toInt()} km · ${it.gearCount}G"
                        } ?: SettingsCategory.BIKE_CALIBRATION.subtitle,
                        icon = MotoIcons.SettingsGear,
                        accent = colors.secondary,
                        onClick = { selectedCategory = SettingsCategory.BIKE_CALIBRATION }
                    )
                    Spacer(modifier = Modifier.height(10.dp))

                    SettingsHubTile(
                        title = SettingsCategory.GARAGE_TOOLS.title,
                        subtitle = SettingsCategory.GARAGE_TOOLS.subtitle,
                        icon = MotoIcons.FuelDrop,
                        accent = colors.accent,
                        onClick = { selectedCategory = SettingsCategory.GARAGE_TOOLS }
                    )
                    Spacer(modifier = Modifier.height(10.dp))

                    SettingsHubTile(
                        title = SettingsCategory.BACKUP.title,
                        subtitle = latestExportResult?.displayLocation ?: SettingsCategory.BACKUP.subtitle,
                        icon = MotoIcons.ArchiveZip,
                        accent = colors.warn,
                        onClick = { selectedCategory = SettingsCategory.BACKUP }
                    )
                    Spacer(modifier = Modifier.height(10.dp))

                    SettingsHubTile(
                        title = SettingsCategory.SYSTEM.title,
                        subtitle = "MotoCortex v2 · Room v2 · Android SDK 26–35",
                        icon = MotoIcons.Diagnostics,
                        accent = colors.subInk,
                        onClick = { selectedCategory = SettingsCategory.SYSTEM }
                    )
                }

                SettingsCategory.VISUALS -> {
                    CockpitPageHeader(
                        title = SettingsCategory.VISUALS.title,
                        subtitle = SettingsCategory.VISUALS.subtitle,
                        onBack = { selectedCategory = null }
                    )
                    CockpitCard(modifier = Modifier.fillMaxWidth()) {
                        SubGroupLabel("HUD Layout")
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

                        Spacer(modifier = Modifier.height(14.dp))
                        SubGroupLabel("Color Palette")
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

                        Spacer(modifier = Modifier.height(14.dp))
                        SubGroupLabel("Liquid Glass Tier")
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

                        Spacer(modifier = Modifier.height(12.dp))
                        HorizontalDivider(color = colors.hairlineBorder)
                        Spacer(modifier = Modifier.height(8.dp))
                        SettingsToggleRow("Top Shift Light LED Bar", uiConfig.shiftLightEnabled, viewModel::setShiftLightEnabled)
                        SettingsToggleRow("G-Force & Max Lean Pod", uiConfig.showGForcePod, viewModel::setShowGForcePod)
                        SettingsToggleRow("RIDE Mode (Simplify >30 km/h)", uiConfig.rideModeEnabled, viewModel::setRideModeEnabled)
                        SettingsToggleRow("Power Unit in kW (off = HP)", uiConfig.powerUnitKw, viewModel::setPowerUnitKw)
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    CockpitCard(modifier = Modifier.fillMaxWidth()) {
                        SubGroupLabel("Android Auto & Home Widget")
                        Text(
                            text = "Auto App: ${uiConfig.autoAppMetrics.size}/10 attributes · Home/Split Widget: ${uiConfig.widgetMetrics.size}/${TelemetrySurfaceSelectionMath.MAX_WIDGET_METRICS} tiles.",
                            color = colors.subInk,
                            fontSize = 12.sp,
                            lineHeight = 17.sp
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        CockpitPillButton(
                            text = "Configure Auto & Widget Fields",
                            icon = MotoIcons.TripsRoute,
                            accent = colors.accent,
                            selected = true,
                            onClick = { showAutoWidgetSheet = true },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                SettingsCategory.BIKE_CALIBRATION -> {
                    CockpitPageHeader(
                        title = SettingsCategory.BIKE_CALIBRATION.title,
                        subtitle = SettingsCategory.BIKE_CALIBRATION.subtitle,
                        onBack = { selectedCategory = null }
                    )
                    CockpitCard(modifier = Modifier.fillMaxWidth()) {
                        SubGroupLabel("Active Motorcycle")
                        var profileDropdownExpanded by remember { mutableStateOf(false) }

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
                                        text = activeProfile?.bikeName ?: "No profile — tap + Add New Bike",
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
                            val estimatedDteKm = (profile.remainingFuelL * profile.baselineMileageKmL)
                                .coerceAtLeast(0.0).toInt()
                            Spacer(modifier = Modifier.height(12.dp))
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                DetailChip("Tank", "${String.format(Locale.US, "%.1f", profile.fuelTankCapacityL)}L")
                                DetailChip("Fuel", "${String.format(Locale.US, "%.2f", profile.remainingFuelL)}L")
                                DetailChip("Range", "${estimatedDteKm}km")
                                DetailChip("Odo", "${profile.currentOdometerKm.toInt()}km")
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                DetailChip("Gears", profile.gearCount.toString())
                                DetailChip("TPS", "${profile.tpsIdlePct.toInt()}-${profile.tpsWotPct.toInt()}%")
                                DetailChip("VE", "x${String.format(Locale.US, "%.2f", profile.veCorrectionFactor)}")
                                DetailChip("PIDs", countPids(profile.supportedPidsJson).toString())
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))
                        Button(
                            onClick = onNavigateToProfileSetup,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(44.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.accent,
                                contentColor = colors.canvas
                            ),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("+ Add New Bike Profile", fontWeight = FontWeight.ExtraBold)
                        }

                        Spacer(modifier = Modifier.height(14.dp))
                        HorizontalDivider(color = colors.hairlineBorder)
                        Spacer(modifier = Modifier.height(10.dp))
                        SubGroupLabel("Sensor & Drivetrain Wizards")
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            CockpitPillButton(
                                text = "Gears",
                                icon = MotoIcons.SettingsGear,
                                onClick = onNavigateToGearCalibration,
                                modifier = Modifier.weight(1f)
                            )
                            CockpitPillButton(
                                text = "TPS",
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
                                text = "Range / DTE",
                                icon = MotoIcons.FuelDrop,
                                accent = colors.secondary,
                                onClick = { showDteCalibrationDialog = true },
                                modifier = Modifier.weight(1f)
                            )
                        }

                        Spacer(modifier = Modifier.height(14.dp))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(text = "Voltage Harness Offset", color = colors.subInk, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                            Text(
                                text = String.format(java.util.Locale.US, "+%.1fV", voltageOffset),
                                color = colors.accent,
                                style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Bold).tabular()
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

                        HorizontalDivider(color = colors.hairlineBorder)
                        Spacer(modifier = Modifier.height(8.dp))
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
                                    "Listening on UDP :${externalImuStatus.port} · Phone IMU active until packets arrive"
                                },
                                color = if (externalImuStatus.active) colors.secondary else colors.dimInk,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        HorizontalDivider(color = colors.hairlineBorder)
                        Spacer(modifier = Modifier.height(10.dp))
                        SubGroupLabel("Daily Peaks (${dailyPeaks.dateKey})")
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            DetailChip("Max L", "${String.format(java.util.Locale.US, "%.1f", dailyPeaks.maxLeftLeanDeg)}°")
                            DetailChip("Max R", "${String.format(java.util.Locale.US, "%.1f", dailyPeaks.maxRightLeanDeg)}°")
                            DetailChip("Peak G", String.format(java.util.Locale.US, "%.2fg", maxOf(dailyPeaks.peakBrakingG, dailyPeaks.peakLateralG)))
                            TextButton(onClick = { viewModel.resetDailyLeanPeaks() }) {
                                Text("Reset", color = colors.warn, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                SettingsCategory.GARAGE_TOOLS -> {
                    CockpitPageHeader(
                        title = SettingsCategory.GARAGE_TOOLS.title,
                        subtitle = SettingsCategory.GARAGE_TOOLS.subtitle,
                        onBack = { selectedCategory = null }
                    )
                    CockpitCard(modifier = Modifier.fillMaxWidth()) {
                        val remFuel = activeProfile?.remainingFuelL ?: 0.0
                        val tankCap = activeProfile?.fuelTankCapacityL ?: 14.0
                        val baseKmL = activeProfile?.baselineMileageKmL ?: 40.0
                        val estDte = (remFuel * baseKmL).coerceAtLeast(0.0).toInt()
                        SubGroupLabel("Fueling & Economy")
                        Text(
                            text = "Tank: ${String.format(Locale.US, "%.2f", remFuel)} / ${String.format(Locale.US, "%.1f", tankCap)} L · Est. Range: $estDte km (${String.format(Locale.US, "%.1f", baseKmL)} km/L baseline).",
                            color = colors.subInk,
                            fontSize = 12.sp,
                            lineHeight = 17.sp
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            CockpitPillButton(
                                text = "Calibrate DTE",
                                icon = MotoIcons.ThrottleDial,
                                onClick = { showDteCalibrationDialog = true },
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
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    CockpitCard(modifier = Modifier.fillMaxWidth()) {
                        SubGroupLabel("Maintenance & Timed Runs")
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
                        Spacer(modifier = Modifier.height(8.dp))
                        CockpitPillButton(
                            text = "Auto & Widget Attributes (${uiConfig.widgetMetrics.size} tiles)",
                            icon = MotoIcons.HudGauge,
                            onClick = { showAutoWidgetSheet = true },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                SettingsCategory.BACKUP -> {
                    CockpitPageHeader(
                        title = SettingsCategory.BACKUP.title,
                        subtitle = SettingsCategory.BACKUP.subtitle,
                        onBack = { selectedCategory = null }
                    )
                    CockpitCard(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "Packages all bike profiles, Range/DTE & fuel calibration, Android Auto & Widget attribute selections, gear ratios, TPS bounds, Mount IMU calibration, HUD visuals & route viewer mode, trips, GPS traces, fuel logs, service logs, and performance runs into a single .zip in Downloads.",
                            color = colors.subInk,
                            fontSize = 12.sp,
                            lineHeight = 18.sp
                        )
                        Spacer(modifier = Modifier.height(14.dp))

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            CockpitPillButton(
                                text = if (backupBusy) "Working…" else "Export ZIP",
                                onClick = { if (!backupBusy) viewModel.exportData(context) },
                                modifier = Modifier.weight(1f)
                            )
                            CockpitPillButton(
                                text = "Import ZIP",
                                accent = colors.warn,
                                onClick = {
                                    if (!backupBusy) {
                                        zipPickerLauncher.launch(
                                            arrayOf(
                                                "application/zip",
                                                "application/x-zip-compressed",
                                                "application/octet-stream",
                                                "*/*"
                                            )
                                        )
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }

                        latestExportResult?.let { exported ->
                            Spacer(modifier = Modifier.height(12.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${exported.displayLocation} (${exported.entryCount} files)",
                                    color = colors.secondary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(onClick = { viewModel.shareLatestBackup(context) }) {
                                    Text("Share ZIP", color = colors.accent, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }

                SettingsCategory.SYSTEM -> {
                    CockpitPageHeader(
                        title = SettingsCategory.SYSTEM.title,
                        subtitle = SettingsCategory.SYSTEM.subtitle,
                        onBack = { selectedCategory = null }
                    )
                    CockpitCard(modifier = Modifier.fillMaxWidth()) {
                        AboutRow("Application", "MotoCortex v2")
                        AboutRow("Database Engine", "Room v2 (Offline SQLite)")
                        AboutRow("Backup Format", "motocortex-backup-v2 (.zip)")
                        AboutRow("Min / Target SDK", "26 / 35")
                        AboutRow("Telemetry Transport", "Offline OBD-II Classic + Dual GPS")
                    }
                }
            }

            Spacer(modifier = Modifier.height(104.dp))
        }
    }

    restoreSummary?.let { summary ->
        AlertDialog(
            onDismissRequest = { viewModel.finishRestoreAndRelaunch(context) },
            containerColor = colors.surface,
            title = {
                Text("Backup Restored", color = colors.secondary, fontWeight = FontWeight.Bold)
            },
            text = {
                val rangeNote = summary.calibratedDteKm?.let { dte ->
                    val remStr = summary.remainingFuelL?.let { String.format(Locale.US, "%.2f", it) } ?: "--"
                    "\nRestored Range: $dte km ($remStr L remaining)."
                } ?: ""
                Text(
                    text = "Loaded ${summary.profileCount} bike profile(s), ${summary.tripCount} trip(s), " +
                        "${summary.fuelLogCount} fuel log(s), ${summary.serviceCount} service log(s), " +
                        "${summary.perfRunCount} perf run(s), and ${summary.prefFilesRestored.size} calibration/UI preference file(s).$rangeNote\n\n" +
                        "MotoCortex will relaunch cleanly to apply the restored database.",
                    color = colors.subInk,
                    fontSize = 13.sp,
                    lineHeight = 18.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = { viewModel.finishRestoreAndRelaunch(context) },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.accent,
                        contentColor = colors.canvas
                    )
                ) {
                    Text("Relaunch Now", fontWeight = FontWeight.Bold)
                }
            }
        )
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

    if (showDteCalibrationDialog) {
        CalibrateRangeDteDialog(
            bikeName = activeProfile?.bikeName ?: "Active Bike",
            tankCapacityL = activeProfile?.fuelTankCapacityL ?: 14.0,
            currentRemainingFuelL = activeProfile?.remainingFuelL ?: 14.0,
            currentBaselineKmL = activeProfile?.baselineMileageKmL ?: 40.0,
            onDismiss = { showDteCalibrationDialog = false },
            onApply = { targetDteKm, baselineKmL ->
                viewModel.calibrateRangeDte(targetDteKm, baselineKmL)
                showDteCalibrationDialog = false
            }
        )
    }

    if (showAutoWidgetSheet) {
        AutoWidgetAttributesDialog(
            selectedAutoMetrics = uiConfig.autoAppMetrics,
            selectedWidgetMetrics = uiConfig.widgetMetrics,
            onToggleAuto = { viewModel.toggleAutoSurfaceMetric(it) },
            onToggleWidget = { viewModel.toggleWidgetSurfaceMetric(it) },
            onReset = { viewModel.resetAutoAndWidgetMetrics() },
            onDismiss = { showAutoWidgetSheet = false }
        )
    }

    if (showRefuelDialog) {
        LogRefuelDialog(
            currentOdometer = activeProfile?.currentOdometerKm ?: 0.0,
            tankCapacityL = activeProfile?.fuelTankCapacityL ?: 14.0,
            remainingFuelL = activeProfile?.remainingFuelL ?: 14.0,
            baselineMileageKmL = activeProfile?.baselineMileageKmL ?: 40.0,
            onDismiss = { showRefuelDialog = false },
            onConfirm = { odo, litres, fullTank, cost, applyVe ->
                viewModel.logRefuel(odo, litres, fullTank, cost, applyVe)
                showRefuelDialog = false
            }
        )
    }
}

@Composable
private fun SettingsHubTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accent: Color,
    onClick: () -> Unit
) {
    val colors = LocalCockpitColors.current
    CockpitCard(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(20.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = colors.ink,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    color = colors.dimInk,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                imageVector = MotoIcons.ChevronRight,
                contentDescription = "Open $title",
                tint = colors.subInk,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun SubGroupLabel(label: String) {
    val colors = LocalCockpitColors.current
    Text(
        text = label,
        color = colors.subInk,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(bottom = 6.dp)
    )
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

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun AutoWidgetAttributesDialog(
    selectedAutoMetrics: List<TelemetrySurfaceMetric>,
    selectedWidgetMetrics: List<TelemetrySurfaceMetric>,
    onToggleAuto: (TelemetrySurfaceMetric) -> Unit,
    onToggleWidget: (TelemetrySurfaceMetric) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LocalCockpitColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color.Transparent,
        dragHandle = null
    ) {
        LiquidGlassSurface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            cornerRadius = 24.dp,
            borderColor = colors.accent.copy(alpha = 0.5f),
            tintColor = colors.accent,
            backdropBlur = true,
            contentPadding = PaddingValues(18.dp)
        ) {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    text = "Android Auto & Widget Fields",
                    color = colors.ink,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Choose what appears when you tap MotoCortex in Android Auto, and pick up to ${TelemetrySurfaceSelectionMath.MAX_WIDGET_METRICS} of those for your Home / Split-Screen widget beside Maps.",
                    color = colors.subInk,
                    fontSize = 12.sp,
                    lineHeight = 17.sp
                )

                Spacer(modifier = Modifier.height(12.dp))
                SubGroupLabel("1. Android Auto App (${selectedAutoMetrics.size}/${TelemetrySurfaceMetric.entries.size})")
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    TelemetrySurfaceMetric.entries.forEach { metric ->
                        val active = metric in selectedAutoMetrics
                        CockpitPillButton(
                            text = metric.shortLabel,
                            selected = active,
                            onClick = { onToggleAuto(metric) }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))
                SubGroupLabel("2. Home / Split Widget (${selectedWidgetMetrics.size}/${TelemetrySurfaceSelectionMath.MAX_WIDGET_METRICS} max)")
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    selectedAutoMetrics.forEach { metric ->
                        val active = metric in selectedWidgetMetrics
                        CockpitPillButton(
                            text = metric.shortLabel,
                            accent = colors.secondary,
                            selected = active,
                            onClick = { onToggleWidget(metric) }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))
                Surface(
                    color = colors.surfaceVariant.copy(alpha = 0.72f),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(0.75.dp, colors.accent.copy(alpha = 0.3f))
                ) {
                    Text(
                        text = "Android Auto tip: On the phone connected to your head unit, open Android Auto settings → tap Version 10 times → Developer settings → enable Unknown sources so MotoCortex appears in the car app drawer.",
                        color = colors.subInk,
                        fontSize = 11.sp,
                        lineHeight = 16.sp,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TextButton(onClick = onReset, modifier = Modifier.weight(1f)) {
                        Text("Reset", color = colors.warn, fontWeight = FontWeight.Bold)
                    }
                    Button(
                        onClick = onDismiss,
                        modifier = Modifier.weight(1.4f),
                        colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.canvas),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Done", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CalibrateRangeDteDialog(
    bikeName: String,
    tankCapacityL: Double,
    currentRemainingFuelL: Double,
    currentBaselineKmL: Double,
    onDismiss: () -> Unit,
    onApply: (targetDteKm: Double, baselineMileageKmL: Double) -> Unit
) {
    val colors = LocalCockpitColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val initialDte = (currentRemainingFuelL * currentBaselineKmL).coerceAtLeast(0.0)
    var dteText by remember { mutableStateOf(String.format(Locale.US, "%.0f", initialDte)) }
    var baselineText by remember { mutableStateOf(String.format(Locale.US, "%.1f", currentBaselineKmL)) }

    val parsedDte = dteText.toDoubleOrNull()
    val parsedBaseline = baselineText.toDoubleOrNull()
    val preview = if (parsedDte != null && parsedDte >= 0.0 && parsedBaseline != null && parsedBaseline >= 5.0) {
        DteCalibrationMath.computeFromTargetDte(
            targetDteKm = parsedDte,
            baselineMileageKmL = parsedBaseline,
            tankCapacityL = tankCapacityL
        )
    } else null

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color.Transparent,
        dragHandle = null
    ) {
        LiquidGlassSurface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            cornerRadius = 24.dp,
            borderColor = colors.accent.copy(alpha = 0.5f),
            tintColor = colors.accent,
            backdropBlur = true,
            contentPadding = PaddingValues(18.dp)
        ) {
            Text("Calibrate Range (DTE)", color = colors.ink, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold)
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "$bikeName · Current: ${String.format(Locale.US, "%.2f", currentRemainingFuelL)} L / ${String.format(Locale.US, "%.1f", tankCapacityL)} L (${initialDte.toInt()} km)",
                color = colors.subInk,
                fontSize = 12.sp
            )
            Spacer(modifier = Modifier.height(10.dp))

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = dteText,
                    onValueChange = { dteText = it },
                    label = { Text("Bike Cluster Range / DTE (km)", color = colors.dimInk) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = colors.accent,
                        unfocusedBorderColor = colors.hairlineBorder,
                        focusedTextColor = colors.ink,
                        unfocusedTextColor = colors.ink
                    )
                )
                OutlinedTextField(
                    value = baselineText,
                    onValueChange = { baselineText = it },
                    label = { Text("Cluster Avg Economy (km/L)", color = colors.dimInk) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = colors.accent,
                        unfocusedBorderColor = colors.hairlineBorder,
                        focusedTextColor = colors.ink,
                        unfocusedTextColor = colors.ink
                    )
                )

                Surface(
                    color = colors.surfaceVariant.copy(alpha = 0.72f),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(0.75.dp, colors.accent.copy(alpha = 0.35f))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (preview != null) {
                            Text(
                                text = "Calibrated Tank: ${String.format(Locale.US, "%.2f", preview.remainingFuelL)} L → Range: ${preview.resultingDteKm.toInt()} km",
                                color = colors.secondary,
                                style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Bold).tabular()
                            )
                            if (preview.wasClampedToTank) {
                                Text(
                                    text = "Requested range exceeds full tank (${String.format(Locale.US, "%.1f", tankCapacityL)} L) — clamped to full.",
                                    color = colors.warn,
                                    fontSize = 11.sp
                                )
                            } else {
                                Text(
                                    text = "Live fuel burn while riding & future Log Refuel additions will update from this level automatically.",
                                    color = colors.subInk,
                                    fontSize = 11.sp,
                                    lineHeight = 15.sp
                                )
                            }
                        } else {
                            Text(
                                text = "Enter valid range (>= 0 km) and baseline economy (>= 5 km/L).",
                                color = colors.warn,
                                fontSize = 11.sp
                            )
                        }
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
                        if (parsedDte != null && parsedBaseline != null) {
                            onApply(parsedDte, parsedBaseline)
                        }
                    },
                    enabled = preview != null,
                    modifier = Modifier.weight(1.4f),
                    colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.canvas),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Sync Range", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LogRefuelDialog(
    currentOdometer: Double,
    tankCapacityL: Double,
    remainingFuelL: Double,
    baselineMileageKmL: Double,
    onDismiss: () -> Unit,
    onConfirm: (odometerKm: Double, litres: Double, isFullTank: Boolean, costInr: Double, applyVe: Boolean) -> Unit
) {
    val colors = LocalCockpitColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var isFullTank by remember { mutableStateOf(true) }
    var litresText by remember {
        mutableStateOf(String.format(Locale.US, "%.2f", (tankCapacityL - remainingFuelL).coerceAtLeast(1.0)))
    }
    var odometerText by remember { mutableStateOf(String.format(Locale.US, "%.1f", currentOdometer)) }
    var costText by remember { mutableStateOf("0") }
    var applyVe by remember { mutableStateOf(true) }

    val parsedLitres = litresText.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
    val projectedFuelL = if (isFullTank) {
        tankCapacityL
    } else {
        (remainingFuelL + parsedLitres).coerceIn(0.0, tankCapacityL)
    }
    val projectedDteKm = (projectedFuelL * baselineMileageKmL).coerceAtLeast(0.0).toInt()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color.Transparent,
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
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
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
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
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
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = colors.accent,
                        unfocusedBorderColor = colors.hairlineBorder,
                        focusedTextColor = colors.ink,
                        unfocusedTextColor = colors.ink
                    )
                )
                Surface(
                    color = colors.surfaceVariant.copy(alpha = 0.72f),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(0.75.dp, colors.secondary.copy(alpha = 0.35f))
                ) {
                    Text(
                        text = "After Fill: ${String.format(Locale.US, "%.2f", projectedFuelL)} / ${String.format(Locale.US, "%.1f", tankCapacityL)} L · Est. Range: ~$projectedDteKm km",
                        color = colors.secondary,
                        style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Bold).tabular(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                    )
                }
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
