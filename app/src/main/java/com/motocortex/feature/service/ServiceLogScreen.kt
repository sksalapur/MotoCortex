package com.motocortex.feature.service

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.motocortex.data.local.entity.ServiceRecordEntity
import com.motocortex.data.repository.ServiceCategory
import com.motocortex.ui.components.CockpitCard
import com.motocortex.ui.components.CockpitPageHeader
import com.motocortex.ui.theme.LocalCockpitColors
import com.motocortex.ui.theme.tabular
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ServiceLogScreen(
    onBack: (() -> Unit)? = null,
    viewModel: ServiceLogViewModel = hiltViewModel()
) {
    val colors = LocalCockpitColors.current
    val state by viewModel.uiState.collectAsState()

    var showAddDialog by remember { mutableStateOf(false) }
    var showOdoDialog by remember { mutableStateOf(false) }

    val inrFormat = remember {
        NumberFormat.getNumberInstance(Locale("en", "IN")).apply {
            maximumFractionDigits = 0
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas)
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 14.dp, bottom = 88.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            CockpitPageHeader(
                title = "Service & Maintenance",
                subtitle = state.activeProfile?.bikeName ?: "Active Motorcycle",
                onBack = onBack
            )
        }

        // Odometer & INR Spend Hero Card
        item {
            val currentOdo = state.activeProfile?.currentOdometerKm ?: 0.0
            CockpitCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "ODOMETER (AUTO + MANUAL SYNC)",
                            color = colors.dimInk,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "${inrFormat.format(currentOdo.toLong())} km",
                            color = colors.accent,
                            style = TextStyle(fontSize = 28.sp, fontWeight = FontWeight.Black).tabular()
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = "TOTAL SPEND",
                            color = colors.dimInk,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "₹${inrFormat.format(state.totalSpendInr.toLong())}",
                            color = colors.secondary,
                            style = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.Bold).tabular()
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = { showOdoDialog = true },
                        modifier = Modifier.weight(1f).height(42.dp),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("Sync Odo", color = colors.ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Button(
                        onClick = { showAddDialog = true },
                        modifier = Modifier.weight(1.3f).height(42.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.accent,
                            contentColor = colors.canvas
                        ),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("+ Log Service", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // Interval Progress Cards
        if (state.intervals.isNotEmpty()) {
            item {
                Text(
                    text = "COMPONENT INTERVALS",
                    color = colors.subInk,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp
                )
            }
            items(state.intervals, key = { it.category.code }) { item ->
                val barColor = when {
                    item.isOverdue -> colors.danger
                    item.isDueSoon -> colors.warn
                    else -> colors.secondary
                }
                CockpitCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = item.category.label,
                            color = colors.ink,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (item.isOverdue) {
                                "OVERDUE by ${(-item.remainingKm).toInt()} km"
                            } else {
                                "${item.remainingKm.toInt()} km left (due ${item.nextDueKm.toInt()} km)"
                            },
                            color = barColor,
                            style = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Bold).tabular()
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    LinearProgressIndicator(
                        progress = { item.progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(7.dp)
                            .clip(RoundedCornerShape(4.dp)),
                        color = barColor,
                        trackColor = colors.surfaceVariant,
                        strokeCap = StrokeCap.Round
                    )
                }
            }
        }

        // Logged Service History
        item {
            Text(
                text = "SERVICE LOG (${state.records.size})",
                color = colors.subInk,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp
            )
        }

        if (state.records.isEmpty()) {
            item {
                CockpitCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "No maintenance logs recorded yet",
                        color = colors.ink,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Log oil changes, chain lubrication, brake service, and parts costs in INR. Completed trips increment your bike odometer automatically.",
                        color = colors.subInk,
                        fontSize = 12.sp
                    )
                }
            }
        } else {
            items(state.records, key = { it.id }) { rec ->
                ServiceRecordRow(
                    record = rec,
                    inrFormat = inrFormat,
                    onDelete = { viewModel.deleteRecord(rec.id) }
                )
            }
        }
    }

    if (showOdoDialog) {
        SyncOdometerDialog(
            currentKm = state.activeProfile?.currentOdometerKm ?: 0.0,
            onDismiss = { showOdoDialog = false },
            onSave = { km ->
                viewModel.updateOdometer(km)
                showOdoDialog = false
            }
        )
    }

    if (showAddDialog) {
        AddServiceDialog(
            defaultOdoKm = state.activeProfile?.currentOdometerKm ?: 0.0,
            onDismiss = { showAddDialog = false },
            onSave = { cat, odo, cost, notes, nextDue ->
                viewModel.addRecord(cat, odo, cost, notes, nextDue)
                showAddDialog = false
            }
        )
    }
}

