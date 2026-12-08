package com.motocortex.ui.theme

import android.os.Build
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LiquidGlassFallbackTest {

    @Test
    fun `API 33+ keeps FULL liquid glass when stationary or rideMode disabled`() {
        assertEquals(
            LiquidGlassMode.FULL,
            resolveEffectiveGlassMode(
                configured = LiquidGlassMode.FULL,
                rideModeEnabled = false,
                speedKmh = 85.0,
                sdkInt = Build.VERSION_CODES.TIRAMISU
            )
        )
        assertEquals(
            LiquidGlassMode.FULL,
            resolveEffectiveGlassMode(
                configured = LiquidGlassMode.FULL,
                rideModeEnabled = true,
                speedKmh = 28.0,
                sdkInt = Build.VERSION_CODES.VANILLA_ICE_CREAM
            )
        )
    }

    @Test
    fun `API 26 to 32 falls back gracefully from FULL to LITE`() {
        assertEquals(
            LiquidGlassMode.LITE,
            resolveEffectiveGlassMode(
                configured = LiquidGlassMode.FULL,
                rideModeEnabled = false,
                speedKmh = 0.0,
                sdkInt = Build.VERSION_CODES.O
            )
        )
        assertEquals(
            LiquidGlassMode.LITE,
            resolveEffectiveGlassMode(
                configured = LiquidGlassMode.FULL,
                rideModeEnabled = false,
                speedKmh = 0.0,
                sdkInt = Build.VERSION_CODES.S_V2
            )
        )
    }

    @Test
    fun `highway RIDE mode above 30 kmh downgrades FULL to LITE regardless of API level`() {
        assertEquals(
            LiquidGlassMode.LITE,
            resolveEffectiveGlassMode(
                configured = LiquidGlassMode.FULL,
                rideModeEnabled = true,
                speedKmh = 31.0,
                sdkInt = Build.VERSION_CODES.TIRAMISU
            )
        )
        // Exactly 30.0 stays FULL until strictly > 30.0
        assertEquals(
            LiquidGlassMode.FULL,
            resolveEffectiveGlassMode(
                configured = LiquidGlassMode.FULL,
                rideModeEnabled = true,
                speedKmh = 30.0,
                sdkInt = Build.VERSION_CODES.TIRAMISU
            )
        )
    }

    @Test
    fun `explicit OFF mode stays OFF regardless of API level or speed`() {
        assertEquals(
            LiquidGlassMode.OFF,
            resolveEffectiveGlassMode(
                configured = LiquidGlassMode.OFF,
                rideModeEnabled = false,
                speedKmh = 0.0,
                sdkInt = Build.VERSION_CODES.VANILLA_ICE_CREAM
            )
        )
        assertEquals(
            LiquidGlassMode.OFF,
            resolveEffectiveGlassMode(
                configured = LiquidGlassMode.OFF,
                rideModeEnabled = true,
                speedKmh = 90.0,
                sdkInt = Build.VERSION_CODES.O
            )
        )
    }

    @Test
    fun `explicit LITE remains LITE on both pre-33 and 33+ devices`() {
        assertEquals(
            LiquidGlassMode.LITE,
            resolveEffectiveGlassMode(
                configured = LiquidGlassMode.LITE,
                rideModeEnabled = false,
                speedKmh = 0.0,
                sdkInt = Build.VERSION_CODES.TIRAMISU
            )
        )
    }

    @Test
    fun `theme layout, palette, and glass mode parsers match id and enum names case-insensitively`() {
        assertEquals(LiquidGlassMode.LITE, LiquidGlassMode.fromId("lite"))
        assertEquals(LiquidGlassMode.OFF, LiquidGlassMode.fromId(" OFF "))
        assertNull(LiquidGlassMode.fromId("unknown"))

        assertEquals(HudLayout.FIGHTER_COCKPIT, HudLayout.fromId("fighter"))
        assertEquals(HudPalette.DAYLIGHT, HudPalette.fromId("daylight"))
        assertEquals(HudPalette.RACING_AMBER, HudPalette.fromId("RACING_AMBER"))
    }

    @Test
    fun `hardware backdrop support gates match Android S (31) blur and Tiramisu (33) lens`() {
        assertEquals(false, isGlassSupported(Build.VERSION_CODES.R))
        assertEquals(true, isGlassSupported(Build.VERSION_CODES.S))
        assertEquals(true, isGlassSupported(Build.VERSION_CODES.TIRAMISU))

        assertEquals(false, isLensSupported(Build.VERSION_CODES.S_V2))
        assertEquals(true, isLensSupported(Build.VERSION_CODES.TIRAMISU))
        assertEquals(true, isLensSupported(Build.VERSION_CODES.VANILLA_ICE_CREAM))
    }
}
