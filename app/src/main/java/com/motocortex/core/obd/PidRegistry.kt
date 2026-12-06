package com.motocortex.core.obd

/**
 * Singleton registry of all 14 confirmed OBD-II PIDs supported by
 * MotoCortex, with their decode formulas from the SAE J1979 standard.
 *
 * Primary test platform: TVS Ronin 225 (ISO 15765-4 CAN, 11-bit, 500 kbaud).
 *
 * ## PID Groups (for priority polling)
 * - **HUD**: RPM, Speed, Coolant Temp, Throttle — polled every cycle (~3 Hz)
 * - **Health**: Engine Load, IAT, STFT, LTFT — polled every 3rd cycle (~1 Hz)
 * - **Slow**: MAP, MAF, Timing Advance, Adapter Voltage — polled every 10th cycle (~0.3 Hz)
 */
object PidRegistry {

    // ── HUD Group — polled every cycle ──────────────────────────────

    val RPM = ObdCommand(
        command = "010C",
        name = "Engine RPM",
        unit = "RPM",
        dataBytes = 2,
        decoder = { a, b -> ((a * 256) + b) / 4.0 },
        minValue = 0.0,
        maxValue = 16383.0
    )

    val SPEED = ObdCommand(
        command = "010D",
        name = "Vehicle Speed",
        unit = "km/h",
        dataBytes = 1,
        decoder = { a, _ -> a.toDouble() },
        minValue = 0.0,
        maxValue = 255.0
    )

    val COOLANT_TEMP = ObdCommand(
        command = "0105",
        name = "Coolant Temp",
        unit = "°C",
        dataBytes = 1,
        decoder = { a, _ -> (a - 40).toDouble() },
        minValue = -40.0,
        maxValue = 215.0
    )

    val THROTTLE = ObdCommand(
        command = "0111",
        name = "Throttle Position",
        unit = "%",
        dataBytes = 1,
        decoder = { a, _ -> (a * 100) / 255.0 },
        minValue = 0.0,
        maxValue = 100.0
    )

    // ── Health Group — polled every 3rd cycle ───────────────────────

    val ENGINE_LOAD = ObdCommand(
        command = "0104",
        name = "Engine Load",
        unit = "%",
        dataBytes = 1,
        decoder = { a, _ -> (a * 100) / 255.0 },
        minValue = 0.0,
        maxValue = 100.0
    )

    val INTAKE_AIR_TEMP = ObdCommand(
        command = "010F",
        name = "Intake Air Temp",
        unit = "°C",
        dataBytes = 1,
        decoder = { a, _ -> (a - 40).toDouble() },
        minValue = -40.0,
        maxValue = 215.0
    )

    val STFT_BANK1 = ObdCommand(
        command = "0106",
        name = "STFT Bank 1",
        unit = "%",
        dataBytes = 1,
        decoder = { a, _ -> (a - 128) * 100.0 / 128.0 },
        minValue = -100.0,
        maxValue = 99.2
    )

    val LTFT_BANK1 = ObdCommand(
        command = "0107",
        name = "LTFT Bank 1",
        unit = "%",
        dataBytes = 1,
        decoder = { a, _ -> (a - 128) * 100.0 / 128.0 },
        minValue = -100.0,
        maxValue = 99.2
    )

    // ── Slow Group — polled every 10th cycle ────────────────────────

    val MAP = ObdCommand(
        command = "010B",
        name = "MAP",
        unit = "kPa",
        dataBytes = 1,
        decoder = { a, _ -> a.toDouble() },
        minValue = 0.0,
        maxValue = 255.0
    )

    val MAF = ObdCommand(
        command = "0110",
        name = "MAF",
        unit = "g/s",
        dataBytes = 2,
        decoder = { a, b -> ((a * 256) + b) / 100.0 },
        minValue = 0.0,
        maxValue = 655.35
    )

    val TIMING_ADVANCE = ObdCommand(
        command = "010E",
        name = "Timing Advance",
        unit = "°",
        dataBytes = 1,
        decoder = { a, _ -> (a / 2.0) - 64.0 },
        minValue = -64.0,
        maxValue = 63.5
    )

    val ADAPTER_VOLTAGE = ObdCommand(
        command = "ATRV",
        name = "Battery Voltage",
        unit = "V",
        dataBytes = 0, // Special — parse float from string
        decoder = { _, _ -> 0.0 }, // Not used — voltage uses string parsing
        minValue = 0.0,
        maxValue = 20.0,
        isAtCommand = true
    )

    val CONTROL_MODULE_VOLTAGE = ObdCommand(
        command = "0142",
        name = "ECU Voltage",
        unit = "V",
        dataBytes = 2,
        decoder = { a, b -> ((a * 256) + b) / 1000.0 },
        minValue = 0.0,
        maxValue = 20.0
    )

    // ── Additional PIDs (not in a polling group by default) ─────────

    val O2_VOLTAGE = ObdCommand(
        command = "0114",
        name = "O₂ Sensor Voltage",
        unit = "V",
        dataBytes = 1,
        decoder = { a, _ -> a / 200.0 },
        minValue = 0.0,
        maxValue = 1.275
    )

    val FUEL_SYSTEM_STATUS = ObdCommand(
        command = "0103",
        name = "Fuel System Status",
        unit = "",
        dataBytes = 2,
        decoder = { a, _ -> a.toDouble() }, // Bitmask — interpret via FuelSystemStatus enum
        minValue = 0.0,
        maxValue = 255.0
    )

    // ── Grouped lists for the priority polling scheduler ────────────

    /** PIDs polled every cycle (~3 Hz) — critical for riding HUD. */
    val hudGroup: List<ObdCommand> = listOf(RPM, SPEED, COOLANT_TEMP, THROTTLE)

    /** PIDs polled every 3rd cycle (~1 Hz) — engine health metrics. */
    val healthGroup: List<ObdCommand> = listOf(ENGINE_LOAD, INTAKE_AIR_TEMP, STFT_BANK1, LTFT_BANK1)

    /** PIDs polled every 10th cycle (~0.3 Hz) — low-priority diagnostics. */
    val slowGroup: List<ObdCommand> = listOf(MAP, MAF, TIMING_ADVANCE, ADAPTER_VOLTAGE, CONTROL_MODULE_VOLTAGE)

    /** All 15 PIDs in a flat list. */
    val allPids: List<ObdCommand> = hudGroup + healthGroup + slowGroup + listOf(O2_VOLTAGE, FUEL_SYSTEM_STATUS)

    /** Lookup by command string. */
    private val byCommand: Map<String, ObdCommand> = allPids.associateBy { it.command }

    /** Find an [ObdCommand] by its command string (e.g. "010C"). */
    fun findByCommand(command: String): ObdCommand? = byCommand[command]
}
