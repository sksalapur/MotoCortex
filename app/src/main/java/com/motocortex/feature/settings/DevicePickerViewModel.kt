package com.motocortex.feature.settings

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.compose.runtime.Immutable
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.motocortex.core.bluetooth.AutoPairingCoordinator
import com.motocortex.core.bluetooth.AutoPairingReceiver
import com.motocortex.core.bluetooth.ConnectionState
import com.motocortex.core.bluetooth.Elm327Service
import com.motocortex.core.bluetooth.PairingPinPolicy
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@Immutable
data class BtAdapterItem(
    val address: String,
    val name: String,
    val isBonded: Boolean,
    val isObdLike: Boolean,
    val transportLabel: String,
    internal val device: BluetoothDevice
)

sealed interface InAppPairingState {
    data object Idle : InAppPairingState
    data class Pairing(
        val item: BtAdapterItem,
        val activePin: String?,
        val attemptNumber: Int,
        val totalAttempts: Int,
        val usingSystemPrompt: Boolean = false
    ) : InAppPairingState

    data class NeedManualPin(
        val item: BtAdapterItem,
        val statusNote: String
    ) : InAppPairingState
}

/**
 * ViewModel for the OBD-II Bluetooth Connect Adapter screen.
 *
 * Manages bonded + actively discovered Bluetooth Classic/Dual adapters, exposes live Refresh/Scan,
 * and handles in-app pairing using `1234` -> `1111` -> manual PIN entry without breaking
 * Android's native Bluetooth settings.
 */
