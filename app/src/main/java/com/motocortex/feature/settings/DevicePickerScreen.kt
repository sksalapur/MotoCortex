package com.motocortex.feature.settings

import android.annotation.SuppressLint
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.motocortex.core.bluetooth.BluetoothPermissionGate
import com.motocortex.core.bluetooth.ConnectionState
import com.motocortex.ui.components.CockpitCard
import com.motocortex.ui.components.CockpitPageHeader
import com.motocortex.ui.theme.LocalCockpitColors
import com.motocortex.ui.theme.tabular
import androidx.compose.ui.text.TextStyle

/**
 * Device picker screen — lists paired Bluetooth devices and allows
 * the user to select an ELM327 adapter to connect to.
 *
 * Wrapped in [BluetoothPermissionGate] to ensure BT permissions are
 * granted before showing any Bluetooth content.
 */
@Composable
fun DevicePickerScreen(
    viewModel: DevicePickerViewModel = hiltViewModel()
) {
    BluetoothPermissionGate {
        DevicePickerContent(viewModel = viewModel)
    }
}

@SuppressLint("MissingPermission")
@Composable
private fun DevicePickerContent(
    viewModel: DevicePickerViewModel
) {
    val colors = LocalCockpitColors.current
    val connectionState by viewModel.connectionState.collectAsState()
    val showAll by viewModel.showAll.collectAsState()
    val devices = remember(showAll) { viewModel.getPairedDevices(showAll) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas)
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        CockpitPageHeader(
            title = "Connect Adapter",
            subtitle = "Bluetooth Classic RFCOMM OBD-II devices"
        )

        ConnectionStatusBanner(state = connectionState)

        Spacer(modifier = Modifier.height(14.dp))

        CockpitCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Show All Devices",
                        color = colors.ink,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = if (showAll) "Showing all bonded devices"
                        else "Filtering for OBD / ELM adapters",
                        color = colors.subInk,
                        fontSize = 12.sp
                    )
                }
                Switch(
                    checked = showAll,
                    onCheckedChange = { viewModel.toggleShowAll() },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = colors.accent,
                        checkedTrackColor = colors.accent.copy(alpha = 0.3f),
                        uncheckedThumbColor = colors.subInk,
                        uncheckedTrackColor = colors.dimInk
                    )
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        if (devices.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = if (showAll) "No paired devices found"
                        else "No OBD/ELM adapters found",
                        color = colors.subInk,
                        fontSize = 16.sp
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = if (!showAll) "Try enabling \"Show All Devices\" or pair your adapter in Bluetooth settings"
                        else "Pair your ELM327 adapter in Android Bluetooth settings first",
                        color = colors.dimInk,
                        fontSize = 13.sp,
                        lineHeight = 18.sp
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(devices, key = { it.address }) { device ->
                    DeviceCard(
                        deviceName = device.name ?: "Unknown",
                        deviceAddress = device.address,
                        isConnecting = connectionState is ConnectionState.Connecting ||
                                connectionState is ConnectionState.Initializing,
                        onClick = { viewModel.connectToDevice(device) }
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = connectionState is ConnectionState.Live ||
                    connectionState is ConnectionState.Reconnecting,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            Button(
                onClick = { viewModel.disconnect() },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp)
                    .height(48.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.danger.copy(alpha = 0.2f),
                    contentColor = colors.danger
                )
            ) {
                Text(
                    text = "Disconnect",
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp
                )
            }
        }
    }
}

@Composable
private fun DeviceCard(
    deviceName: String,
    deviceAddress: String,
    isConnecting: Boolean,
    onClick: () -> Unit
) {
    val colors = LocalCockpitColors.current
    CockpitCard(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = !isConnecting) { onClick() }
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .background(colors.accent.copy(alpha = 0.14f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "BT",
                    color = colors.accent,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Black
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = deviceName,
                    color = colors.ink,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = deviceAddress,
                    color = colors.dimInk,
                    style = TextStyle(fontSize = 12.sp).tabular()
                )
            }

            Text(
                text = "Connect",
                color = if (isConnecting) colors.dimInk else colors.accent,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun ConnectionStatusBanner(state: ConnectionState) {
    val colors = LocalCockpitColors.current
    val (statusText, statusColor) = when (state) {
        is ConnectionState.Disconnected -> "Disconnected" to colors.danger
        is ConnectionState.Connecting -> "Connecting to ${state.deviceName}…" to colors.warn
        is ConnectionState.Initializing -> "Initializing (${state.step})…" to colors.warn
        is ConnectionState.Live -> "Connected — ${state.elmVersion}" to colors.secondary
        is ConnectionState.Reconnecting -> "Reconnecting (${state.attempt}/${state.maxAttempts})…" to colors.warn
        is ConnectionState.Error -> state.reason to colors.danger
    }

    val isPulsing = state is ConnectionState.Connecting ||
            state is ConnectionState.Initializing ||
            state is ConnectionState.Reconnecting

    val animatedAlpha = if (isPulsing) {
        val infiniteTransition = rememberInfiniteTransition(label = "pulse")
        val alpha by infiniteTransition.animateFloat(
            initialValue = 1f,
            targetValue = 0.4f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 800),
                repeatMode = RepeatMode.Reverse
            ),
            label = "pulseAlpha"
        )
        alpha
    } else {
        1f
    }

    val animatedColor by animateColorAsState(
        targetValue = statusColor,
        label = "statusColor"
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                animatedColor.copy(alpha = 0.1f),
                RoundedCornerShape(8.dp)
            )
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .alpha(animatedAlpha),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Status dot
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(animatedColor)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = statusText,
            color = animatedColor,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1
        )
    }
}
