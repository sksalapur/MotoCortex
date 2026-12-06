package com.motocortex.core.bluetooth

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.IntentCompat

/**
 * Automatically attempts to pair with ELM327 adapters using common PINs (1234, 0000).
 * 
 * Flow:
 * 1. First attempt: tries "1234".
 * 2. If it fails, the system sends another pairing request, and we try "0000".
 * 3. If that fails, we stop intercepting and let the system show the PIN entry dialog.
 */
class AutoPairingReceiver : BroadcastReceiver() {
    
    companion object {
        private const val TAG = "AutoPairingReceiver"
        private val pinAttempts = mutableMapOf<String, Int>()
    }

    @SuppressLint("MissingPermission")
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == BluetoothDevice.ACTION_PAIRING_REQUEST) {
            val device = IntentCompat.getParcelableExtra(
                intent,
                BluetoothDevice.EXTRA_DEVICE,
                BluetoothDevice::class.java
            )
            
            if (device != null) {
                val name = device.name?.uppercase() ?: ""
                
                // Only auto-pair for devices that look like OBD/ELM adapters
                if (name.contains("OBD") || name.contains("ELM")) {
                    val address = device.address
                    val attempts = pinAttempts.getOrDefault(address, 0)
                    
                    try {
                        when (attempts) {
                            0 -> {
                                Log.i(TAG, "Auto-pairing attempt 1 with 1234 for $name ($address)")
                                val pinBytes = "1234".toByteArray()
                                device.setPin(pinBytes)
                                abortBroadcast() // Prevent the system dialog from showing
                                pinAttempts[address] = 1
                            }
                            1 -> {
                                Log.i(TAG, "Auto-pairing attempt 2 with 0000 for $name ($address)")
                                val pinBytes = "0000".toByteArray()
                                device.setPin(pinBytes)
                                abortBroadcast() // Prevent the system dialog from showing
                                pinAttempts[address] = 2
                            }
                            else -> {
                                Log.w(TAG, "Auto-pairing failed for $name ($address). Falling back to manual entry.")
                                // Let the system show the standard PIN dialog
                                pinAttempts.remove(address)
                            }
                        }
                    } catch (e: Exception) {
                        Log.e(TAG, "Failed to set PIN programmatically", e)
                    }
                }
            }
        }
    }
}
