package com.motocortex.core.model

/**
 * Holds the latest decoded values for ALL OBD-II PIDs, plus a per-field
 * last-updated timestamp for staleness detection.
 *
 * All values are nullable — `null` means "not yet received" or "PID unsupported".
 * The UI layer uses [lastUpdatedMs] timestamps to show "stale" badges when data
 * hasn't refreshed within an expected window.
 *
 * This is exposed as `StateFlow<TelemetryState>` from `Elm327Service`.
 */
data class TelemetryState(
    // ── HUD Group ───────────────────────────────────────────────────
    val rpm: Double? = null,
    val rpmUpdatedMs: Long = 0L,

    val speedKmh: Double? = null,
    val speedUpdatedMs: Long = 0L,

    val coolantTempC: Double? = null,
    val coolantTempUpdatedMs: Long = 0L,

    val throttlePct: Double? = null,
    val throttleUpdatedMs: Long = 0L,

    // ── Health Group ────────────────────────────────────────────────
    val engineLoadPct: Double? = null,
    val engineLoadUpdatedMs: Long = 0L,

    val intakeAirTempC: Double? = null,
    val intakeAirTempUpdatedMs: Long = 0L,

    val stftPct: Double? = null,
    val stftUpdatedMs: Long = 0L,

    val ltftPct: Double? = null,
    val ltftUpdatedMs: Long = 0L,

    // ── Slow Group ──────────────────────────────────────────────────
    val mapKpa: Double? = null,
    val mapUpdatedMs: Long = 0L,

    val mafGps: Double? = null,
    val mafUpdatedMs: Long = 0L,

    val timingAdvanceDeg: Double? = null,
    val timingAdvanceUpdatedMs: Long = 0L,

    val batteryVoltage: Double? = null,
    val batteryVoltageUpdatedMs: Long = 0L,

    // ── Additional ──────────────────────────────────────────────────
    val o2Voltage: Double? = null,
    val o2VoltageUpdatedMs: Long = 0L,

    val fuelSystemStatus: Double? = null,
    val fuelSystemStatusUpdatedMs: Long = 0L,

    // ── Meta ────────────────────────────────────────────────────────
    /** Global timestamp of the most recent successful PID decode. */
    val lastUpdatedMs: Long = 0L
) {
    companion object {
        /** PID command code → field name mapping, used by the polling loop. */
        val PID_FIELD_MAP = mapOf(
            "010C" to "rpm",
            "010D" to "speedKmh",
            "0105" to "coolantTempC",
            "0111" to "throttlePct",
            "0104" to "engineLoadPct",
            "010F" to "intakeAirTempC",
            "0106" to "stftPct",
            "0107" to "ltftPct",
            "010B" to "mapKpa",
            "0110" to "mafGps",
            "010E" to "timingAdvanceDeg",
            "ATRV" to "batteryVoltage",
            "0114" to "o2Voltage",
            "0103" to "fuelSystemStatus"
        )
    }
}
