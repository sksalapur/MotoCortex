package com.motocortex.feature.trip

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.motocortex.data.local.entity.TripSummaryEntity
import com.motocortex.ui.components.CockpitCard
import com.motocortex.ui.components.CockpitPageHeader
import com.motocortex.ui.components.CockpitPillButton
import com.motocortex.ui.components.MotoIcons
import com.motocortex.ui.theme.LocalCockpitColors
import com.motocortex.ui.theme.tabular
import androidx.compose.material3.Icon
import androidx.compose.ui.text.TextStyle
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Trip History screen — shows all past rides in a scrollable list.
 * Each card is swipe-to-delete (with confirmation dialog).
 * Tapping a card navigates to [PostRideSummaryScreen].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TripHistoryScreen(
    onNavigateToSummary: (tripId: String) -> Unit,
    onNavigateToPerformanceLab: () -> Unit = {},
    onNavigateToServiceLog: () -> Unit = {},
    onNavigateToRiderScore: () -> Unit = {},
    viewModel: TripHistoryViewModel = hiltViewModel()
) {
    val colors = LocalCockpitColors.current
    val trips by viewModel.trips.collectAsState()
    var pendingDeleteId by remember { mutableStateOf<String?>(null) }

    if (pendingDeleteId != null) {
        AlertDialog(
            onDismissRequest = { pendingDeleteId = null },
            containerColor = colors.surface,
            title = {
                Text("Delete Trip?", color = colors.ink, fontWeight = FontWeight.Bold)
            },
            text = {
                Text(
                    "This will permanently delete this trip and all its telemetry data.",
                    color = colors.subInk
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteTrip(pendingDeleteId!!)
                        pendingDeleteId = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = colors.danger)
                ) {
                    Text("Delete", color = colors.ink, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteId = null }) {
                    Text("Cancel", color = colors.accent)
                }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas)
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        CockpitPageHeader(
            title = "Trip History",
            subtitle = if (trips.isNotEmpty()) "${trips.size} ride${if (trips.size == 1) "" else "s"} • swipe left to delete" else "Recorded GPS + OBD rides"
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CockpitPillButton(
                text = "Perf Lab",
                icon = MotoIcons.BoltPower,
                onClick = onNavigateToPerformanceLab
            )
            CockpitPillButton(
                text = "Rider Score",
                icon = MotoIcons.HudGauge,
                onClick = onNavigateToRiderScore
            )
            CockpitPillButton(
                text = "Service Log",
                icon = MotoIcons.Diagnostics,
                onClick = onNavigateToServiceLog
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        if (trips.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(32.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = MotoIcons.TripsRoute,
                        contentDescription = null,
                        tint = colors.accent,
                        modifier = Modifier.size(56.dp)
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = "No trips recorded yet",
                        color = colors.ink,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Start your first ride from the HUD!",
                        color = colors.dimInk,
                        fontSize = 14.sp,
                        textAlign = TextAlign.Center
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(
                    items = trips,
                    key = { it.tripId }
                ) { trip ->
                    val dismissState = rememberSwipeToDismissBoxState(
                        confirmValueChange = { dismissValue ->
                            if (dismissValue == SwipeToDismissBoxValue.EndToStart) {
                                pendingDeleteId = trip.tripId
                            }
                            false
                        }
                    )

                    SwipeToDismissBox(
                        state = dismissState,
                        enableDismissFromStartToEnd = false,
                        enableDismissFromEndToStart = true,
                        backgroundContent = {
                            val isSwipingLeft = dismissState.dismissDirection == SwipeToDismissBoxValue.EndToStart
                            val color by animateColorAsState(
                                targetValue = if (isSwipingLeft)
                                    colors.danger.copy(alpha = 0.85f) else androidx.compose.ui.graphics.Color.Transparent,
                                animationSpec = tween(150),
                                label = "swipeColor"
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(color)
                                    .padding(end = 20.dp),
                                contentAlignment = Alignment.CenterEnd
                            ) {
                                if (isSwipingLeft) {
                                    Text("DELETE", color = colors.ink, fontSize = 12.sp, fontWeight = FontWeight.Black)
                                }
                            }
                        }
                    ) {
                        TripHistoryCard(
                            trip = trip,
                            onClick = { onNavigateToSummary(trip.tripId) }
                        )
                    }
                }

                item { Spacer(modifier = Modifier.height(104.dp)) }
            }
        }
    }
}

@Composable
private fun TripHistoryCard(
    trip: TripSummaryEntity,
    onClick: () -> Unit
) {
    val colors = LocalCockpitColors.current
    val dateFormat = SimpleDateFormat("MMM dd, yyyy  HH:mm", Locale.getDefault())
    val durationMs = (trip.endTimestamp - trip.startTimestamp).coerceAtLeast(0L)
    val hours = (durationMs / 3_600_000).toInt()
    val minutes = ((durationMs % 3_600_000) / 60_000).toInt()
    val durationStr = if (hours > 0) "${hours}h ${minutes}m" else "${minutes}m"

    val aggressionColor = when {
        trip.riderAggressionScore >= 85f -> colors.secondary
        trip.riderAggressionScore >= 65f -> colors.warn
        trip.riderAggressionScore > 0f -> colors.danger
        else -> colors.dimInk
    }
    val aggressionLabel = when {
        trip.riderAggressionScore >= 85f -> "Precision"
        trip.riderAggressionScore >= 65f -> "Balanced"
        trip.riderAggressionScore > 0f -> "Spirited"
        else -> "N/A"
    }

    CockpitCard(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                val placeHeader = listOfNotNull(
                    trip.startLocationName?.takeIf { it.isNotBlank() },
                    trip.endLocationName?.takeIf { it.isNotBlank() }
                ).takeIf { it.isNotEmpty() }?.joinToString(" → ")

                if (placeHeader != null) {
                    Text(
                        text = placeHeader,
                        color = colors.accent,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                }
                Text(
                    text = dateFormat.format(Date(trip.startTimestamp)),
                    color = colors.ink,
                    fontSize = if (placeHeader != null) 12.sp else 14.sp,
                    fontWeight = if (placeHeader != null) FontWeight.Medium else FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(6.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TripStatChip("${String.format(Locale.US, "%.1f", trip.totalDistanceKm)} km")
                    TripStatChip(durationStr)
                    TripStatChip("${String.format(Locale.US, "%.1f", trip.averageMileageKmL)} km/L")
                }
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(start = 8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(aggressionColor.copy(alpha = 0.15f)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = String.format(Locale.US, "%.0f", trip.riderAggressionScore),
                        color = aggressionColor,
                        style = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.Black).tabular()
                    )
                }
                Text(
                    text = aggressionLabel,
                    color = aggressionColor,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun TripStatChip(value: String) {
    val colors = LocalCockpitColors.current
    Text(
        text = value,
        color = colors.subInk,
        style = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.SemiBold).tabular(),
        modifier = Modifier
            .background(colors.surfaceVariant, RoundedCornerShape(6.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp)
    )
}
