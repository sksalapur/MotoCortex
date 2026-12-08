package com.motocortex.feature.diagnostics

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.motocortex.core.bluetooth.ConnectionState
import com.motocortex.core.obd.IsoTpDtcParser.FreezeFrameSnapshot
import com.motocortex.data.local.entity.DtcEntity
import com.motocortex.data.repository.ActiveDtc
import com.motocortex.data.repository.DtcHistoryItem
import com.motocortex.ui.components.CockpitCard
import com.motocortex.ui.components.CockpitPageHeader
import com.motocortex.ui.components.MotoIcons
import com.motocortex.ui.theme.LocalCockpitColors
import com.motocortex.ui.theme.tabular
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Diagnostics screen:
 * - Active ECU Scan tab (Modes 03 Confirmed, 07 Pending, 0A Permanent + Mode 02 Freeze Frame + offline search)
 * - Persistent Fault History tab (`dtc_history` with ACTIVE/CLEARED tracking & expandable fix steps)
 * - Safety Hold-to-Clear (3s press + confirmation dialog)
 */
@Composable
fun DiagnosticsScreen(
    viewModel: DiagnosticsViewModel = hiltViewModel()
) {
    val colors = LocalCockpitColors.current
    val connectionState by viewModel.connectionState.collectAsState()
    val scanState by viewModel.scanState.collectAsState()
    val searchQuery by viewModel.searchQuery.collectAsState()
    val searchResults by viewModel.searchResults.collectAsState()
    val dtcHistory by viewModel.dtcHistory.collectAsState()

    var selectedTab by remember { mutableIntStateOf(0) } // 0 = Active Scan, 1 = Fault History
    var showClearDialog by remember { mutableStateOf(false) }
    val isConnected = connectionState is ConnectionState.Live

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas)
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        CockpitPageHeader(
            title = "Diagnostics",
            subtitle = if (isConnected) "ECU online — Modes 03/07/0A + Freeze Frame ready"
            else "185 SAE J2012 codes searchable offline · Fault log active"
        )

        // Active Scan vs History Tab Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(colors.surface)
                .border(0.75.dp, colors.hairlineBorder, RoundedCornerShape(12.dp))
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            TabPill(
                label = "Active ECU Scan",
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                modifier = Modifier.weight(1f)
            )
            TabPill(
                label = "Fault History (${dtcHistory.size})",
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        if (selectedTab == 0) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { viewModel.updateSearch(it) },
                modifier = Modifier.fillMaxWidth(),
                placeholder = {
                    Text("Search SAE / bike codes (e.g. P0133, C0031, TPS)…", color = colors.dimInk)
                },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = colors.accent,
                    unfocusedBorderColor = colors.hairlineBorder,
                    focusedTextColor = colors.ink,
                    unfocusedTextColor = colors.ink,
                    cursorColor = colors.accent
                ),
                shape = RoundedCornerShape(12.dp),
                singleLine = true
            )

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Button(
                    onClick = { viewModel.scanDtcs() },
                    enabled = isConnected && scanState !is ScanState.Scanning,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.accent,
                        contentColor = colors.canvas,
                        disabledContainerColor = colors.accentDim
                    ),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(
                        text = if (scanState is ScanState.Scanning) "Scanning…" else "Scan ECU",
                        fontWeight = FontWeight.Bold
                    )
                }

                HoldToClearButton(
                    enabled = isConnected && scanState is ScanState.Results,
                    onHoldComplete = { showClearDialog = true },
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 104.dp)
            ) {
                if (searchQuery.isNotBlank()) {
                    item {
                        Text(
                            text = if (searchResults.isEmpty()) "No matching offline codes"
                            else "Offline Reference Matches (${searchResults.size})",
                            color = colors.subInk,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                    items(searchResults, key = { "db_${it.code}" }) { dtc ->
                        DtcDatabaseCard(dtc = dtc)
                    }
                }

                when (val state = scanState) {
                    is ScanState.Idle -> item { ScanPrompt(isConnected = isConnected) }
                    is ScanState.Scanning -> item { ScanningIndicator() }
                    is ScanState.NoCodes -> item { NoCodesFound() }
                    is ScanState.Results -> {
                        item {
                            Text(
                                text = "ECU Fault Codes (${state.dtcs.size})",
                                color = colors.danger,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        items(state.dtcs, key = { "act_${it.mode}_${it.code}" }) { dtc ->
                            ActiveDtcCard(dtc = dtc)
                        }
                    }
                    is ScanState.Error -> item { ErrorCard(message = state.message) }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 104.dp)
            ) {
                if (dtcHistory.isEmpty()) {
                    item {
                        CockpitCard(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = "No logged fault history yet",
                                color = colors.ink,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Detected Confirmed, Pending, and Permanent codes along with Mode 02 freeze frames are automatically archived here across rides.",
                                color = colors.subInk,
                                fontSize = 12.sp
                            )
                        }
                    }
                } else {
                    items(dtcHistory, key = { "hist_${it.id}" }) { item ->
                        DtcHistoryCard(item = item)
                    }
                }
            }
        }
    }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            containerColor = colors.surface,
            titleContentColor = colors.ink,
            textContentColor = colors.subInk,
            title = { Text("Clear All Fault Codes?") },
            text = {
                Text(
                    "Sends OBD-II Mode 04 to erase MIL/DTCs and freeze frame data on the ECU and marks active history records cleared."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearDialog = false
                        viewModel.clearDtcs()
                    }
                ) {
                    Text("CLEAR CODES", color = colors.danger, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) {
                    Text("Cancel", color = colors.subInk)
                }
            }
        )
    }
}

