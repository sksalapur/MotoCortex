package com.motocortex.data.repository

import android.content.Context
import android.util.Log
import androidx.compose.runtime.Immutable
import com.motocortex.core.bluetooth.ConnectionState
import com.motocortex.core.bluetooth.Elm327Service
import com.motocortex.core.obd.IsoTpDtcParser
import com.motocortex.core.obd.IsoTpDtcParser.DtcMode
import com.motocortex.core.obd.IsoTpDtcParser.FreezeFrameSnapshot
import com.motocortex.data.local.dao.BikeProfileDao
import com.motocortex.data.local.dao.DtcDao
import com.motocortex.data.local.dao.DtcHistoryDao
import com.motocortex.data.local.entity.DtcEntity
import com.motocortex.data.local.entity.DtcHistoryEntity
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Repository for OBD-II diagnostic operations:
 * - Multi-frame ISO-TP DTC scanning across Modes 03 (Confirmed), 07 (Pending), 0A (Permanent)
 * - Mode 02 Freeze Frame snapshot capture
 * - Persistent fault history (`dtc_history`) tracking across clear events
 * - Expanded 185-code offline SAE J2012 DTC catalog search & lookup
 */
@Singleton
class DiagnosticRepository @Inject constructor(
    private val dtcDao: DtcDao,
    private val dtcHistoryDao: DtcHistoryDao,
    private val bikeProfileDao: BikeProfileDao,
    private val elm327Service: Elm327Service,
    @ApplicationContext private val context: Context
) {

    companion object {
        private const val TAG = "DiagnosticRepository"
        private const val CMD_CLEAR_DTCS = "04"
        private const val MIN_CATALOG_SIZE = 150
    }

    private val seedMutex = Mutex()
    @Volatile
    private var catalogVerified = false

    suspend fun ensureDtcDatabaseUpToDate() {
        if (catalogVerified) return
        seedMutex.withLock {
            if (catalogVerified) return
            try {
                if (dtcDao.getCount() < MIN_CATALOG_SIZE) {
                    val json = context.assets.open("dtc_codes.json")
                        .bufferedReader()
                        .use { it.readText() }
                    val arr = JSONArray(json)
                    val entities = ArrayList<DtcEntity>(arr.length())
                    for (i in 0 until arr.length()) {
                        val obj = arr.getJSONObject(i)
                        entities.add(
                            DtcEntity(
                                code = obj.getString("code"),
                                category = obj.getString("category"),
                                shortDescription = obj.getString("shortDescription"),
                                longDescription = obj.getString("longDescription"),
                                severity = obj.getString("severity"),
                                suggestedAction = obj.getString("suggestedAction")
                            )
                        )
                    }
                    dtcDao.insertAll(entities)
                    Log.i(TAG, "Synced expanded DTC catalog (${entities.size} codes)")
                }
                catalogVerified = true
            } catch (e: Exception) {
                Log.w(TAG, "Failed to sync expanded DTC catalog: ${e.message}")
            }
        }
    }

    fun lookupDtc(code: String): Flow<DtcEntity?> = dtcDao.getByCode(code)

    fun searchDtcs(query: String): Flow<List<DtcEntity>> = dtcDao.searchByDescription(query)

    fun getAllDtcs(): Flow<List<DtcEntity>> = dtcDao.getAll()

    fun getDtcHistory(): Flow<List<DtcHistoryItem>> = combine(
        dtcHistoryDao.getAll(),
        dtcDao.getAll()
    ) { historyList, catalog ->
        val byCode = catalog.associateBy { it.code }
        historyList.map { entry ->
            val meta = byCode[entry.code]
            DtcHistoryItem(
                id = entry.id,
                code = entry.code,
                mode = entry.mode,
                status = entry.status,
                detectedAtMs = entry.detectedAtMs,
                clearedAtMs = entry.clearedAtMs,
                category = meta?.category ?: categoryFromCode(entry.code),
                shortDescription = meta?.shortDescription ?: "Unknown manufacturer fault code",
                longDescription = meta?.longDescription ?: "Not listed in local SAE J2012 reference database.",
                severity = meta?.severity ?: "Info",
                suggestedAction = meta?.suggestedAction ?: "Consult a certified motorcycle technician with an OEM diagnostic tool.",
                freezeFrame = FreezeFrameSnapshot.fromJson(entry.freezeFrameJson)
            )
        }
    }

    /**
     * Scans Confirmed (`03`), Pending (`07`), and Permanent (`0A`) DTCs from the ECU,
     * optionally queries Mode `02` Freeze Frame telemetry if codes are present,
     * enriches each code from `dtc_codes`, and records newly active faults in `dtc_history`.
     */
    suspend fun readActiveDtcs(): List<ActiveDtc> {
        ensureDtcDatabaseUpToDate()

        if (elm327Service.connectionState.value !is ConnectionState.Live) {
            Log.w(TAG, "Cannot read DTCs — not connected")
            return emptyList()
        }

        val discoveredPairs = mutableListOf<Pair<DtcMode, String>>()
        for (mode in listOf(DtcMode.CONFIRMED, DtcMode.PENDING, DtcMode.PERMANENT)) {
            val response = elm327Service.sendCommand(mode.command)
            val codes = IsoTpDtcParser.parseDtcResponse(response, mode)
            codes.forEach { code -> discoveredPairs.add(mode to code) }
        }

        if (discoveredPairs.isEmpty()) {
            Log.i(TAG, "No Confirmed/Pending/Permanent DTCs detected on ECU")
            return emptyList()
        }

        // Query Mode 02 Freeze Frame only when fault codes exist to minimize bus overhead
        val freezeFrame = readFreezeFrameSnapshot()
        val freezeFrameJson = freezeFrame?.takeIf { it.hasAnyData }?.toJson()

        val activeProfileId = bikeProfileDao.getActiveOnce()?.profileId ?: "default"
        val existingActive = dtcHistoryDao.getActiveOnce()
            .map { "${it.code}:${it.mode}" }
            .toSet()

        val nowMs = System.currentTimeMillis()
        val historyInserts = mutableListOf<DtcHistoryEntity>()
        val results = mutableListOf<ActiveDtc>()

        for ((mode, code) in discoveredPairs) {
            val entity = dtcDao.getByCodeOnce(code)
            val isRelevantFreeze = freezeFrame != null &&
                (freezeFrame.triggerDtc == null || freezeFrame.triggerDtc == code)

            results.add(
                ActiveDtc(
                    code = code,
                    description = entity?.shortDescription ?: "Unknown manufacturer fault code",
                    severity = entity?.severity ?: "Info",
                    suggestedAction = entity?.suggestedAction ?: "Consult a certified mechanic for inspection.",
                    isKnown = entity != null,
                    mode = mode.label,
                    category = entity?.category ?: categoryFromCode(code),
                    longDescription = entity?.longDescription
                        ?: "No local narrative description available for $code.",
                    freezeFrame = if (isRelevantFreeze) freezeFrame else null
                )
            )

            if ("$code:${mode.label}" !in existingActive) {
                historyInserts.add(
                    DtcHistoryEntity(
                        bikeProfileId = activeProfileId,
                        code = code,
                        mode = mode.label,
                        detectedAtMs = nowMs,
                        clearedAtMs = null,
                        freezeFrameJson = if (isRelevantFreeze) freezeFrameJson else null,
                        status = "ACTIVE"
                    )
                )
            }
        }

        if (historyInserts.isNotEmpty()) {
            dtcHistoryDao.insertAll(historyInserts)
        }

        Log.i(TAG, "Read ${results.size} DTCs (Confirmed/Pending/Permanent) from ECU")
        return results
    }

    private suspend fun readFreezeFrameSnapshot(): FreezeFrameSnapshot? {
        return try {
            val rawMap = linkedMapOf<String, String?>(
                "02" to elm327Service.sendCommand("020200"),
                "05" to elm327Service.sendCommand("020500"),
                "0C" to elm327Service.sendCommand("020C00"),
                "0D" to elm327Service.sendCommand("020D00"),
                "04" to elm327Service.sendCommand("020400"),
                "11" to elm327Service.sendCommand("021100")
            )
            IsoTpDtcParser.decodeFreezeFrame(rawMap).takeIf { it.hasAnyData }
        } catch (e: Exception) {
            Log.w(TAG, "Mode 02 freeze frame read failed: ${e.message}")
            null
        }
    }

    /**
     * Clears stored DTCs and freeze frame data via OBD-II Mode 04 and updates `dtc_history`.
     */
    suspend fun clearDtcs(): Boolean {
        if (elm327Service.connectionState.value !is ConnectionState.Live) {
            Log.w(TAG, "Cannot clear DTCs — not connected")
            return false
        }

        val response = elm327Service.sendCommand(CMD_CLEAR_DTCS)
        val success = response != null && response.uppercase().contains("44")
        if (success) {
            val nowMs = System.currentTimeMillis()
            val profileId = bikeProfileDao.getActiveOnce()?.profileId
            if (profileId != null) {
                dtcHistoryDao.markClearedForProfile(profileId, nowMs)
            } else {
                dtcHistoryDao.markAllCleared(nowMs)
            }
            Log.i(TAG, "DTCs cleared successfully & history marked cleared")
        } else {
            Log.w(TAG, "DTC clear may have failed — response: $response")
        }
        return success
    }

    private fun categoryFromCode(code: String): String = when (code.firstOrNull()) {
        'P' -> "Powertrain"
        'C' -> "Chassis"
        'B' -> "Body"
        'U' -> "Network"
        else -> "Powertrain"
    }
}

@Immutable
data class ActiveDtc(
    val code: String,
    val description: String,
    val severity: String,
    val suggestedAction: String,
    val isKnown: Boolean,
    val mode: String = "CONFIRMED",
    val category: String = "Powertrain",
    val longDescription: String = description,
    val freezeFrame: FreezeFrameSnapshot? = null
)

@Immutable
data class DtcHistoryItem(
    val id: Long,
    val code: String,
    val mode: String,
    val status: String,
    val detectedAtMs: Long,
    val clearedAtMs: Long?,
    val category: String,
    val shortDescription: String,
    val longDescription: String,
    val severity: String,
    val suggestedAction: String,
    val freezeFrame: FreezeFrameSnapshot?
)