@Composable
private fun ServiceRecordRow(
    record: ServiceRecordEntity,
    inrFormat: NumberFormat,
    onDelete: () -> Unit
) {
    val colors = LocalCockpitColors.current
    val cat = ServiceCategory.fromCode(record.category)
    val dateFmt = remember { SimpleDateFormat("dd MMM yyyy", Locale.getDefault()) }

    CockpitCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = cat.label,
                    color = colors.ink,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "${dateFmt.format(Date(record.serviceDateMs))} · ${inrFormat.format(record.odometerKm.toLong())} km",
                    color = colors.dimInk,
                    style = TextStyle(fontSize = 11.sp).tabular()
                )
                if (record.notes.isNotBlank()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = record.notes,
                        color = colors.subInk,
                        fontSize = 12.sp
                    )
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = "₹${inrFormat.format(record.costInr.toLong())}",
                    color = colors.accent,
                    style = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Bold).tabular()
                )
                record.nextDueKm?.let { due ->
                    Text(
                        text = "Due ${inrFormat.format(due.toLong())}km",
                        color = colors.dimInk,
                        style = TextStyle(fontSize = 10.sp).tabular()
                    )
                }
            }
            Spacer(modifier = Modifier.width(6.dp))
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onDelete),
                contentAlignment = Alignment.Center
            ) {
                Text("×", color = colors.dimInk, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun SyncOdometerDialog(
    currentKm: Double,
    onDismiss: () -> Unit,
    onSave: (Double) -> Unit
) {
    val colors = LocalCockpitColors.current
    var text by remember { mutableStateOf(if (currentKm > 0.0) currentKm.toInt().toString() else "") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        title = { Text("Sync Bike Odometer", color = colors.ink, fontWeight = FontWeight.Bold) },
        text = {
            Column {
                Text(
                    text = "Match your instrument cluster odometer reading:",
                    color = colors.subInk,
                    fontSize = 12.sp
                )
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text("Odometer (km)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = colors.accent,
                        unfocusedBorderColor = colors.hairlineBorder,
                        focusedTextColor = colors.ink,
                        unfocusedTextColor = colors.ink
                    )
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val value = text.toDoubleOrNull()
                    if (value != null && value >= 0.0) onSave(value)
                }
            ) {
                Text("SAVE", color = colors.accent, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = colors.subInk)
            }
        }
    )
}

@Composable
private fun AddServiceDialog(
    defaultOdoKm: Double,
    onDismiss: () -> Unit,
    onSave: (ServiceCategory, Double, Double, String, Double?) -> Unit
) {
    val colors = LocalCockpitColors.current
    var category by remember { mutableStateOf(ServiceCategory.OIL) }
    var odoText by remember { mutableStateOf(if (defaultOdoKm > 0.0) defaultOdoKm.toInt().toString() else "4250") }
    var costText by remember { mutableStateOf("") }
    var nextDueText by remember {
        val base = if (defaultOdoKm > 0.0) defaultOdoKm else 4250.0
        mutableStateOf((base + ServiceCategory.OIL.defaultIntervalKm).toInt().toString())
    }
    var notesText by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        title = { Text("Log Maintenance", color = colors.ink, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ServiceCategory.entries.forEach { cat ->
                        val selected = cat == category
                        Text(
                            text = cat.label,
                            color = if (selected) colors.canvas else colors.ink,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (selected) colors.accent else colors.surfaceVariant)
                                .border(0.75.dp, if (selected) colors.accent else colors.hairlineBorder, RoundedCornerShape(8.dp))
                                .clickable {
                                    category = cat
                                    val base = odoText.toDoubleOrNull() ?: defaultOdoKm
                                    nextDueText = (base + cat.defaultIntervalKm).toInt().toString()
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }

                val fieldColors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = colors.accent,
                    unfocusedBorderColor = colors.hairlineBorder,
                    focusedTextColor = colors.ink,
                    unfocusedTextColor = colors.ink
                )

                OutlinedTextField(
                    value = odoText,
                    onValueChange = { odoText = it },
                    label = { Text("Odometer (km)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    colors = fieldColors
                )
                OutlinedTextField(
                    value = costText,
                    onValueChange = { costText = it },
                    label = { Text("Cost (INR ₹)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    colors = fieldColors
                )
                OutlinedTextField(
                    value = nextDueText,
                    onValueChange = { nextDueText = it },
                    label = { Text("Next Due Odo (km)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    colors = fieldColors
                )
                OutlinedTextField(
                    value = notesText,
                    onValueChange = { notesText = it },
                    label = { Text("Notes (oil brand, pads, parts…)") },
                    colors = fieldColors
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val odo = odoText.toDoubleOrNull() ?: defaultOdoKm
                    val cost = costText.toDoubleOrNull() ?: 0.0
                    val nextDue = nextDueText.toDoubleOrNull()
                    onSave(category, odo, cost, notesText, nextDue)
                }
            ) {
                Text("SAVE", color = colors.accent, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = colors.subInk)
            }
        }
    )
}
