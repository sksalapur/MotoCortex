package com.motocortex.data.repository

import android.util.Log
import com.motocortex.core.bluetooth.Elm327Service
import com.motocortex.data.local.dao.BikeProfileDao
import com.motocortex.data.local.entity.BikeProfileEntity
import kotlinx.coroutines.flow.Flow
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Repository managing bike profiles, ECU discovery, and gear calibration data.
 *
 * Acts as the single source of truth for multi-bike profile management.
 * Coordinates between [BikeProfileDao] for persistence and [Elm327Service]
 * for ECU PID discovery.
 */
@Singleton
class BikeProfileRepository @Inject constructor(
    private val bikeProfileDao: BikeProfileDao,
    private val elm327Service: Elm327Service
) {
    companion object {
        private const val TAG = "BikeProfileRepository"
    }

    // ── Reads ───────────────────────────────────────────────────────

    /** Observable active profile. */
    fun getActiveProfile(): Flow<BikeProfileEntity?> = bikeProfileDao.getActive()

    /** Observable list of all profiles. */
    fun getAllProfiles(): Flow<List<BikeProfileEntity>> = bikeProfileDao.getAll()

    /** One-shot read of the active profile. */
    suspend fun getActiveProfileOnce(): BikeProfileEntity? = bikeProfileDao.getActiveOnce()

    // ── Profile CRUD ────────────────────────────────────────────────

    /**
     * Creates a new bike profile and sets it as active.
     *
     * @param name Bike name (e.g. "TVS Ronin 225")
     * @param tankCapacity Fuel tank capacity in liters.
     * @param gearCount Number of gears (e.g. 5).
     * @param runDiscovery If true, runs ECU PID discovery after creation.
     * @return The created profile ID.
     */
    suspend fun createProfile(
        name: String,
        tankCapacity: Double,
        gearCount: Int,
        runDiscovery: Boolean = true
    ): String {
        val profileId = UUID.randomUUID().toString()
        val profile = BikeProfileEntity(
            profileId = profileId,
            bikeName = name,
            fuelTankCapacityL = tankCapacity,
            gearCount = gearCount,
            isActive = false // Will be activated below
        )

        bikeProfileDao.insert(profile)
        setActiveProfile(profileId)

        if (runDiscovery) {
            val supportedPids = discoverSupportedPids()
            val pidsJson = JSONArray(supportedPids.toList()).toString()
            val updated = profile.copy(
                supportedPidsJson = pidsJson,
                isActive = true
            )
            bikeProfileDao.update(updated)
            Log.i(TAG, "Profile created: $name, ${supportedPids.size} PIDs discovered")
        }

        return profileId
    }

    /**
     * Sets the given profile as active, deactivating all others.
     */
    suspend fun setActiveProfile(profileId: String) {
        bikeProfileDao.deactivateAll()
        bikeProfileDao.activate(profileId)
        Log.d(TAG, "Active profile set to: $profileId")
    }

    /**
     * Updates gear calibration ratios for a profile.
     *
     * @param profileId The profile to update.
     * @param ratios Map of gear number to (minRatio, maxRatio) range.
     */
    suspend fun updateGearRatios(
        profileId: String,
        ratios: Map<Int, Pair<Double, Double>>
    ) {
        val json = JSONObject()
        ratios.forEach { (gear, range) ->
            json.put(gear.toString(), JSONArray().put(range.first).put(range.second))
        }

        val profile = bikeProfileDao.getActiveOnce() ?: return
        if (profile.profileId == profileId) {
            bikeProfileDao.update(profile.copy(gearRatiosJson = json.toString()))
            Log.i(TAG, "Gear ratios updated for $profileId: ${ratios.size} gears")
        }
    }

    /**
     * Updates the voltage calibration offset for a profile.
     */
    suspend fun updateVoltageOffset(profileId: String, offset: Float) {
        val profile = bikeProfileDao.getActiveOnce() ?: return
        if (profile.profileId == profileId) {
            bikeProfileDao.update(profile.copy(voltageOffsetV = offset))
        }
    }

    // ── ECU Discovery ───────────────────────────────────────────────

    /**
     * Discovers supported PIDs by sending Mode 01 PID support queries:
     * 0100, 0120, 0140 — each returns a 4-byte bitmask.
     *
     * Bit 0 (MSB) of 0100 response = PID 01 supported, bit 1 = PID 02, etc.
     * Builds a Set<String> of supported PID codes (e.g. "0103", "0104", "0105").
     *
     * @return Set of supported PID codes in "01XX" format.
     */
    suspend fun discoverSupportedPids(): Set<String> {
        val supportedPids = mutableSetOf<String>()

        val queries = listOf(
            "0100" to 0x01,  // PIDs 01–20
            "0120" to 0x21,  // PIDs 21–40
            "0140" to 0x41   // PIDs 41–60
        )

        for ((query, startPid) in queries) {
            try {
                val response = elm327Service.sendCommand(query) ?: continue

                // Parse the hex response — expected format: "41 00 BE 1F A8 13" (or similar)
                val bytes = parseResponseBytes(response, query)
                if (bytes.size < 4) continue

                // Each byte's bits map to PIDs
                for (byteIndex in 0..3) {
                    val byte = bytes[byteIndex]
                    for (bitIndex in 7 downTo 0) {
                        if (byte and (1 shl bitIndex) != 0) {
                            val pidNumber = startPid + (byteIndex * 8) + (7 - bitIndex)
                            supportedPids.add(String.format("01%02X", pidNumber))
                        }
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "PID discovery query $query failed: ${e.message}")
            }
        }

        Log.i(TAG, "ECU discovery: ${supportedPids.size} PIDs supported")
        return supportedPids
    }

    /**
     * Parses hex bytes from an ELM327 response.
     * E.g. "41 00 BE 1F A8 13" → [0xBE, 0x1F, 0xA8, 0x13]
     * Strips the mode+PID prefix (first 2 bytes).
     */
    private fun parseResponseBytes(response: String, query: String): List<Int> {
        val cleaned = response
            .replace("\r", "")
            .replace("\n", "")
            .replace(">", "")
            .trim()

        // Split by spaces and filter valid hex tokens
        val tokens = cleaned.split(" ").filter { it.length == 2 && it.all { c -> c in "0123456789ABCDEFabcdef" } }

        // Skip mode+PID header (first 2 tokens: e.g. "41 00")
        return if (tokens.size > 2) {
            tokens.drop(2).map { it.toInt(16) }
        } else {
            emptyList()
        }
    }
}
