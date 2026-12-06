package com.motocortex.feature.profile

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
 * Multi-step bike profile creation wizard.
 *
 * Steps:
 * 1. Enter Bike Name
 * 2. Fuel Tank Capacity
 * 3. Number of Gears
 * 4. ECU Discovery (auto-runs)
 * 5. Profile Created Summary
 */
@Composable
fun ProfileSetupWizard(
    onComplete: () -> Unit,
    viewModel: ProfileSetupViewModel = hiltViewModel()
) {
    val currentStep by viewModel.currentStep.collectAsState()
    val bikeName by viewModel.bikeName.collectAsState()
    val tankCapacity by viewModel.tankCapacity.collectAsState()
    val gearCount by viewModel.gearCount.collectAsState()
    val discoveryState by viewModel.discoveryState.collectAsState()
    val discoveredPids by viewModel.discoveredPids.collectAsState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DarkBackground)
            .padding(20.dp)
    ) {
        // ── Header ──────────────────────────────────────────────────
        Text(
            text = "New Bike Profile",
            color = TextPrimary,
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(4.dp))

        // Step indicator
        StepIndicator(currentStep = currentStep, totalSteps = 5)

        Spacer(modifier = Modifier.height(24.dp))

        // ── Step Content ────────────────────────────────────────────
        AnimatedContent(
            targetState = currentStep,
            modifier = Modifier.weight(1f),
            label = "wizardStep"
        ) { step ->
            when (step) {
                1 -> StepBikeName(
                    value = bikeName,
                    onValueChange = viewModel::updateBikeName,
                    onApplyPreset = viewModel::applyPreset
                )
                2 -> StepTankCapacity(tankCapacity, viewModel::updateTankCapacity)
                3 -> StepGearCount(gearCount, viewModel::updateGearCount)
                4 -> StepDiscovery(discoveryState)
                5 -> StepSummary(bikeName, tankCapacity, gearCount, discoveredPids)
            }
        }

        // ── Navigation Buttons ──────────────────────────────────────
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            if (currentStep > 1 && currentStep < 5) {
                OutlinedButton(
                    onClick = { viewModel.previousStep() },
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = TextSecondary)
                ) {
                    Text("Back")
                }
            } else {
                Spacer(modifier = Modifier.width(1.dp))
            }

            if (currentStep < 4) {
                Button(
                    onClick = { viewModel.nextStep() },
                    enabled = when (currentStep) {
                        1 -> bikeName.isNotBlank()
                        2 -> tankCapacity.toDoubleOrNull() != null && tankCapacity.toDouble() > 0
                        else -> true
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = PrimaryCyan,
                        contentColor = DarkBackground,
                        disabledContainerColor = PrimaryCyanDim
                    ),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Next", fontWeight = FontWeight.Bold)
                }
            }

            if (currentStep == 5) {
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
    }
}

// ═══════════════════════════════════════════════════════════════════════
// Step Indicator
// ═══════════════════════════════════════════════════════════════════════

@Composable
private fun StepIndicator(currentStep: Int, totalSteps: Int) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        for (step in 1..totalSteps) {
            val isActive = step <= currentStep
            Box(
                modifier = Modifier
                    .size(if (step == currentStep) 12.dp else 8.dp)
                    .clip(CircleShape)
                    .background(if (isActive) PrimaryCyan else SurfaceVariantDark)
            )
            if (step < totalSteps) {
                Box(
                    modifier = Modifier
                        .width(24.dp)
                        .height(2.dp)
                        .background(if (step < currentStep) PrimaryCyan else SurfaceVariantDark)
                )
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════
// Step 1: Bike Name
// ═══════════════════════════════════════════════════════════════════════

@Composable
private fun StepBikeName(
    value: String,
    onValueChange: (String) -> Unit,
    onApplyPreset: (String, Double, Int, Double, Int, Int) -> Unit
) {
    Column {
        Text(
            text = "What's your bike?",
            color = TextPrimary,
            fontSize = 18.sp,
            fontWeight = FontWeight.Medium
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "Pick a quick preset or enter any motorcycle make and model",
            color = TextSecondary,
            fontSize = 13.sp
        )
        Spacer(modifier = Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = { onApplyPreset("TVS Ronin 225", 14.0, 5, 225.9, 6000, 8500) },
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.buttonColors(containerColor = SurfaceDark, contentColor = PrimaryCyan),
                shape = RoundedCornerShape(10.dp)
            ) { Text("TVS Ronin", fontSize = 12.sp) }
            Button(
                onClick = { onApplyPreset("Suzuki V-Strom SX 250", 12.0, 6, 249.0, 7200, 9500) },
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.buttonColors(containerColor = SurfaceDark, contentColor = PrimaryCyan),
                shape = RoundedCornerShape(10.dp)
            ) { Text("V-Strom 250", fontSize = 12.sp) }
        }
        Spacer(modifier = Modifier.height(16.dp))
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("e.g. TVS Ronin 225", color = TextDim) },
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
    }
}

