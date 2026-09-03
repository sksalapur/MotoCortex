package com.motocortex.data.repository

import android.util.Log
import com.motocortex.core.bluetooth.ConnectionState
import com.motocortex.core.bluetooth.Elm327Service
import com.motocortex.data.local.dao.DtcDao
import com.motocortex.data.local.entity.DtcEntity
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Repository for OBD-II diagnostic operations — DTC lookup, scanning,
 * and clearing.
 *
 * Combines the local [DtcDao] code database with live ECU communication
 * via [Elm327Service] for active code retrieval and clearing.
 */
@Singleton
class DiagnosticRepository @Inject constructor(
    private val dtcDao: DtcDao,
    private val elm327Service: Elm327Service
) {

    companion object {
        private const val TAG = "DiagnosticRepository"

        /** OBD-II Mode 03: Show stored DTCs. */
        private const val CMD_READ_DTCS = "03"

        /** OBD-II Mode 04: Clear DTCs and freeze frame data. */
        private const val CMD_CLEAR_DTCS = "04"
    }

    // ── Local DTC Database Queries ──────────────────────────────────

    /**
     * Looks up a single DTC by its exact code (e.g. "P0133").
     * Returns a Flow that emits null if the code is not in the database.
     */
    fun lookupDtc(code: String): Flow<DtcEntity?> = dtcDao.getByCode(code)

    /**
     * Searches DTCs by description text or code substring.
     * Returns a Flow of matching results, ordered by code.
     */
    fun searchDtcs(query: String): Flow<List<DtcEntity>> = dtcDao.searchByDescription(query)

    /**
     * Returns all DTC codes in the database.
     */
    fun getAllDtcs(): Flow<List<DtcEntity>> = dtcDao.getAll()

    // ── Live ECU DTC Operations ─────────────────────────────────────

    /**
     * Reads active DTCs from the ECU via OBD-II Mode 03.
     *
     * The response format is: "43 XX XX YY YY ZZ ZZ" where each pair
     * of bytes encodes one DTC. The first nibble of each pair indicates
     * the code type (P, C, B, U), and the remaining 3 nibbles are the
     * numeric portion.
     *
     * Returns a list of [ActiveDtc] objects with the parsed code and
     * its database description (if available).
     *
     * @return List of active DTCs, or empty list if none or not connected.
     */
    suspend fun readActiveDtcs(): List<ActiveDtc> {
        if (elm327Service.connectionState.value !is ConnectionState.Live) {
            Log.w(TAG, "Cannot read DTCs — not connected")
            return emptyList()
        }

        val response = elm327Service.sendCommand(CMD_READ_DTCS) ?: return emptyList()
        val cleaned = response.replace(" ", "").uppercase()

        // Check for "43" response prefix (Mode 03 response)
        if (!cleaned.startsWith("43")) {
            // No DTCs or error response
            if (cleaned.contains("NODATA") || cleaned.contains("NO DATA")) {
                return emptyList()
            }
            Log.w(TAG, "Unexpected Mode 03 response: $cleaned")
            return emptyList()
        }

        // Extract DTC bytes after the "43" prefix
        val dtcData = cleaned.substring(2)
        val activeDtcs = mutableListOf<ActiveDtc>()

        // Each DTC is 4 hex characters (2 bytes)
        var i = 0
        while (i + 3 < dtcData.length) {
            val dtcHex = dtcData.substring(i, i + 4)

            // Skip "0000" — padding bytes indicating no more DTCs
            if (dtcHex == "0000") {
                i += 4
                continue
            }

            val code = decodeDtcCode(dtcHex)
            if (code != null) {
                val entity = dtcDao.getByCodeOnce(code)
                activeDtcs.add(
                    ActiveDtc(
                        code = code,
                        description = entity?.shortDescription ?: "Unknown code",
                        severity = entity?.severity ?: "Info",
                        suggestedAction = entity?.suggestedAction ?: "Consult a mechanic for diagnosis.",
                        isKnown = entity != null
                    )
                )
            }

            i += 4
        }

        Log.i(TAG, "Read ${activeDtcs.size} active DTCs from ECU")
        return activeDtcs
    }

    /**
     * Clears all stored DTCs and freeze frame data from the ECU.
     *
     * **This is a destructive operation** — it clears the MIL (check engine light)
     * and resets emission monitor readiness flags. Should only be called after
     * explicit user confirmation (hold-to-clear in the UI).
     *
     * @return true if the clear command was acknowledged, false otherwise.
     */
    suspend fun clearDtcs(): Boolean {
        if (elm327Service.connectionState.value !is ConnectionState.Live) {
            Log.w(TAG, "Cannot clear DTCs — not connected")
            return false
        }

        val response = elm327Service.sendCommand(CMD_CLEAR_DTCS)
        val success = response != null && response.uppercase().contains("44")
        if (success) {
            Log.i(TAG, "DTCs cleared successfully")
        } else {
            Log.w(TAG, "DTC clear may have failed — response: $response")
        }
        return success
    }

    // ── DTC Code Decoding ───────────────────────────────────────────

    /**
     * Decodes a 4-character hex string into a standard DTC code.
     *
     * Format: The first 2 bits determine the category prefix:
     * - 00 = P (Powertrain), 01 = C (Chassis), 10 = B (Body), 11 = U (Network)
     *
     * Example: "0133" → P0133, "4133" → C0133
     */
    private fun decodeDtcCode(hex: String): String? {
        if (hex.length != 4) return null

        return try {
            val firstChar = hex[0].digitToInt(16)
            val prefix = when (firstChar shr 2) {
                0 -> "P"
                1 -> "C"
                2 -> "B"
                3 -> "U"
                else -> return null
            }
            val digit1 = firstChar and 0x03
            val remaining = hex.substring(1, 4)
            "$prefix$digit1$remaining"
        } catch (e: Exception) {
            Log.w(TAG, "Failed to decode DTC hex: $hex", e)
            null
        }
    }
}

/**
 * Represents an active DTC read from the ECU, enriched with database info.
 *
 * @property code The standard DTC code (e.g. "P0133").
 * @property description Short description from the database, or "Unknown code".
 * @property severity Severity level: "Critical", "Warning", or "Info".
 * @property suggestedAction Rider-friendly fix suggestion.
 * @property isKnown Whether this code was found in our local DTC database.
 */
data class ActiveDtc(
    val code: String,
    val description: String,
    val severity: String,
    val suggestedAction: String,
    val isKnown: Boolean
)