@Composable
private fun TabPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalCockpitColors.current
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(9.dp))
            .background(if (selected) colors.accent else colors.surface)
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (selected) colors.canvas else colors.subInk,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun HoldToClearButton(
    enabled: Boolean,
    onHoldComplete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalCockpitColors.current
    var holdProgress by remember { mutableFloatStateOf(0f) }
    var isHolding by remember { mutableStateOf(false) }

    val animatedProgress by animateFloatAsState(
        targetValue = holdProgress,
        animationSpec = tween(100),
        label = "holdProgress"
    )

    LaunchedEffect(isHolding) {
        if (isHolding) {
            holdProgress = 0f
            val startTime = System.currentTimeMillis()
            while (isHolding) {
                val elapsed = System.currentTimeMillis() - startTime
                holdProgress = (elapsed / 3000f).coerceIn(0f, 1f)
                if (holdProgress >= 1f) {
                    isHolding = false
                    onHoldComplete()
                    holdProgress = 0f
                    break
                }
                delay(50)
            }
        } else {
            holdProgress = 0f
        }
    }

    Box(
        modifier = modifier
            .height(48.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (enabled) colors.danger.copy(alpha = 0.2f) else colors.surface)
            .then(
                if (enabled) {
                    Modifier.pointerInput(Unit) {
                        detectTapGestures(
                            onPress = {
                                isHolding = true
                                tryAwaitRelease()
                                isHolding = false
                            }
                        )
                    }
                } else Modifier
            ),
        contentAlignment = Alignment.Center
    ) {
        if (animatedProgress > 0f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(colors.danger.copy(alpha = animatedProgress * 0.4f))
            )
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (animatedProgress > 0f) {
                CircularProgressIndicator(
                    progress = { animatedProgress },
                    modifier = Modifier.size(18.dp),
                    color = colors.danger,
                    trackColor = colors.danger.copy(alpha = 0.2f),
                    strokeWidth = 2.dp,
                    strokeCap = StrokeCap.Round
                )
                Spacer(modifier = Modifier.width(8.dp))
            }
            Text(
                text = if (animatedProgress > 0f) "Hold…" else "Clear Codes",
                color = if (enabled) colors.danger else colors.dimInk,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun ActiveDtcCard(dtc: ActiveDtc) {
    val colors = LocalCockpitColors.current
    var expanded by remember { mutableStateOf(true) }

    CockpitCard(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { expanded = !expanded }
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = dtc.code,
                    color = colors.accent,
                    style = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.Bold).tabular()
                )
                ModeBadge(mode = dtc.mode)
            }
            SeverityBadge(severity = dtc.severity)
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = dtc.description,
            color = colors.ink,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            text = "${dtc.category} · Tap for technical cause & freeze frame",
            color = colors.dimInk,
            fontSize = 11.sp
        )

        AnimatedVisibility(visible = expanded) {
            Column(modifier = Modifier.padding(top = 8.dp)) {
                HorizontalDivider(color = colors.hairlineBorder)
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = dtc.longDescription,
                    color = colors.subInk,
                    fontSize = 12.sp
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Action: ${dtc.suggestedAction}",
                    color = colors.ink,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
                dtc.freezeFrame?.let { ff ->
                    Spacer(modifier = Modifier.height(8.dp))
                    FreezeFrameChips(ff)
                }
            }
        }
    }
}