// ═══════════════════════════════════════════════════════════════════════
// Step 2: Tank Capacity
// ═══════════════════════════════════════════════════════════════════════

@Composable
private fun StepTankCapacity(value: String, onValueChange: (String) -> Unit) {
    Column {
        Text(
            text = "Fuel tank capacity",
            color = TextPrimary,
            fontSize = 18.sp,
            fontWeight = FontWeight.Medium
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "Used for DTE (distance to empty) calculation",
            color = TextSecondary,
            fontSize = 13.sp
        )
        Spacer(modifier = Modifier.height(20.dp))
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier.fillMaxWidth(),
            suffix = { Text("liters", color = TextDim) },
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
    }
}

// ═══════════════════════════════════════════════════════════════════════
// Step 3: Gear Count
// ═══════════════════════════════════════════════════════════════════════

@Composable
private fun StepGearCount(selected: Int, onSelect: (Int) -> Unit) {
    Column {
        Text(
            text = "Number of gears",
            color = TextPrimary,
            fontSize = 18.sp,
            fontWeight = FontWeight.Medium
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "Used for gear detection and clutch slip monitoring",
            color = TextSecondary,
            fontSize = 13.sp
        )
        Spacer(modifier = Modifier.height(24.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            for (count in listOf(4, 5, 6)) {
                val isSelected = selected == count
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(if (isSelected) PrimaryCyan else SurfaceDark)
                        .border(
                            width = 2.dp,
                            color = if (isSelected) PrimaryCyan else SurfaceVariantDark,
                            shape = RoundedCornerShape(16.dp)
                        )
                        .clickable { onSelect(count) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = count.toString(),
                        color = if (isSelected) DarkBackground else TextSecondary,
                        fontSize = 28.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════
// Step 4: ECU Discovery
// ═══════════════════════════════════════════════════════════════════════

@Composable
private fun StepDiscovery(state: DiscoveryState) {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        when (state) {
            is DiscoveryState.Idle,
            is DiscoveryState.Running -> {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(
                        color = PrimaryCyan,
                        modifier = Modifier.size(56.dp)
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = "Connecting to ECU…",
                        color = PrimaryCyan,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Querying supported PIDs",
                        color = TextDim,
                        fontSize = 13.sp
                    )
                }
            }
            is DiscoveryState.Complete -> {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("✓", color = StatusGreen, fontSize = 48.sp, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Discovery Complete",
                        color = StatusGreen,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            is DiscoveryState.Error -> {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("✗", color = StatusRed, fontSize = 48.sp, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = state.message,
                        color = StatusRed,
                        fontSize = 14.sp,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════
// Step 5: Summary
// ═══════════════════════════════════════════════════════════════════════

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StepSummary(
    bikeName: String,
    tankCapacity: String,
    gearCount: Int,
    discoveredPids: Set<String>
) {
    Column {
        // Success header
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
                    text = "Profile Created",
                    color = StatusGreen,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Summary card
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(SurfaceDark, RoundedCornerShape(12.dp))
                .padding(16.dp)
        ) {
            SummaryRow("Bike", bikeName.ifBlank { "My Bike" })
            SummaryRow("Tank", "$tankCapacity L")
            SummaryRow("Gears", gearCount.toString())
            SummaryRow("PIDs Found", discoveredPids.size.toString())
        }

        if (discoveredPids.isNotEmpty()) {
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "Supported PIDs",
                color = TextSecondary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium
            )
            Spacer(modifier = Modifier.height(4.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                discoveredPids.sorted().forEach { pid ->
                    Text(
                        text = pid,
                        color = PrimaryCyan,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier
                            .background(PrimaryCyan.copy(alpha = 0.1f), RoundedCornerShape(4.dp))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun SummaryRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(text = label, color = TextDim, fontSize = 14.sp)
        Text(
            text = value,
            color = TextPrimary,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold
        )
    }
}
