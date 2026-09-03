package com.motocortex.core.obd

/**
 * Represents a single OBD-II PID command that can be sent to the ECU.
 *
 * Each [ObdCommand] encapsulates everything needed to request, decode,
 * and display a single engine parameter:
 * - The raw hex command string to send
 * - A human-readable name and unit for display
 * - The number of data bytes in the response (1 or 2)
 * - A decoder lambda that converts raw bytes A,B → physical value
 * - Min/max range for gauge rendering
 *
 * @property command The OBD-II command string (e.g. "010C" for RPM, "ATRV" for voltage).
 * @property name Human-readable metric name (e.g. "Engine RPM").
 * @property unit Display unit (e.g. "RPM", "km/h", "°C").
 * @property dataBytes Number of data bytes in the response: 1 for single-byte PIDs, 2 for dual-byte.
 * @property decoder Lambda that takes bytes A (high) and B (low) and returns the physical value.
 *                   For single-byte PIDs, B is always 0.
 * @property minValue Minimum expected physical value (for gauge scale).
 * @property maxValue Maximum expected physical value (for gauge scale).
 * @property isAtCommand True if this is an AT command (e.g. "ATRV") rather than a Mode 01 PID.
 */
data class ObdCommand(
    val command: String,
    val name: String,
    val unit: String,
    val dataBytes: Int,
    val decoder: (Int, Int) -> Double,
    val minValue: Double,
    val maxValue: Double,
    val isAtCommand: Boolean = false
) {
    /**
     * The expected response prefix for Mode 01 commands.
     * E.g., command "010C" expects response starting with "410C".
     * AT commands don't have a standard prefix.
     */
    val expectedResponsePrefix: String
        get() = if (!isAtCommand && command.startsWith("01")) {
            "41${command.substring(2)}"
        } else {
            ""
        }
}