@SuppressLint("MissingPermission")
@HiltViewModel
class DevicePickerViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val elm327Service: Elm327Service
) : ViewModel() {

    companion object {
        private const val TAG = "DevicePickerVM"
        private const val PAIRING_ATTEMPT_TIMEOUT_MS = 12_000L
        private const val RETRY_PIN_DELAY_MS = 650L
        private const val POST_BOND_CONNECT_DELAY_MS = 500L
    }

    val connectionState: StateFlow<ConnectionState> = elm327Service.connectionState

    private val bluetoothManager =
        context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val bluetoothAdapter: BluetoothAdapter?
        get() = bluetoothManager?.adapter

    private val _showAll = MutableStateFlow(false)
    val showAll: StateFlow<Boolean> = _showAll.asStateFlow()

    private val _isBluetoothEnabled = MutableStateFlow(bluetoothAdapter?.isEnabled == true)
    val isBluetoothEnabled: StateFlow<Boolean> = _isBluetoothEnabled.asStateFlow()

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private val _pairedDevices = MutableStateFlow<List<BtAdapterItem>>(emptyList())
    val pairedDevices: StateFlow<List<BtAdapterItem>> = _pairedDevices.asStateFlow()

    private val _nearbyDevices = MutableStateFlow<List<BtAdapterItem>>(emptyList())
    val nearbyDevices: StateFlow<List<BtAdapterItem>> = _nearbyDevices.asStateFlow()

    private val _hiddenNearbyCount = MutableStateFlow(0)
    val hiddenNearbyCount: StateFlow<Int> = _hiddenNearbyCount.asStateFlow()

    private val _scanNotice = MutableStateFlow<String?>(null)
    val scanNotice: StateFlow<String?> = _scanNotice.asStateFlow()

    private val _pairingState = MutableStateFlow<InAppPairingState>(InAppPairingState.Idle)
    val pairingState: StateFlow<InAppPairingState> = _pairingState.asStateFlow()

    private val discoveredRaw = linkedMapOf<String, BluetoothDevice>()
    private var activePolicy: PairingPinPolicy? = null
    private var activePairingDevice: BluetoothDevice? = null
    private var pairingTimeoutJob: Job? = null

    private val pairingReceiver = AutoPairingReceiver()
    private var pairingReceiverRegistered = false

    private val discoveryAndBondReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context, intent: Intent) {
            when (intent.action) {
                BluetoothAdapter.ACTION_STATE_CHANGED -> {
                    val btState = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)
                    val enabled = btState == BluetoothAdapter.STATE_ON
                    _isBluetoothEnabled.value = enabled
                    if (enabled) {
                        startScanAndRefresh()
                    } else {
                        _isScanning.value = false
                        discoveredRaw.clear()
                        rebuildLists()
                    }
                }

                BluetoothAdapter.ACTION_DISCOVERY_STARTED -> {
                    _isScanning.value = true
                    _scanNotice.value = null
                }

                BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> {
                    _isScanning.value = false
                    rebuildLists()
                }

                BluetoothDevice.ACTION_FOUND -> {
                    val found = IntentCompat.getParcelableExtra(
                        intent,
                        BluetoothDevice.EXTRA_DEVICE,
                        BluetoothDevice::class.java
                    ) ?: return
                    if (found.address != null) {
                        discoveredRaw[found.address] = found
                        rebuildLists()
                    }
                }

                BluetoothDevice.ACTION_BOND_STATE_CHANGED -> {
                    val device = IntentCompat.getParcelableExtra(
                        intent,
                        BluetoothDevice.EXTRA_DEVICE,
                        BluetoothDevice::class.java
                    ) ?: return
                    val bondState = intent.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, BluetoothDevice.ERROR)
                    val prevBondState = intent.getIntExtra(BluetoothDevice.EXTRA_PREVIOUS_BOND_STATE, BluetoothDevice.ERROR)
                    rebuildLists()
                    handleBondStateTransition(device, bondState, prevBondState)
                }
            }
        }
    }

    init {
        val filter = IntentFilter().apply {
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
            addAction(BluetoothAdapter.ACTION_DISCOVERY_STARTED)
            addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
            addAction(BluetoothDevice.ACTION_FOUND)
            addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED)
        }
        ContextCompat.registerReceiver(
            context,
            discoveryAndBondReceiver,
            filter,
            ContextCompat.RECEIVER_EXPORTED
        )
        refreshPairedOnly()
    }

    override fun onCleared() {
        super.onCleared()
        pairingTimeoutJob?.cancel()
        stopDiscoveryQuietly()
        AutoPairingCoordinator.clear()
        unregisterPairingReceiver()
        try {
            context.unregisterReceiver(discoveryAndBondReceiver)
        } catch (_: Exception) {
        }
    }

    fun refreshPairedOnly() {
        _isBluetoothEnabled.value = bluetoothAdapter?.isEnabled == true
        rebuildLists()
    }

    fun startScanAndRefresh() {
        val adapter = bluetoothAdapter
        if (adapter == null) {
            _scanNotice.value = "Bluetooth adapter unavailable on this device"
            return
        }
        _isBluetoothEnabled.value = adapter.isEnabled
        if (!adapter.isEnabled) {
            _isScanning.value = false
            _scanNotice.value = "Bluetooth is turned off. Enable Bluetooth to scan for OBD-II adapters."
            rebuildLists()
            return
        }
        if (!hasScanPermission()) {
            _scanNotice.value = "Bluetooth Scan & Location permissions are required to discover nearby adapters."
            rebuildLists()
            return
        }

        discoveredRaw.clear()
        rebuildLists()
        _scanNotice.value = null

        try {
            if (adapter.isDiscovering) {
                adapter.cancelDiscovery()
            }
            val started = adapter.startDiscovery()
            _isScanning.value = started
            if (!started) {
                _scanNotice.value = "Discovery could not start — check that Location & Bluetooth are enabled."
            }
        } catch (se: SecurityException) {
            _isScanning.value = false
            _scanNotice.value = "Missing Bluetooth permission: ${se.message}"
        }
    }

    fun toggleShowAll() {
        _showAll.value = !_showAll.value
        rebuildLists()
    }

    fun onDeviceClicked(item: BtAdapterItem) {
        stopDiscoveryQuietly()
        if (item.device.bondState == BluetoothDevice.BOND_BONDED) {
            AutoPairingCoordinator.clear()
            unregisterPairingReceiver()
            _pairingState.value = InAppPairingState.Idle
            elm327Service.connect(item.device)
        } else {
            startAutoPinSequence(item)
        }
    }

    fun openManualPinEntry(item: BtAdapterItem) {
        cancelInAppPairing()
        _pairingState.value = InAppPairingState.NeedManualPin(
            item = item,
            statusNote = "Enter your OBD-II adapter PIN (common defaults: 1234, 1111, 0000)."
        )
    }

    fun pairWithCustomPin(item: BtAdapterItem, rawPin: String) {
        val pin = rawPin.trim()
        if (pin.isEmpty()) return
        stopDiscoveryQuietly()
        ensurePairingReceiverRegistered()
        val policy = AutoPairingCoordinator.startCustomPin(item.address, pin)
        activePolicy = policy
        activePairingDevice = item.device
        _pairingState.value = InAppPairingState.Pairing(
            item = item,
            activePin = pin,
            attemptNumber = 1,
            totalAttempts = 1,
            usingSystemPrompt = false
        )
        launchBondAttempt(item, policy)
    }

    fun pairUsingSystemDialog(item: BtAdapterItem) {
        stopDiscoveryQuietly()
        unregisterPairingReceiver()
        val policy = AutoPairingCoordinator.startSystemPrompt(item.address)
        activePolicy = policy
        activePairingDevice = item.device
        _pairingState.value = InAppPairingState.Pairing(
            item = item,
            activePin = null,
            attemptNumber = 1,
            totalAttempts = 1,
            usingSystemPrompt = true
        )
        launchBondAttempt(item, policy)
    }

    fun cancelInAppPairing() {
        pairingTimeoutJob?.cancel()
        pairingTimeoutJob = null
        AutoPairingCoordinator.clear()
        activePolicy = null
        activePairingDevice = null
        unregisterPairingReceiver()
        _pairingState.value = InAppPairingState.Idle
    }

    fun disconnect() {
        cancelInAppPairing()
        elm327Service.disconnect()
    }

    private fun startAutoPinSequence(item: BtAdapterItem) {
        stopDiscoveryQuietly()
        ensurePairingReceiverRegistered()
        val policy = AutoPairingCoordinator.startAutoSequence(item.address)
        activePolicy = policy
        activePairingDevice = item.device
        _pairingState.value = InAppPairingState.Pairing(
            item = item,
            activePin = policy.currentPin(),
            attemptNumber = policy.currentAttemptNumber(),
            totalAttempts = policy.totalAutoAttempts()
        )
        launchBondAttempt(item, policy)
    }

    private fun launchBondAttempt(item: BtAdapterItem, policy: PairingPinPolicy) {
        pairingTimeoutJob?.cancel()
        val device = item.device

        if (device.bondState == BluetoothDevice.BOND_BONDED) {
            onBondSucceeded(device)
            return
        }

        val initiated = try {
            if (device.bondState == BluetoothDevice.BOND_NONE) {
                device.createBond()
            } else {
                // Already BOND_BONDING; await transition or timeout
                true
            }
        } catch (e: Exception) {
            Log.e(TAG, "createBond threw for ${item.address}: ${e.message}", e)
            false
        }

        if (!initiated) {
            handleAttemptFailure(item, policy, "Bluetooth pairing request failed to start.")
            return
        }

        pairingTimeoutJob = viewModelScope.launch {
            delay(PAIRING_ATTEMPT_TIMEOUT_MS)
            val current = _pairingState.value as? InAppPairingState.Pairing ?: return@launch
            if (!current.item.address.equals(item.address, ignoreCase = true)) return@launch
            if (item.device.bondState == BluetoothDevice.BOND_BONDED) {
                onBondSucceeded(item.device)
            } else {
                val pinLabel = policy.currentPin() ?: "system prompt"
                handleAttemptFailure(item, policy, "PIN $pinLabel timed out without pairing.")
            }
        }
    }

    private fun handleBondStateTransition(
        device: BluetoothDevice,
        bondState: Int,
        prevBondState: Int
    ) {
        val policy = activePolicy ?: return
        val currentState = _pairingState.value
        val activeItem = when (currentState) {
            is InAppPairingState.Pairing -> currentState.item
            is InAppPairingState.NeedManualPin -> currentState.item
            else -> return
        }
        if (!device.address.equals(activeItem.address, ignoreCase = true)) return

        when (bondState) {
            BluetoothDevice.BOND_BONDED -> onBondSucceeded(device)
            BluetoothDevice.BOND_NONE -> {
                if (prevBondState == BluetoothDevice.BOND_BONDING) {
                    val triedPin = policy.currentPin()
                    handleAttemptFailure(
                        activeItem,
                        policy,
                        if (triedPin != null) "PIN $triedPin was rejected by ${activeItem.name}."
                        else "Pairing was cancelled or rejected."
                    )
                }
            }
        }
    }

    private fun onBondSucceeded(device: BluetoothDevice) {
        pairingTimeoutJob?.cancel()
        pairingTimeoutJob = null
        AutoPairingCoordinator.clear(device.address)
        activePolicy = null
        activePairingDevice = null
        unregisterPairingReceiver()
        _pairingState.value = InAppPairingState.Idle
        rebuildLists()

        viewModelScope.launch {
            delay(POST_BOND_CONNECT_DELAY_MS)
            elm327Service.connect(device)
        }
    }

    private fun handleAttemptFailure(
        item: BtAdapterItem,
        policy: PairingPinPolicy,
        failureReason: String
    ) {
        pairingTimeoutJob?.cancel()
        pairingTimeoutJob = null

        val hasNextAutoPin = policy.onAttemptFailed()
        if (hasNextAutoPin) {
            val nextPin = policy.currentPin()
            _pairingState.value = InAppPairingState.Pairing(
                item = item,
                activePin = nextPin,
                attemptNumber = policy.currentAttemptNumber(),
                totalAttempts = policy.totalAutoAttempts()
            )
            viewModelScope.launch {
                delay(RETRY_PIN_DELAY_MS)
                if (_pairingState.value is InAppPairingState.Pairing && activePolicy === policy) {
                    launchBondAttempt(item, policy)
                }
            }
        } else {
            AutoPairingCoordinator.clear(item.address)
            activePolicy = null
            activePairingDevice = null
            unregisterPairingReceiver()
            _pairingState.value = InAppPairingState.NeedManualPin(
                item = item,
                statusNote = if (policy.allowSystemDialog) {
                    "System pairing did not complete. Enter PIN manually below or retry."
                } else {
                    "Auto-PINs 1234 & 1111 did not pair ($failureReason). Enter your adapter PIN below."
                }
            )
        }
    }

    private fun ensurePairingReceiverRegistered() {
        if (pairingReceiverRegistered) return
        val filter = IntentFilter(BluetoothDevice.ACTION_PAIRING_REQUEST).apply {
            priority = IntentFilter.SYSTEM_HIGH_PRIORITY - 1
        }
        ContextCompat.registerReceiver(
            context,
            pairingReceiver,
            filter,
            ContextCompat.RECEIVER_EXPORTED
        )
        pairingReceiverRegistered = true
    }

    private fun unregisterPairingReceiver() {
        if (!pairingReceiverRegistered) return
        try {
            context.unregisterReceiver(pairingReceiver)
        } catch (_: Exception) {
        }
        pairingReceiverRegistered = false
    }

    private fun stopDiscoveryQuietly() {
        try {
            val adapter = bluetoothAdapter ?: return
            if (hasScanPermission() && adapter.isDiscovering) {
                adapter.cancelDiscovery()
            }
        } catch (_: Exception) {
        } finally {
            _isScanning.value = false
        }
    }

    private fun hasScanPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_SCAN) ==
                PackageManager.PERMISSION_GRANTED &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED
        }
    }

    private fun rebuildLists() {
        val adapter = bluetoothAdapter
        if (adapter == null || !hasConnectPermission()) {
            _pairedDevices.value = emptyList()
            _nearbyDevices.value = emptyList()
            _hiddenNearbyCount.value = 0
            return
        }

        val showAllDevices = _showAll.value
        val bondedSet = try {
            adapter.bondedDevices?.toList().orEmpty()
        } catch (_: SecurityException) {
            emptyList()
        }
        val bondedAddresses = bondedSet.mapNotNull { it.address }.toSet()

        val allPairedItems = bondedSet
            .map { toItem(it, bonded = true) }
            .sortedWith(compareByDescending<BtAdapterItem> { it.isObdLike }.thenBy { it.name })

        _pairedDevices.value = if (showAllDevices) {
            allPairedItems
        } else {
            allPairedItems.filter { it.isObdLike }
        }

        val unbondedNearbyAll = discoveredRaw.values
            .filter { it.address != null && it.address !in bondedAddresses }
            .map { toItem(it, bonded = false) }
            .sortedWith(compareByDescending<BtAdapterItem> { it.isObdLike }.thenBy { it.name })

        val visibleNearby = if (showAllDevices) {
            unbondedNearbyAll
        } else {
            unbondedNearbyAll.filter { it.isObdLike }
        }
        _nearbyDevices.value = visibleNearby
        _hiddenNearbyCount.value = (unbondedNearbyAll.size - visibleNearby.size).coerceAtLeast(0)
    }

    private fun hasConnectPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    private fun toItem(device: BluetoothDevice, bonded: Boolean): BtAdapterItem {
        val rawName = try {
            device.name?.takeIf { it.isNotBlank() }
        } catch (_: SecurityException) {
            null
        } ?: "Unknown (${device.address})"

        val typeLabel = try {
            when (device.type) {
                BluetoothDevice.DEVICE_TYPE_CLASSIC -> "Classic"
                BluetoothDevice.DEVICE_TYPE_DUAL -> "Dual"
                BluetoothDevice.DEVICE_TYPE_LE -> "BLE"
                else -> "BT"
            }
        } catch (_: SecurityException) {
            "BT"
        }

        return BtAdapterItem(
            address = device.address,
            name = rawName,
            isBonded = bonded,
            isObdLike = AutoPairingReceiver.isObdAdapterName(rawName),
            transportLabel = typeLabel,
            device = device
        )
    }
}
