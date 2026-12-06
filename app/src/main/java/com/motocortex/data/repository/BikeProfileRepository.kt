package com.motocortex.data.repository

import android.util.Log
import com.motocortex.core.bluetooth.Elm327Service
import com.motocortex.data.local.dao.BikeProfileDao
import com.motocortex.data.local.entity.BikeProfileEntity
import kotlinx.coroutines.flow.Flow
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Repository managing bike profiles, ECU discovery, TPS calibration, and gear calibration data.
 */
@Singleton
class BikeProfileRepository @Inject constructor(
    private val bikeProfileDao: BikeProfileDao,
    private val elm327Service: Elm327Service
) {
    companion object {
        private const val TAG = "BikeProfileRepository"
    }

    fun getActiveProfile(): Flow<BikeProfileEntity?> = bikeProfileDao.getActive()

    fun getAllProfiles(): Flow<List<BikeProfileEntity>> = bikeProfileDao.getAll()

    suspend fun getActiveProfileOnce(): BikeProfileEntity? = bikeProfileDao.getActiveOnce()

    suspend fun getProfileById(profileId: String): BikeProfileEntity? =
        bikeProfileDao.getByIdOnce(profileId)

    suspend fun createProfile(
        name: String,
        tankCapacity: Double,
        gearCount: Int,
        displacementCc: Double = 225.9,
        kerbWeightKg: Double = 160.0,
        riderWeightKg: Double = 70.0,
        redlineRpm: Int = 8500,
        shiftRpm: Int = 6000,
        warmUpTempC: Double = 60.0,
        baselineMileageKmL: Double = 40.0,
        runDiscovery: Boolean = true
    ): String {
        val profileId = UUID.randomUUID().toString()
        val profile = BikeProfileEntity(
            profileId = profileId,
            bikeName = name,
            fuelTankCapacityL = tankCapacity,
            gearCount = gearCount,
            displacementCc = displacementCc,
            kerbWeightKg = kerbWeightKg,
            riderWeightKg = riderWeightKg,
            redlineRpm = redlineRpm,
            shiftRpm = shiftRpm,
            warmUpTempC = warmUpTempC,
            remainingFuelL = tankCapacity,
            baselineMileageKmL = baselineMileageKmL,
            isActive = false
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

    suspend fun setActiveProfile(profileId: String) {
        bikeProfileDao.deactivateAll()
        bikeProfileDao.activate(profileId)
        Log.d(TAG, "Active profile set to: $profileId")
    }

    /**
     * Updates gear calibration ratios for any profile by [profileId] (active or inactive).
     */
    suspend fun updateGearRatios(
        profileId: String,
        ratios: Map<Int, Pair<Double, Double>>
    ) {
        val json = JSONObject()
        ratios.forEach { (gear, range) ->
            json.put(gear.toString(), JSONArray().put(range.first).put(range.second))
        }

        val profile = bikeProfileDao.getByIdOnce(profileId) ?: return
        bikeProfileDao.update(profile.copy(gearRatiosJson = json.toString()))
        Log.i(TAG, "Gear ratios updated for $profileId: ${ratios.size} gears")
    }

    /**
     * Updates the voltage calibration offset for any profile by [profileId] (active or inactive).
     */
    suspend fun updateVoltageOffset(profileId: String, offset: Float) {
        val profile = bikeProfileDao.getByIdOnce(profileId) ?: return
        bikeProfileDao.update(profile.copy(voltageOffsetV = offset))
    }

    /**
     * Updates TPS idle/WOT raw SAE bounds on the specified profile and applies immediately if active.
     */
    suspend fun updateTpsBounds(profileId: String, idlePct: Double, wotPct: Double) {
        val profile = bikeProfileDao.getByIdOnce(profileId) ?: return
        val updated = profile.copy(tpsIdlePct = idlePct, tpsWotPct = wotPct)
        bikeProfileDao.update(updated)
        if (updated.isActive) {
            elm327Service.setTpsBounds(idlePct, wotPct)
        }
        Log.i(TAG, "TPS bounds updated for $profileId: idle=$idlePct%, wot=$wotPct%")
    }

    suspend fun updateProfileSpecs(profile: BikeProfileEntity) {
        bikeProfileDao.update(profile)
        if (profile.isActive) {
            elm327Service.setTpsBounds(profile.tpsIdlePct, profile.tpsWotPct)
        }
    }

    suspend fun incrementOdometer(profileId: String, deltaKm: Double) {
        if (deltaKm <= 0.0) return
        val profile = bikeProfileDao.getByIdOnce(profileId) ?: return
        bikeProfileDao.updateOdometer(profileId, profile.currentOdometerKm + deltaKm)
    }

    suspend fun discoverSupportedPids(): Set<String> {
        val supportedPids = mutableSetOf<String>()

        val queries = listOf(
            "0100" to 0x01,
            "0120" to 0x21,
            "0140" to 0x41
        )

        for ((query, startPid) in queries) {
            try {
                val response = elm327Service.sendCommand(query) ?: continue
                val bytes = parseResponseBytes(response)
                if (bytes.size < 4) continue

                for (byteIndex in 0..3) {
                    val byte = bytes[byteIndex]
                    for (bitIndex in 7 downTo 0) {
                        if (byte and (1 shl bitIndex) != 0) {
                            val pidNumber = startPid + (byteIndex * 8) + (7 - bitIndex)
                            supportedPids.add(String.format(Locale.US, "01%02X", pidNumber))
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

    private fun parseResponseBytes(response: String): List<Int> {
        val cleaned = response
            .replace("\r", "")
            .replace("\n", "")
            .replace(">", "")
            .trim()

        val tokens = cleaned.split(" ").filter {
            it.length == 2 && it.all { c -> c in "0123456789ABCDEFabcdef" }
        }

        return if (tokens.size > 2) {
            tokens.drop(2).map { it.toInt(16) }
        } else {
            emptyList()
        }
    }
}
