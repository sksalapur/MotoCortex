package com.motocortex.feature.settings

import android.bluetooth.BluetoothAdapter
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.motocortex.core.bluetooth.BluetoothPermissionGate
import com.motocortex.core.bluetooth.ConnectionState
import com.motocortex.ui.components.CockpitCard
import com.motocortex.ui.components.CockpitPageHeader
import com.motocortex.ui.components.CockpitPillButton
import com.motocortex.ui.components.CockpitSectionHeader
import com.motocortex.ui.theme.LocalCockpitColors
import com.motocortex.ui.theme.tabular

/**
 * Device picker screen — discovers nearby Bluetooth Classic/Dual OBD-II adapters,
 * displays paired devices, provides manual Refresh/Scan, and pairs using MotoCortex's
 * 1234 -> 1111 -> manual PIN entry flow.
 */
@Composable
fun DevicePickerScreen(
    onBack: (() -> Unit)? = null,
    viewModel: DevicePickerViewModel = hiltViewModel()
) {
    BluetoothPermissionGate {
        DevicePickerContent(onBack = onBack, viewModel = viewModel)
    }
}

@Composable
private fun DevicePickerContent(
    onBack: (() -> Unit)?,
    viewModel: DevicePickerViewModel
) {
    val colors = LocalCockpitColors.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val connectionState by viewModel.connectionState.collectAsState()
    val showAll by viewModel.showAll.collectAsState()
    val isBluetoothEnabled by viewModel.isBluetoothEnabled.collectAsState()
    val isScanning by viewModel.isScanning.collectAsState()
    val pairedDevices by viewModel.pairedDevices.collectAsState()
    val nearbyDevices by viewModel.nearbyDevices.collectAsState()
    val hiddenNearbyCount by viewModel.hiddenNearbyCount.collectAsState()
    val scanNotice by viewModel.scanNotice.collectAsState()
    val pairingState by viewModel.pairingState.collectAsState()

    val enableBtLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        viewModel.startScanAndRefresh()
    }

    LaunchedEffect(Unit) {
        viewModel.startScanAndRefresh()
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshPairedOnly()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas)
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        CockpitPageHeader(
            title = "Connect Adapter",
            subtitle = "Scan nearby OBD-II adapters or select a paired unit",
            onBack = onBack,
            trailing = {
                ScanRefreshButton(
                    isScanning = isScanning,
                    onClick = { viewModel.startScanAndRefresh() }
                )
            }
        )

        ConnectionStatusBanner(state = connectionState)

        Spacer(modifier = Modifier.height(10.dp))

        if (!isBluetoothEnabled) {
            CockpitCard(
                modifier = Modifier.fillMaxWidth(),
                borderColor = colors.warn.copy(alpha = 0.55f),
                backgroundColor = colors.warn.copy(alpha = 0.08f)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Bluetooth Disabled",
                            color = colors.warn,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Enable Bluetooth to scan for OBD-II adapters",
                            color = colors.subInk,
                            fontSize = 12.sp
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Button(
                        onClick = {
                            enableBtLauncher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.accent,
                            contentColor = colors.canvas
                        ),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("Enable", fontWeight = FontWeight.Bold)
                    }
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
        }

        if (pairingState is InAppPairingState.Pairing) {
            val active = pairingState as InAppPairingState.Pairing
            PairingProgressBanner(
                state = active,
                onEnterPinClick = { viewModel.openManualPinEntry(active.item) },
                onCancel = { viewModel.cancelInAppPairing() }
            )
            Spacer(modifier = Modifier.height(10.dp))
        }

        CockpitCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Show All Bluetooth Devices",
                        color = colors.ink,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = if (showAll) "Showing all paired & nearby Classic/Dual units"
                        else "Filtering OBD / ELM adapters (tap switch for all)",
                        color = colors.subInk,
                        fontSize = 12.sp
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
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
            scanNotice?.let { note ->
                Spacer(modifier = Modifier.height(6.dp))
                Text(text = note, color = colors.warn, fontSize = 11.sp)
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        val isConnecting = connectionState is ConnectionState.Connecting ||
            connectionState is ConnectionState.Initializing

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (pairedDevices.isNotEmpty()) {
                item {
                    CockpitSectionHeader("Paired Adapters (${pairedDevices.size})")
                }
                items(pairedDevices, key = { "paired_${it.address}" }) { item ->
                    DeviceCard(
                        item = item,
                        isConnecting = isConnecting,
                        onConnectOrPair = { viewModel.onDeviceClicked(item) },
                        onEnterPin = null
                    )
                }
                item { Spacer(modifier = Modifier.height(6.dp)) }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CockpitSectionHeader(
                        title = "Nearby Discovered (${nearbyDevices.size})",
                        modifier = Modifier.weight(1f)
                    )
                    if (isScanning) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(13.dp),
                                color = colors.accent,
                                strokeWidth = 2.dp,
                                strokeCap = StrokeCap.Round
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Scanning…", color = colors.accent, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }

            if (nearbyDevices.isEmpty()) {
                item {
                    CockpitCard(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = when {
                                isScanning -> "Scanning nearby Bluetooth Classic devices… Power on your OBD-II adapter and keep ignition ON."
                                hiddenNearbyCount > 0 -> "Found $hiddenNearbyCount nearby Bluetooth device(s) hidden by the OBD filter. Turn on \"Show All Bluetooth Devices\" above to see them."
                                else -> "No new OBD-II adapters found nearby. Tap Refresh after plugging the adapter in."
                            },
                            color = colors.subInk,
                            fontSize = 12.sp,
                            lineHeight = 17.sp
                        )
                    }
                }
            } else {
                items(nearbyDevices, key = { "nearby_${it.address}" }) { item ->
                    DeviceCard(
                        item = item,
                        isConnecting = isConnecting,
                        onConnectOrPair = { viewModel.onDeviceClicked(item) },
                        onEnterPin = { viewModel.openManualPinEntry(item) }
                    )
                }
            }

            if (pairedDevices.isEmpty() && nearbyDevices.isEmpty() && !isScanning) {
                item {
                    CockpitPillButton(
                        text = "Scan Nearby Adapters",
                        onClick = { viewModel.startScanAndRefresh() },
                        selected = true,
                        modifier = Modifier.fillMaxWidth()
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

    if (pairingState is InAppPairingState.NeedManualPin) {
        val manualState = pairingState as InAppPairingState.NeedManualPin
        ManualPinEntryDialog(
            state = manualState,
            onDismiss = { viewModel.cancelInAppPairing() },
            onSubmitPin = { pin -> viewModel.pairWithCustomPin(manualState.item, pin) },
            onUseSystemPrompt = { viewModel.pairUsingSystemDialog(manualState.item) }
        )
    }
}

@Composable
private fun ScanRefreshButton(
    isScanning: Boolean,
    onClick: () -> Unit
) {
    val colors = LocalCockpitColors.current
    Surface(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
        color = colors.surface,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, colors.accent.copy(alpha = 0.45f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (isScanning) {
                CircularProgressIndicator(
                    modifier = Modifier.size(13.dp),
                    color = colors.accent,
                    strokeWidth = 2.dp
                )
                Text(
                    text = "Scanning",
                    color = colors.accent,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false
                )
            } else {
                Text(
                    text = "Refresh",
                    color = colors.accent,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

@Composable
private fun PairingProgressBanner(
    state: InAppPairingState.Pairing,
    onEnterPinClick: () -> Unit,
    onCancel: () -> Unit
) {
    val colors = LocalCockpitColors.current
    CockpitCard(
        modifier = Modifier.fillMaxWidth(),
        borderColor = colors.accent.copy(alpha = 0.55f),
        backgroundColor = colors.accent.copy(alpha = 0.08f)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                color = colors.accent,
                strokeWidth = 2.5.dp
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Pairing ${state.item.name}",
                    color = colors.ink,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (state.usingSystemPrompt) {
                        "Respond to Android's pairing dialog…"
                    } else {
                        "Testing PIN ${state.activePin} (${state.attemptNumber}/${state.totalAttempts}) — fallback to manual entry if rejected"
                    },
                    color = colors.subInk,
                    fontSize = 11.sp
                )
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = onEnterPinClick) {
                Text("Enter PIN", color = colors.accent, fontWeight = FontWeight.Bold)
            }
            TextButton(onClick = onCancel) {
                Text("Cancel", color = colors.dimInk, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun DeviceCard(
    item: BtAdapterItem,
    isConnecting: Boolean,
    onConnectOrPair: () -> Unit,
    onEnterPin: (() -> Unit)?
) {
    val colors = LocalCockpitColors.current
    CockpitCard(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(enabled = !isConnecting) { onConnectOrPair() }
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .background(
                        color = if (item.isObdLike) colors.secondary.copy(alpha = 0.16f)
                        else colors.accent.copy(alpha = 0.14f),
                        shape = CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (item.isObdLike) "OBD" else "BT",
                    color = if (item.isObdLike) colors.secondary else colors.accent,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Black
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.name,
                    color = colors.ink,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${item.address} · ${item.transportLabel}" +
                        if (item.isBonded) " · Paired" else " · Tap to pair",
                    color = colors.dimInk,
                    style = TextStyle(fontSize = 11.sp).tabular(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (!item.isBonded && onEnterPin != null) {
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "PIN",
                    color = colors.warn,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .border(0.75.dp, colors.warn.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
                        .clickable(enabled = !isConnecting, onClick = onEnterPin)
                        .padding(horizontal = 8.dp, vertical = 5.dp)
                )
            }

            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = when {
                    isConnecting -> "…"
                    item.isBonded -> "Connect"
                    else -> "Pair"
                },
                color = if (isConnecting) colors.dimInk else colors.accent,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@Composable
private fun ManualPinEntryDialog(
    state: InAppPairingState.NeedManualPin,
    onDismiss: () -> Unit,
    onSubmitPin: (String) -> Unit,
    onUseSystemPrompt: () -> Unit
) {
    val colors = LocalCockpitColors.current
    var pinText by remember(state.item.address) { mutableStateOf("1234") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        title = {
            Text("Pair ${state.item.name}", color = colors.ink, fontWeight = FontWeight.Bold)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = state.statusNote,
                    color = colors.subInk,
                    fontSize = 12.sp,
                    lineHeight = 17.sp
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("1234", "1111", "0000", "6789").forEach { preset ->
                        val selected = pinText == preset
                        Text(
                            text = preset,
                            color = if (selected) colors.canvas else colors.accent,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (selected) colors.accent else colors.accent.copy(alpha = 0.14f))
                                .clickable { pinText = preset }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
                OutlinedTextField(
                    value = pinText,
                    onValueChange = { pinText = it },
                    label = { Text("Pairing PIN", color = colors.dimInk) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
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
            Button(
                onClick = { onSubmitPin(pinText) },
                enabled = pinText.trim().isNotEmpty(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.accent,
                    contentColor = colors.canvas
                )
            ) {
                Text("Pair & Connect", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onUseSystemPrompt) {
                    Text("OS Dialog", color = colors.warn, fontWeight = FontWeight.SemiBold)
                }
                TextButton(onClick = onDismiss) {
                    Text("Cancel", color = colors.dimInk)
                }
            }
        }
    )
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
            maxLines = 2
        )
    }
}