@Composable
private fun DtcHistoryCard(item: DtcHistoryItem) {
    val colors = LocalCockpitColors.current
    var expanded by remember { mutableStateOf(false) }
    val fmt = remember { SimpleDateFormat("dd MMM HH:mm", Locale.getDefault()) }

    CockpitCard(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { expanded = !expanded }
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = item.code,
                    color = colors.accent,
                    style = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.Bold).tabular()
                )
                ModeBadge(mode = item.mode)
                StatusPill(status = item.status)
            }
            SeverityBadge(severity = item.severity)
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = item.shortDescription,
            color = colors.ink,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium
        )
        Spacer(modifier = Modifier.height(3.dp))
        val timeText = buildString {
            append("Detected ${fmt.format(Date(item.detectedAtMs))}")
            item.clearedAtMs?.let { append(" · Cleared ${fmt.format(Date(it))}") }
        }
        Text(text = timeText, color = colors.dimInk, fontSize = 11.sp)

        AnimatedVisibility(visible = expanded) {
            Column(modifier = Modifier.padding(top = 8.dp)) {
                HorizontalDivider(color = colors.hairlineBorder)
                Spacer(modifier = Modifier.height(6.dp))
                Text(text = item.longDescription, color = colors.subInk, fontSize = 12.sp)
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Action: ${item.suggestedAction}",
                    color = colors.ink,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
                item.freezeFrame?.let { ff ->
                    Spacer(modifier = Modifier.height(8.dp))
                    FreezeFrameChips(ff)
                }
            }
        }
    }
}

@Composable
private fun DtcDatabaseCard(dtc: DtcEntity) {
    val colors = LocalCockpitColors.current
    var expanded by remember { mutableStateOf(false) }

    CockpitCard(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { expanded = !expanded }
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = dtc.code,
                    color = colors.accent,
                    style = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Bold).tabular()
                )
                Text(
                    text = dtc.category.uppercase(),
                    color = colors.dimInk,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
            SeverityBadge(severity = dtc.severity)
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = dtc.shortDescription,
            color = colors.ink,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = if (expanded) dtc.longDescription else dtc.suggestedAction,
            color = colors.subInk,
            fontSize = 12.sp
        )
        if (expanded) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Suggested check: ${dtc.suggestedAction}",
                color = colors.ink,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FreezeFrameChips(ff: FreezeFrameSnapshot) {
    val colors = LocalCockpitColors.current
    Text(
        text = "FREEZE FRAME (MODE 02)",
        color = colors.accent,
        fontSize = 10.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.8.sp
    )
    Spacer(modifier = Modifier.height(4.dp))
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        ff.rpm?.let { FreezeChip("RPM", "$it") }
        ff.speedKmh?.let { FreezeChip("SPEED", "$it km/h") }
        ff.coolantTempC?.let { FreezeChip("COOLANT", "${it}°C") }
        ff.throttlePct?.let { FreezeChip("TPS", "$it%") }
        ff.engineLoadPct?.let { FreezeChip("LOAD", "$it%") }
    }
}

