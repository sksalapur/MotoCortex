package com.motocortex.core.bluetooth

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoPairingPinPolicyTest {

    @After
    fun cleanup() {
        AutoPairingCoordinator.clear()
    }

    @Test
    fun `auto pairing sequence tests 1234 first, then 1111, then stops for manual entry`() {
        val policy = PairingPinPolicy("AA:BB:CC:DD:EE:FF")

        assertEquals("1234", policy.currentPin())
        assertEquals(1, policy.currentAttemptNumber())
        assertTrue(policy.shouldInterceptBroadcast())

        // Attempt 1 (1234) fails -> advances to 1111
        val hasNext = policy.onAttemptFailed()
        assertTrue(hasNext)
        assertEquals("1111", policy.currentPin())
        assertEquals(2, policy.currentAttemptNumber())
        assertTrue(policy.shouldInterceptBroadcast())

        // Attempt 2 (1111) fails -> hands off to manual entry
        val hasMore = policy.onAttemptFailed()
        assertFalse(hasMore)
        assertNull(policy.currentPin())
        assertFalse(policy.shouldInterceptBroadcast())
    }

    @Test
    fun `coordinator only intercepts exact active in-app target and leaves OS Bluetooth Settings untouched`() {
        assertNull(AutoPairingCoordinator.currentPolicyFor("AA:BB:CC:DD:EE:FF"))

        AutoPairingCoordinator.startAutoSequence("AA:BB:CC:DD:EE:FF")
        assertEquals("1234", AutoPairingCoordinator.currentPolicyFor("aa:bb:cc:dd:ee:ff")?.currentPin())
        assertNull(AutoPairingCoordinator.currentPolicyFor("11:22:33:44:55:66"))

        val systemPolicy = AutoPairingCoordinator.startSystemPrompt("AA:BB:CC:DD:EE:FF")
        assertFalse(systemPolicy.shouldInterceptBroadcast())
        assertNull(systemPolicy.currentPin())
    }

    @Test
    fun `custom PIN applies cleanly and fails once back to manual dialog`() {
        val policy = AutoPairingCoordinator.startCustomPin("AA:BB:CC:DD:EE:FF", " 6789 ")
        assertEquals("6789", policy.currentPin())
        assertTrue(policy.shouldInterceptBroadcast())

        assertFalse(policy.onAttemptFailed())
        assertNull(policy.currentPin())
    }

    @Test
    fun `OBD adapter name matcher detects common ELM and OBD clones cleanly`() {
        assertTrue(AutoPairingReceiver.isObdAdapterName("OBDII"))
        assertTrue(AutoPairingReceiver.isObdAdapterName("ELM327 v1.5"))
        assertTrue(AutoPairingReceiver.isObdAdapterName("V-LINK OBD"))
        assertTrue(AutoPairingReceiver.isObdAdapterName("Vgate iCar"))
        assertFalse(AutoPairingReceiver.isObdAdapterName("realme Buds T500 Pro"))
        assertFalse(AutoPairingReceiver.isObdAdapterName("Tribit XSound Go"))
    }
}
