package com.motocortex.core.bluetooth

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.IntentCompat

/**
 * Pure Kotlin state machine enforcing MotoCortex's deterministic OBD-II pairing PIN sequence:
 * 1. Tests `1234` first
 * 2. If `1234` fails, tests `1111` next
 * 3. If `1111` also fails, stops auto-trying and hands off to manual in-app/system PIN entry.
 *
 * Also supports explicit custom user PINs and explicit pass-through to the OS dialog.
 */
internal class PairingPinPolicy(
    val deviceAddress: String,
    val autoPins: List<String> = DEFAULT_AUTO_PINS
) {
    companion object {
        val DEFAULT_AUTO_PINS = listOf("1234", "1111")
    }

    var attemptIndex: Int = 0
        private set

    var customPin: String? = null
        private set

    var allowSystemDialog: Boolean = false
        private set

    fun currentPin(): String? {
        if (allowSystemDialog) return null
        val manual = customPin
        if (!manual.isNullOrBlank()) return manual
        return autoPins.getOrNull(attemptIndex)
    }

    fun currentAttemptNumber(): Int = attemptIndex + 1

    fun totalAutoAttempts(): Int = autoPins.size

    fun shouldInterceptBroadcast(): Boolean = !allowSystemDialog && currentPin() != null

    /**
     * Records a failed bond attempt.
     * @return true if another automatic PIN (`1111`) remains to be tried; false if manual PIN entry is required.
     */
    fun onAttemptFailed(): Boolean {
        if (allowSystemDialog || !customPin.isNullOrBlank()) {
            customPin = null
            allowSystemDialog = false
            attemptIndex = autoPins.size
            return false
        }
        attemptIndex++
        return attemptIndex < autoPins.size
    }

    fun switchToCustomPin(pin: String) {
        customPin = pin.trim()
        allowSystemDialog = false
    }

    fun switchToSystemDialog() {
        customPin = null
        allowSystemDialog = true
    }
}

/**
 * Coordinates foreground in-app pairing ONLY while the user initiates pairing inside MotoCortex.
 * System Bluetooth Settings outside MotoCortex is NEVER intercepted or aborted.
 */
internal object AutoPairingCoordinator {
    @Volatile
    private var activePolicy: PairingPinPolicy? = null

    fun startAutoSequence(address: String): PairingPinPolicy {
        return PairingPinPolicy(address).also { activePolicy = it }
    }

    fun startCustomPin(address: String, pin: String): PairingPinPolicy {
        return PairingPinPolicy(address).apply {
            switchToCustomPin(pin)
        }.also { activePolicy = it }
    }

    fun startSystemPrompt(address: String): PairingPinPolicy {
        return PairingPinPolicy(address).apply {
            switchToSystemDialog()
        }.also { activePolicy = it }
    }

    fun currentPolicyFor(address: String?): PairingPinPolicy? {
        val policy = activePolicy ?: return null
        if (address.isNullOrBlank()) return null
        return if (policy.deviceAddress.equals(address, ignoreCase = true)) policy else null
    }

    fun clear(address: String? = null) {
        val policy = activePolicy ?: return
        if (address == null || policy.deviceAddress.equals(address, ignoreCase = true)) {
            activePolicy = null
        }
    }
}

/**
 * Foreground-registered receiver for [BluetoothDevice.ACTION_PAIRING_REQUEST].
 *
 * Only intercepts broadcasts for the exact device currently being paired inside MotoCortex's
 * Connect Adapter flow — preventing Android System Bluetooth Settings from failing with
 * `"Can't communicate with OBDII"` due to background broadcast hijacking.
 */
class AutoPairingReceiver : BroadcastReceiver() {

    companion object {
        private const val TAG = "AutoPairingReceiver"
        // Hidden SDK constant (BluetoothDevice.PAIRING_VARIANT_PIN_16_DIGITS = 7)
        private const val PAIRING_VARIANT_PIN_16_DIGITS = 7
        private val OBD_NAME_TOKENS = listOf(
            "OBD", "ELM", "V-LINK", "VLINK", "VGATE", "KONNWEI", "CARISTA", "BAFX", "VEEPEAK"
        )

        fun isObdAdapterName(name: String?): Boolean {
            if (name.isNullOrBlank()) return false
            val upper = name.uppercase()
            return OBD_NAME_TOKENS.any { upper.contains(it) }
        }
    }

    @SuppressLint("MissingPermission")
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != BluetoothDevice.ACTION_PAIRING_REQUEST) return

        val device = IntentCompat.getParcelableExtra(
            intent,
            BluetoothDevice.EXTRA_DEVICE,
            BluetoothDevice::class.java
        ) ?: return

        val policy = AutoPairingCoordinator.currentPolicyFor(device.address) ?: return
        if (!policy.shouldInterceptBroadcast()) return

        val variant = intent.getIntExtra(
            BluetoothDevice.EXTRA_PAIRING_VARIANT,
            BluetoothDevice.ERROR
        )
        val pin = policy.currentPin() ?: return

        try {
            when (variant) {
                BluetoothDevice.PAIRING_VARIANT_PIN,
                PAIRING_VARIANT_PIN_16_DIGITS -> {
                    Log.i(TAG, "Applying PIN '$pin' to ${device.name} (${device.address})")
                    val applied = device.setPin(pin.toByteArray(Charsets.UTF_8))
                    if (applied) {
                        abortBroadcast()
                    } else {
                        Log.w(TAG, "device.setPin() returned false for ${device.address}; allowing system fallback")
                    }
                }
                BluetoothDevice.PAIRING_VARIANT_PASSKEY_CONFIRMATION -> {
                    device.setPairingConfirmation(true)
                    abortBroadcast()
                }
                else -> {
                    Log.d(TAG, "Unhandled pairing variant=$variant for ${device.address}; leaving for OS")
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to apply programmatic PIN cleanly", e)
        }
    }
}