@Composable
private fun FreezeChip(label: String, value: String) {
    val colors = LocalCockpitColors.current
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(colors.canvas)
            .border(0.75.dp, colors.hairlineBorder, RoundedCornerShape(8.dp))
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Text(text = label, color = colors.dimInk, fontSize = 9.sp, fontWeight = FontWeight.Bold)
        Text(
            text = value,
            color = colors.ink,
            style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Bold).tabular()
        )
    }
}

@Composable
private fun ModeBadge(mode: String) {
    val colors = LocalCockpitColors.current
    val color = when (mode) {
        "CONFIRMED" -> colors.danger
        "PENDING" -> colors.warn
        else -> colors.accent
    }
    Text(
        text = mode,
        color = color,
        fontSize = 9.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier
            .background(color.copy(alpha = 0.14f), RoundedCornerShape(4.dp))
            .padding(horizontal = 5.dp, vertical = 2.dp)
    )
}

@Composable
private fun StatusPill(status: String) {
    val colors = LocalCockpitColors.current
    val isActive = status == "ACTIVE"
    val color = if (isActive) colors.danger else colors.secondary
    Text(
        text = status,
        color = color,
        fontSize = 9.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier
            .background(color.copy(alpha = 0.14f), RoundedCornerShape(4.dp))
            .padding(horizontal = 5.dp, vertical = 2.dp)
    )
}

@Composable
private fun SeverityBadge(severity: String) {
    val colors = LocalCockpitColors.current
    val (color, label) = when (severity) {
        "Critical" -> colors.danger to "CRITICAL"
        "Warning" -> colors.warn to "WARNING"
        else -> colors.secondary to "INFO"
    }
    Text(
        text = label,
        color = color,
        fontSize = 10.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier
            .background(color.copy(alpha = 0.15f), RoundedCornerShape(4.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp)
    )
}

@Composable
private fun ScanPrompt(isConnected: Boolean) {
    val colors = LocalCockpitColors.current
    CockpitCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = MotoIcons.Diagnostics,
                contentDescription = null,
                tint = colors.accent,
                modifier = Modifier.size(40.dp)
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = if (isConnected) "Tap 'Scan ECU' for Modes 03, 07, 0A & Freeze Frame"
                else "Search 185+ DTC codes above or view Fault History tab",
                color = colors.subInk,
                fontSize = 13.sp
            )
        }
    }
}

@Composable
private fun ScanningIndicator() {
    val colors = LocalCockpitColors.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 40.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator(
                color = colors.accent,
                modifier = Modifier.size(48.dp)
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "Scanning ECU (Modes 03 / 07 / 0A)…",
                color = colors.accent,
                fontSize = 14.sp
            )
        }
    }
}

@Composable
private fun NoCodesFound() {
    val colors = LocalCockpitColors.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.secondary.copy(alpha = 0.1f), RoundedCornerShape(16.dp))
            .padding(vertical = 32.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "OK",
                color = colors.secondary,
                fontSize = 28.sp,
                fontWeight = FontWeight.Black
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "No Fault Codes Detected",
                color = colors.secondary,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Confirmed, Pending & Permanent checks passed",
                color = colors.subInk,
                fontSize = 13.sp
            )
        }
    }
}

@Composable
private fun ErrorCard(message: String) {
    val colors = LocalCockpitColors.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.danger.copy(alpha = 0.1f), RoundedCornerShape(12.dp))
            .padding(16.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = "Scan failed: $message",
            color = colors.danger,
            fontSize = 14.sp
        )
    }
}
