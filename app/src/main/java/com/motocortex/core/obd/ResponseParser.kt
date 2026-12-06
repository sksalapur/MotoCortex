package com.motocortex.core.obd

import android.util.Log

/**
 * Parses raw ELM327 response strings into structured results.
 *
 * Handles standard SAE J1979 Mode 01 PIDs, AT responses (such as `ATRV`),
 * UDS Negative Response Code `7F xx 78` (Response Pending) without triggering
 * false `NO DATA` backoffs, and generic UDS NRCs (`7F xx yy`).
 */
object ResponseParser {

    private const val TAG = "ResponseParser"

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

    /** UDS NRC 0x78: Response Pending (`7F <serviceId> 78`). */
    private val NRC_RESPONSE_PENDING_REGEX = Regex("7F([0-9A-F]{2})78")

    /** Generic UDS Negative Response (`7F <serviceId> <nrc>`). */
    private val NRC_GENERIC_REGEX = Regex("^7F([0-9A-F]{2})([0-9A-F]{2})")

    /**
     * Parses a raw ELM327 response string for a given [ObdCommand].
     */
    fun parse(rawResponse: String?, command: ObdCommand): ObdResponse {
        if (rawResponse.isNullOrBlank()) {
            return ObdResponse.Error(
                pidCode = command.command,
                reason = "Empty response"
            )
        }

        val cleaned = cleanResponse(rawResponse)

        val errorMatch = ERROR_PATTERNS.firstOrNull { cleaned.uppercase().contains(it) }
        if (errorMatch != null) {
            logDebug("Error response for ${command.command}: '$cleaned' (matched: $errorMatch)")
            return ObdResponse.Error(
                pidCode = command.command,
                reason = errorMatch
            )
        }

        if (command.isAtCommand) {
            return parseAtResponse(cleaned, command)
        }

        return parseMode01Response(cleaned, command)
    }

    private fun parseMode01Response(cleaned: String, command: ObdCommand): ObdResponse {
        val expectedPrefix = command.expectedResponsePrefix.uppercase()
        var hex = cleaned.replace(" ", "").uppercase()

        // Strip transient `7F xx 78` frames if followed by real payload, or emit ResponsePending
        val pendingMatches = NRC_RESPONSE_PENDING_REGEX.findAll(hex).toList()
        if (pendingMatches.isNotEmpty()) {
            val stripped = hex.replace(NRC_RESPONSE_PENDING_REGEX, "")
            if (expectedPrefix.isNotEmpty() && stripped.startsWith(expectedPrefix)) {
                hex = stripped
            } else {
                val sid = pendingMatches.first().groupValues[1]
                logDebug("Response Pending (7F $sid 78) for ${command.command}")
                return ObdResponse.ResponsePending(
                    pidCode = command.command,
                    serviceId = sid
                )
            }
        }

        // Check for other UDS Negative Response Codes
        val nrcMatch = NRC_GENERIC_REGEX.find(hex)
        if (nrcMatch != null) {
            val sid = nrcMatch.groupValues[1]
            val nrc = nrcMatch.groupValues[2]
            logWarn("Negative response 7F $sid $nrc for ${command.command}")
            return ObdResponse.Error(
                pidCode = command.command,
                reason = "ECU NRC 0x$nrc"
            )
        }

        // If concatenated multi-response exists (e.g. from multiple headers), locate expectedPrefix
        val prefixIndex = if (expectedPrefix.isNotEmpty()) hex.indexOf(expectedPrefix) else 0
        if (prefixIndex < 0 || !hex.startsWith(expectedPrefix)) {
            if (prefixIndex > 0) {
                hex = hex.substring(prefixIndex)
            } else {
                logWarn("Prefix mismatch for ${command.command}: expected '$expectedPrefix', got '${hex.take(4)}'")
                return ObdResponse.Error(
                    pidCode = command.command,
                    reason = "Unexpected response prefix"
                )
            }
        }

        val dataHex = hex.substring(expectedPrefix.length)
        val expectedHexChars = command.dataBytes * 2
        if (dataHex.length < expectedHexChars) {
            logWarn("Insufficient data for ${command.command}: expected $expectedHexChars hex chars, got ${dataHex.length}")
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
            logWarn("Hex parse error for ${command.command}: '$dataHex'")
            ObdResponse.Error(
                pidCode = command.command,
                reason = "Invalid hex data: '$dataHex'"
            )
        }
    }

    private fun parseAtResponse(cleaned: String, command: ObdCommand): ObdResponse {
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

    private fun cleanResponse(raw: String): String {
        return raw
            .replace("\r", " ")
            .replace("\n", " ")
            .replace(">", "")
            .trim()
    }

    private fun logDebug(msg: String) {
        try {
            Log.d(TAG, msg)
        } catch (_: RuntimeException) { }
    }

    private fun logWarn(msg: String) {
        try {
            Log.w(TAG, msg)
        } catch (_: RuntimeException) { }
    }
}

sealed interface ObdResponse {

    val pidCode: String

    data class Success(
        override val pidCode: String,
        val byteA: Int,
        val byteB: Int,
        val value: Double,
        val unit: String,
        val name: String
    ) : ObdResponse

    /** ECU acknowledged request but is busy computing response (`7F xx 78`). Do not trigger `NO DATA` backoff. */
    data class ResponsePending(
        override val pidCode: String,
        val serviceId: String
    ) : ObdResponse

    data class Error(
        override val pidCode: String,
        val reason: String
    ) : ObdResponse
}
