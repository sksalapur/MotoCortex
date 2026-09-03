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
    val connectionState by viewModel.connectionState.collectAsState()
    val scanState by viewModel.scanState.collectAsState()
    val searchQuery by viewModel.searchQuery.collectAsState()
    val searchResults by viewModel.searchResults.collectAsState()
    val clearState by viewModel.clearState.collectAsState()

    var showClearDialog by remember { mutableStateOf(false) }
    val isConnected = connectionState is ConnectionState.Live

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DarkBackground)
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        // ── Header ──────────────────────────────────────────────────
        Text(
            text = "Diagnostics",
            color = TextPrimary,
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = if (isConnected) "Connected — Ready to scan"
            else "Connect to ECU to scan for fault codes",
            color = if (isConnected) StatusGreen else TextDim,
            fontSize = 13.sp
        )

        Spacer(modifier = Modifier.height(12.dp))

        // ── Search Bar ──────────────────────────────────────────────
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { viewModel.updateSearch(it) },
            modifier = Modifier.fillMaxWidth(),
            placeholder = {
                Text("Search DTC codes…", color = TextDim)
            },
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = PrimaryCyan,
                unfocusedBorderColor = SurfaceVariantDark,
                focusedTextColor = TextPrimary,
                unfocusedTextColor = TextPrimary,
                cursorColor = PrimaryCyan
            ),
            shape = RoundedCornerShape(12.dp),
            singleLine = true
        )

        Spacer(modifier = Modifier.height(12.dp))

        // ── Action Buttons ──────────────────────────────────────────
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Scan button
            Button(
                onClick = { viewModel.scanDtcs() },
                enabled = isConnected && scanState !is ScanState.Scanning,
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.buttonColors(
                    containerColor = PrimaryCyan,
                    contentColor = DarkBackground,
                    disabledContainerColor = PrimaryCyanDim
                ),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text(
                    text = if (scanState is ScanState.Scanning) "Scanning…" else "Scan ECU",
                    fontWeight = FontWeight.Bold
                )
            }

            // Hold-to-clear button
            HoldToClearButton(
                enabled = isConnected && scanState is ScanState.Results,
                onHoldComplete = { showClearDialog = true },
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        // ── Results Area ────────────────────────────────────────────
        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(bottom = 80.dp)
        ) {
            // Show search results if searching
            if (searchQuery.isNotBlank() && searchResults.isNotEmpty()) {
                item {
                    Text(
                        text = "Database Results (${searchResults.size})",
                        color = TextSecondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
                items(searchResults) { dtc ->
                    DtcDatabaseCard(dtc = dtc)
                }
            }

            // Show scan results
            when (val state = scanState) {
                is ScanState.Idle -> {
                    item { ScanPrompt() }
                }
                is ScanState.Scanning -> {
                    item { ScanningIndicator() }
                }
                is ScanState.NoCodes -> {
                    item { NoCodesFound() }
                }
                is ScanState.Results -> {
                    item {
                        Text(
                            text = "Active Fault Codes (${state.dtcs.size})",
                            color = StatusRed,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    items(state.dtcs) { dtc ->
                        ActiveDtcCard(dtc = dtc)
                    }
                }
                is ScanState.Error -> {
                    item { ErrorCard(message = state.message) }
                }
            }
        }
    }

    // ── Clear Confirmation Dialog ────────────────────────────────────
    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            containerColor = SurfaceDark,
            titleContentColor = TextPrimary,
            textContentColor = TextSecondary,
            title = { Text("Clear All Fault Codes?") },
            text = {
                Text(
                    "This will erase all stored DTCs and freeze frame data from the ECU. " +
                    "The check engine light will turn off. Emission readiness monitors " +
                    "will be reset.\n\nThis action cannot be undone."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearDialog = false
                        viewModel.clearDtcs()
                    }
                ) {
                    Text("CLEAR CODES", color = StatusRed, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) {
                    Text("Cancel", color = TextSecondary)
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
    var holdProgress by remember { mutableFloatStateOf(0f) }
    var isHolding by remember { mutableStateOf(false) }

    // Animate progress toward target
    val animatedProgress by animateFloatAsState(
        targetValue = holdProgress,
        animationSpec = tween(100),
        label = "holdProgress"
    )

    // Progress timer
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
            .background(if (enabled) StatusRed.copy(alpha = 0.2f) else SurfaceDark)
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
        // Progress fill
        if (animatedProgress > 0f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(StatusRed.copy(alpha = animatedProgress * 0.4f))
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
                    color = StatusRed,
                    trackColor = StatusRed.copy(alpha = 0.2f),
                    strokeWidth = 2.dp,
                    strokeCap = StrokeCap.Round
                )
                Spacer(modifier = Modifier.width(8.dp))
            }
            Text(
                text = if (animatedProgress > 0f) "Hold…" else "Clear Codes",
                color = if (enabled) StatusRed else TextDim,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════
// DTC Cards
// ═══════════════════════════════════════════════════════════════════════

@Composable
private fun ActiveDtcCard(dtc: ActiveDtc) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(SurfaceDark, RoundedCornerShape(12.dp))
            .padding(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = dtc.code,
                color = PrimaryCyan,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace
            )
            SeverityBadge(severity = dtc.severity)
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = dtc.description,
            color = TextPrimary,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium
        )
        if (dtc.isKnown) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "💡 ${dtc.suggestedAction}",
                color = TextSecondary,
                fontSize = 12.sp
            )
        }
        if (!dtc.isKnown) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Code not in local database",
                color = TextDim,
                fontSize = 11.sp
            )
        }
    }
}

@Composable
private fun DtcDatabaseCard(dtc: DtcEntity) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(SurfaceVariantDark, RoundedCornerShape(12.dp))
            .padding(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = dtc.code,
                color = PrimaryCyan,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace
            )
            SeverityBadge(severity = dtc.severity)
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = dtc.shortDescription,
            color = TextPrimary,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = dtc.suggestedAction,
            color = TextSecondary,
            fontSize = 12.sp
        )
    }
}

@Composable
private fun SeverityBadge(severity: String) {
    val (color, label) = when (severity) {
        "Critical" -> StatusRed to "CRITICAL"
        "Warning" -> StatusAmber to "WARNING"
        else -> StatusGreen to "INFO"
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

// ═══════════════════════════════════════════════════════════════════════
// State Displays
// ═══════════════════════════════════════════════════════════════════════

@Composable
private fun ScanPrompt() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 40.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "🔧",
                fontSize = 48.sp
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "Tap 'Scan ECU' to check for fault codes",
                color = TextSecondary,
                fontSize = 14.sp
            )
        }
    }
}

@Composable
private fun ScanningIndicator() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 40.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator(
                color = PrimaryCyan,
                modifier = Modifier.size(48.dp)
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "Scanning ECU for fault codes…",
                color = PrimaryCyan,
                fontSize = 14.sp
            )
        }
    }
}

@Composable
private fun NoCodesFound() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(StatusGreen.copy(alpha = 0.1f), RoundedCornerShape(16.dp))
            .padding(vertical = 32.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "✓",
                color = StatusGreen,
                fontSize = 48.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "No Fault Codes Detected",
                color = StatusGreen,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "All systems are operating normally",
                color = TextSecondary,
                fontSize = 13.sp
            )
        }
    }
}

@Composable
private fun ErrorCard(message: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(StatusRed.copy(alpha = 0.1f), RoundedCornerShape(12.dp))
            .padding(16.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = "Scan failed: $message",
            color = StatusRed,
            fontSize = 14.sp
        )
    }
}
