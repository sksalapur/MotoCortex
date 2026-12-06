package com.motocortex.core.bluetooth

import androidx.compose.runtime.Immutable

/**
 * Sealed interface representing the Bluetooth connection lifecycle
 * for the ELM327 OBD-II adapter.
 *
 * Exposed as StateFlow<ConnectionState> from [Elm327Service] so the UI
 * can react to every transition:
 *
 *   Disconnected → Connecting → Initializing → Live
 *                                                ↓
 *                                          Reconnecting → Disconnected
 *                                                ↓
 *                                              Error
 */
@Immutable
sealed interface ConnectionState {

    /** No active connection. Initial state and terminal failure state. */
    data object Disconnected : ConnectionState

    /** RFCOMM socket is being created to the named device. */
    data class Connecting(val deviceName: String) : ConnectionState

    /**
     * Socket is open; sending AT initialization commands.
     * [step] is the AT command currently being sent (e.g. "ATZ", "ATSP6").
     */
    data class Initializing(val step: String) : ConnectionState

    /**
     * Fully initialized and actively polling PIDs.
     * [protocol] is the OBD protocol string (e.g. "ISO 15765-4 CAN").
     * [elmVersion] is parsed from the ATZ reset banner (e.g. "ELM327 v1.5").
     */
    data class Live(val protocol: String, val elmVersion: String) : ConnectionState

    /**
     * Connection lost — attempting to re-establish.
     * [attempt] is the current retry number (1-based).
     * [maxAttempts] is the retry ceiling before giving up (default 5).
     *
     * During reconnection, last-known PID values are retained on the HUD
     * with an amber "Stale" badge.
     */
    data class Reconnecting(val attempt: Int, val maxAttempts: Int = 5) : ConnectionState

    /**
     * A non-recoverable error has occurred.
     * [reason] is a human-readable description for logging / display.
     */
    data class Error(val reason: String) : ConnectionState
}
