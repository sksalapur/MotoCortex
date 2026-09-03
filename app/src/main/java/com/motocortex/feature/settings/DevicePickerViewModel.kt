package com.motocortex.feature.settings

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.Context
import androidx.lifecycle.ViewModel
import com.motocortex.core.bluetooth.ConnectionState
import com.motocortex.core.bluetooth.Elm327Service
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject

/**
 * ViewModel for the device picker screen.
 *
 * Reads the list of paired Bluetooth devices, optionally filtered
 * to show only OBD/ELM adapters, and delegates connection actions
 * to [Elm327Service].
 */
@HiltViewModel
class DevicePickerViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val elm327Service: Elm327Service
) : ViewModel() {

    /** Observable connection state from the ELM327 service. */
    val connectionState: StateFlow<ConnectionState> = elm327Service.connectionState

    private val _showAll = MutableStateFlow(false)
    /** Whether to show all paired devices or only OBD/ELM-filtered ones. */
    val showAll: StateFlow<Boolean> = _showAll.asStateFlow()

    /**
     * Returns the list of paired Bluetooth devices.
     *
     * When [showAllDevices] is false, filters to devices whose name
     * contains "OBD" or "ELM" (case-insensitive).
     */
    @SuppressLint("MissingPermission")
    fun getPairedDevices(showAllDevices: Boolean): List<BluetoothDevice> {
        val bluetoothManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val adapter = bluetoothManager?.adapter ?: return emptyList()
        val paired = adapter.bondedDevices?.toList() ?: emptyList()

        return if (showAllDevices) {
            paired
        } else {
            paired.filter { device ->
                val name = device.name?.uppercase() ?: ""
                name.contains("OBD") || name.contains("ELM")
            }
        }
    }

    /** Toggle between showing all devices and only OBD/ELM adapters. */
    fun toggleShowAll() {
        _showAll.value = !_showAll.value
    }

    /** Initiate connection to the selected Bluetooth device. */
    fun connectToDevice(device: BluetoothDevice) {
        elm327Service.connect(device)
    }

    /** Disconnect from the current adapter. */
    fun disconnect() {
        elm327Service.disconnect()
    }
}
