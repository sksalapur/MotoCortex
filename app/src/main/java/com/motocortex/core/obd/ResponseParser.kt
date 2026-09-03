package com.motocortex.core.obd

import android.util.Log

/**
 * Parses raw ELM327 response strings into structured results.
 *
 * ## Response parsing pipeline
 * ```
 * Raw string:  "41 0C 15 9C \r\r>"
 *      ↓  Strip whitespace, \r, \n, >
 * Clean hex:   "410C159C"
 *      ↓  Validate prefix matches expected PID
 * Data bytes:  A=0x15 (21), B=0x9C (156)
 *      ↓  Apply formula via ObdCommand.decoder
 * Result:      1383.0 RPM
 * ```
 *
 * ## Error responses handled
 * - `NO DATA` — ECU didn't respond (PID unsupported or bus timeout)
 * - `UNABLE TO CONNECT` — No CAN bus communication
 * - `?` — Invalid command syntax
 * - `STOPPED` — Command interrupted
 * - `BUS INIT: ...ERROR` — Protocol initialization failure
 * - `CAN ERROR` — CAN bus error
 */
object ResponseParser {

    private const val TAG = "ResponseParser"

    /**
     * Known ELM327 error response strings.
     * Any response containing one of these is treated as an error.
     */
    private val ERROR_PATTERNS = listOf(
        "NO DATA",
        "UNABLE TO CONNECT",
        "BUS INIT",
        "BUS ERROR",
        "CAN ERROR",
        "STOPPED",
        "ERROR",
        "?"
    )

    /**
     * Parses a raw ELM327 response string for a given [ObdCommand].
     *
     * @param rawResponse The raw string received from the ELM327 (may include whitespace, \r, >).
     * @param command The [ObdCommand] that was sent, used for prefix validation and decoding.
     * @return [ObdResponse.Success] with decoded value, or [ObdResponse.Error] with reason.
     */
    fun parse(rawResponse: String?, command: ObdCommand): ObdResponse {
        // Null or empty response
        if (rawResponse.isNullOrBlank()) {
            return ObdResponse.Error(
                pidCode = command.command,
                reason = "Empty response"
            )
        }

        val cleaned = cleanResponse(rawResponse)

        // Check for error patterns
        val errorMatch = ERROR_PATTERNS.firstOrNull { cleaned.uppercase().contains(it) }
        if (errorMatch != null) {
            Log.d(TAG, "Error response for ${command.command}: '$cleaned' (matched: $errorMatch)")
            return ObdResponse.Error(
                pidCode = command.command,
                reason = errorMatch
            )
        }

        // Special handling for AT commands (e.g. ATRV → "12.6V" or "14.2")
        if (command.isAtCommand) {
            return parseAtResponse(cleaned, command)
        }

        // Standard Mode 01 PID parsing
        return parseMode01Response(cleaned, command)
    }

    /**
     * Parses a standard Mode 01 OBD-II response.
     *
     * Expected format after cleaning: "410CXXYY" where 41 = response mode,
     * 0C = PID, XX = byte A, YY = byte B (if 2-byte PID).
     */
    private fun parseMode01Response(cleaned: String, command: ObdCommand): ObdResponse {
        val expectedPrefix = command.expectedResponsePrefix

        // Strip spaces for hex parsing
        val hex = cleaned.replace(" ", "").uppercase()

        // Validate response prefix
        if (!hex.startsWith(expectedPrefix.uppercase())) {
            Log.w(TAG, "Prefix mismatch for ${command.command}: " +
                    "expected '$expectedPrefix', got '${hex.take(4)}'")
            return ObdResponse.Error(
                pidCode = command.command,
                reason = "Unexpected response prefix"
            )
        }

        // Extract data bytes after the prefix
        val dataHex = hex.substring(expectedPrefix.length)

        // Validate we have enough data bytes
        val expectedHexChars = command.dataBytes * 2
        if (dataHex.length < expectedHexChars) {
            Log.w(TAG, "Insufficient data for ${command.command}: " +
                    "expected $expectedHexChars hex chars, got ${dataHex.length} ('$dataHex')")
            return ObdResponse.Error(
                pidCode = command.command,
                reason = "Insufficient data bytes"
            )
        }

        return try {
            val byteA = if (command.dataBytes >= 1) {
                Integer.parseInt(dataHex.substring(0, 2), 16)
            } else 0

            val byteB = if (command.dataBytes >= 2) {
                Integer.parseInt(dataHex.substring(2, 4), 16)
            } else 0

            val value = command.decoder(byteA, byteB)

            ObdResponse.Success(
                pidCode = command.command,
                byteA = byteA,
                byteB = byteB,
                value = value,
                unit = command.unit,
                name = command.name
            )
        } catch (e: NumberFormatException) {
            Log.e(TAG, "Hex parse error for ${command.command}: '$dataHex'", e)
            ObdResponse.Error(
                pidCode = command.command,
                reason = "Invalid hex data: '$dataHex'"
            )
        }
    }

    /**
     * Parses AT command responses (e.g. ATRV → "12.6V" or "14.2").
     * Extracts the first floating-point number from the response string.
     */
    private fun parseAtResponse(cleaned: String, command: ObdCommand): ObdResponse {
        // Extract the first floating point number from the response
        val numberRegex = Regex("(\\d+\\.?\\d*)")
        val match = numberRegex.find(cleaned)

        return if (match != null) {
            val value = match.value.toDoubleOrNull()
            if (value != null) {
                ObdResponse.Success(
                    pidCode = command.command,
                    byteA = 0,
                    byteB = 0,
                    value = value,
                    unit = command.unit,
                    name = command.name
                )
            } else {
                ObdResponse.Error(
                    pidCode = command.command,
                    reason = "Could not parse number from '$cleaned'"
                )
            }
        } else {
            ObdResponse.Error(
                pidCode = command.command,
                reason = "No number found in AT response: '$cleaned'"
            )
        }
    }

    /**
     * Strips control characters, whitespace variations, and the ELM327 prompt.
     */
    private fun cleanResponse(raw: String): String {
        return raw
            .replace("\r", " ")
            .replace("\n", " ")
            .replace(">", "")
            .trim()
    }
}

/**
 * Sealed interface representing the result of parsing an ELM327 response.
 */
sealed interface ObdResponse {

    /** The PID command code that generated this response. */
    val pidCode: String

    /**
     * Successfully decoded PID response.
     *
     * @property pidCode The PID command (e.g. "010C").
     * @property byteA The first data byte (0–255).
     * @property byteB The second data byte (0–255), or 0 for single-byte PIDs.
     * @property value The decoded physical value after applying the formula.
     * @property unit The unit string (e.g. "RPM", "°C").
     * @property name The human-readable metric name.
     */
    data class Success(
        override val pidCode: String,
        val byteA: Int,
        val byteB: Int,
        val value: Double,
        val unit: String,
        val name: String
    ) : ObdResponse

    /**
     * Failed to decode — ECU returned an error or data was invalid.
     *
     * @property pidCode The PID command that failed.
     * @property reason Human-readable error description.
     */
    data class Error(
        override val pidCode: String,
        val reason: String
    ) : ObdResponse
}
