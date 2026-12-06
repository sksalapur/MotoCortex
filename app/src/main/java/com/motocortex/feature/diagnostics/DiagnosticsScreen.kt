package com.motocortex.feature.diagnostics

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.motocortex.core.bluetooth.ConnectionState
import com.motocortex.data.local.entity.DtcEntity
import com.motocortex.data.repository.ActiveDtc
import com.motocortex.ui.components.CockpitCard
import com.motocortex.ui.components.CockpitPageHeader
import com.motocortex.ui.components.MotoIcons
import com.motocortex.ui.theme.LocalCockpitColors
import com.motocortex.ui.theme.tabular
import androidx.compose.material3.Icon
import androidx.compose.ui.text.TextStyle
import kotlinx.coroutines.delay

/**
 * Diagnostics screen for DTC scanning, viewing, and clearing.
 *
 * Features:
 * - Live DTC scan via OBD-II Mode 03
 * - DTC cards with severity badges, descriptions, and suggested actions
 * - Hold-to-clear interaction (3-second press + confirmation dialog)
 * - Local DTC database search by keyword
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
            subtitle = if (isConnected) "ECU online — ready for fault scan"
            else "Connect ECU adapter to run fault scan or search offline codes"
        )

        OutlinedTextField(
            value = searchQuery,
            onValueChange = { viewModel.updateSearch(it) },
            modifier = Modifier.fillMaxWidth(),
            placeholder = {
                Text("Search SAE DTC codes…", color = colors.dimInk)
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

        Spacer(modifier = Modifier.height(16.dp))

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(bottom = 80.dp)
        ) {
            if (searchQuery.isNotBlank() && searchResults.isNotEmpty()) {
                item {
                    Text(
                        text = "Database Results (${searchResults.size})",
                        color = colors.subInk,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
                items(searchResults) { dtc ->
                    DtcDatabaseCard(dtc = dtc)
                }
            }

            when (val state = scanState) {
                is ScanState.Idle -> item { ScanPrompt() }
                is ScanState.Scanning -> item { ScanningIndicator() }
                is ScanState.NoCodes -> item { NoCodesFound() }
                is ScanState.Results -> {
                    item {
                        Text(
                            text = "Active Fault Codes (${state.dtcs.size})",
                            color = colors.danger,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    items(state.dtcs) { dtc ->
                        ActiveDtcCard(dtc = dtc)
                    }
                }
                is ScanState.Error -> item { ErrorCard(message = state.message) }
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
                    "This erases stored DTCs and freeze frame data from the ECU and resets emission readiness monitors."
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

// ═══════════════════════════════════════════════════════════════════════
// Hold-to-Clear Button
// ═══════════════════════════════════════════════════════════════════════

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
    CockpitCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = dtc.code,
                color = colors.accent,
                style = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.Bold).tabular()
            )
            SeverityBadge(severity = dtc.severity)
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = dtc.description,
            color = colors.ink,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium
        )
        if (dtc.isKnown) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = dtc.suggestedAction,
                color = colors.subInk,
                fontSize = 12.sp
            )
        } else {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Code not in local database",
                color = colors.dimInk,
                fontSize = 11.sp
            )
        }
    }
}

@Composable
private fun DtcDatabaseCard(dtc: DtcEntity) {
    val colors = LocalCockpitColors.current
    CockpitCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = dtc.code,
                color = colors.accent,
                style = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Bold).tabular()
            )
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
            text = dtc.suggestedAction,
            color = colors.subInk,
            fontSize = 12.sp
        )
    }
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
private fun ScanPrompt() {
    val colors = LocalCockpitColors.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 40.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = MotoIcons.Diagnostics,
                contentDescription = null,
                tint = colors.accent,
                modifier = Modifier.size(44.dp)
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "Tap 'Scan ECU' to check for fault codes",
                color = colors.subInk,
                fontSize = 14.sp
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
                text = "Scanning ECU for fault codes…",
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
                text = "All systems are operating normally",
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
