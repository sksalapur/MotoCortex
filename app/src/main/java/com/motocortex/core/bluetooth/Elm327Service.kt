package com.motocortex.core.bluetooth

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import android.util.Log
import com.motocortex.BuildConfig
import com.motocortex.core.model.TelemetryState
import com.motocortex.core.obd.ObdCommand
import com.motocortex.core.obd.ObdResponse
import com.motocortex.core.obd.PidRegistry
import com.motocortex.core.obd.ResponseParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Manages the Bluetooth Classic RFCOMM connection to an ELM327 OBD-II adapter
 * and runs a priority-based polling loop that decodes PID responses.
 *
 * ## Design constraints
 * - **Serial command discipline**: ELM327 is single-threaded — a [Mutex] guards
 *   all socket writes so only one command is in-flight at any time.
 * - **Coroutine-based I/O**: All socket reads/writes run on [Dispatchers.IO].
 * - **Exposes reactive streams**: [connectionState] as [StateFlow] for the UI,
 *   [telemetryState] as [StateFlow] for live decoded data.
 *
 * ## Initialization sequence (sent once after socket connects)
 * ```
 * ATZ       → Reset adapter (wait 1s for "ELM327 v..." banner)
 * ATE0      → Echo off
 * ATL0      → Linefeeds off
 * ATH0      → Headers off (cleaner parsing)
 * ATSP6     → Force ISO 15765-4 CAN (11-bit, 500k)
 *             Fallback: ATSP0 (auto-detect) if ATSP6 fails
 * ```
 *
 * ## Priority polling loop
 * ```
 * HUD Group (~3 Hz, every cycle):       010C, 010D, 0105, 0111
 * Health Group (~1 Hz, every 3rd):      0104, 010F, 0106, 0107
 * Slow Group (~0.3 Hz, every 10th):     010B, 0110, 010E, ATRV
 * ```
 */
@Singleton
class Elm327Service @Inject constructor() {

    companion object {
        private const val TAG = "Elm327Service"

        /** Standard SPP UUID for Bluetooth Classic RFCOMM. */
        private val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")

        /** Maximum time to wait for a single ELM327 response. */
        private const val READ_TIMEOUT_MS = 1500L

        /** Delay after ATZ reset to let the adapter boot. */
        private const val ATZ_DELAY_MS = 1000L

        /** Maximum reconnection attempts before giving up. */
        private const val MAX_RECONNECT_ATTEMPTS = 5

        /** ELM327 prompt character — signals end of response. */
        private const val ELM_PROMPT = '>'

        /** Health group polls every Nth HUD cycle. */
        private const val HEALTH_POLL_INTERVAL = 3

        /** Slow group polls every Nth HUD cycle. */
        private const val SLOW_POLL_INTERVAL = 10

        /** Cycles to skip a PID after it returns NO DATA. */
        private const val NO_DATA_BACKOFF_CYCLES = 30
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // ── Reactive streams ────────────────────────────────────────────────

    private val _connectionState = MutableStateFlow<ConnectionState>(ConnectionState.Disconnected)
    /** Observable connection lifecycle state. */
    val connectionState: StateFlow<ConnectionState> = _connectionState.asStateFlow()

    private val _pidValues = MutableSharedFlow<Map<String, Any>>(replay = 1)
    /** Latest decoded PID values as a String→Any map (e.g. "RPM" to 1383.0). */
    val pidValues: SharedFlow<Map<String, Any>> = _pidValues.asSharedFlow()

    private val _telemetryState = MutableStateFlow(TelemetryState())
    /** Structured telemetry state with per-field timestamps. */
    val telemetryState: StateFlow<TelemetryState> = _telemetryState.asStateFlow()

    // ── Internal state ──────────────────────────────────────────────────

    private val commandMutex = Mutex()
    private var socket: BluetoothSocket? = null
    private var inputStream: InputStream? = null
    private var outputStream: OutputStream? = null
    private var connectedDevice: BluetoothDevice? = null
    private var connectionJob: Job? = null
    private var pollingJob: Job? = null
    private var demoJob: Job? = null

    /** Last successfully decoded PID values — retained during reconnection. */
    private val lastKnownValues = mutableMapOf<String, Any>()

    /**
     * Adaptive backoff map: PID command → remaining cycles to skip.
     * When a PID returns "NO DATA", it's skipped for [NO_DATA_BACKOFF_CYCLES].
     */
    private val pidBackoff = mutableMapOf<String, Int>()

    /**
     * Set of supported PID codes from the active bike profile.
     * Empty set means "poll everything" (graceful degradation when no profile exists).
     * AT commands (e.g. ATRV) are always allowed.
     */
    @Volatile
    private var supportedPids: Set<String> = emptySet()

    @Volatile
    private var tpsIdlePct: Double = 12.0

    @Volatile
    private var tpsWotPct: Double = 88.0

    @Volatile
    private var highSpeedMode: Boolean = false

    fun setHighSpeedPolling(enabled: Boolean) {
        highSpeedMode = enabled
    }

    /**
     * Updates the raw TPS bounds normalized into `0.0..100.0%` calibrated throttle.
     */
    fun setTpsBounds(idlePct: Double, wotPct: Double) {
        if (wotPct > idlePct + 1.0 && idlePct in 0.0..95.0 && wotPct in 5.0..100.0) {
            tpsIdlePct = idlePct
            tpsWotPct = wotPct
        } else {
            tpsIdlePct = 12.0
            tpsWotPct = 88.0
        }
    }

    /**
     * Updates the set of supported PIDs from the active bike profile.
     * Called by DerivedMetricsEngine or profile repository when the active profile changes.
     * An empty set means "poll all PIDs" (no filtering).
     */
    fun setSupportedPids(pids: Set<String>) {
        supportedPids = pids
        Log.d(TAG, "Supported PIDs updated: ${pids.size} PIDs ${if (pids.isEmpty()) "(polling all)" else ""}")
    }

    // ── Public API ──────────────────────────────────────────────────────

    /**
     * Initiates a Bluetooth connection to the given ELM327 adapter.
     *
     * Transitions through: Disconnected → Connecting → Initializing → Live
     * Then starts the priority polling loop.
     *
     * If already connected, disconnects first.
     */
    @SuppressLint("MissingPermission")
    fun connect(device: BluetoothDevice) {
        demoJob?.cancel()
        demoJob = null
        connectionJob?.cancel()
        pollingJob?.cancel()
        connectionJob = serviceScope.launch {
            try {
                // Clean up any existing connection
                closeSocket()

                connectedDevice = device
                val deviceName = device.name ?: "Unknown Device"
                _connectionState.value = ConnectionState.Connecting(deviceName)
                Log.d(TAG, "Connecting to $deviceName (${device.address})")

                // Create and connect the RFCOMM socket
                val rfcommSocket = try {
                    val s = device.createRfcommSocketToServiceRecord(SPP_UUID)
                    withContext(Dispatchers.IO) { s.connect() }
                    Log.d(TAG, "Connected via standard SPP UUID")
                    s
                } catch (e: IOException) {
                    // Fallback: reflection-based createRfcommSocket(channel=1)
                    // Many cheap ELM327 clones don't properly advertise the SPP UUID
                    Log.w(TAG, "Standard connect failed, trying fallback: ${e.message}")
                    val fallback = device.javaClass
                        .getMethod("createRfcommSocket", Int::class.java)
                        .invoke(device, 1) as android.bluetooth.BluetoothSocket
                    withContext(Dispatchers.IO) { fallback.connect() }
                    Log.d(TAG, "Connected via fallback (channel 1)")
                    fallback
                }

                socket = rfcommSocket
                inputStream = rfcommSocket.inputStream
                outputStream = rfcommSocket.outputStream
                Log.d(TAG, "RFCOMM socket connected")

                // Run AT initialization sequence
                val elmVersion = initializeElm327()

                _connectionState.value = ConnectionState.Live(
                    protocol = "ISO 15765-4 CAN",
                    elmVersion = elmVersion
                )
                Log.i(TAG, "ELM327 initialized: $elmVersion")

                // Start the priority polling loop
                startPollingLoop()

            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                Log.e(TAG, "Connection failed: ${e.message}", e)
                _connectionState.value = ConnectionState.Error("Connection failed: ${e.message}")
                closeSocket()
            } catch (e: Exception) {
                Log.e(TAG, "Unexpected error during connect: ${e.message}", e)
                _connectionState.value = ConnectionState.Error("Unexpected error: ${e.message}")
                closeSocket()
            }
        }
    }

    /**
     * Disconnects from the ELM327 adapter and transitions to [ConnectionState.Disconnected].
     */
    fun disconnect() {
        highSpeedMode = false
        demoJob?.cancel()
        demoJob = null
        pollingJob?.cancel()
        pollingJob = null
        connectionJob?.cancel()
        connectionJob = null
        serviceScope.launch {
            closeSocket()
            connectedDevice = null
            _connectionState.value = ConnectionState.Disconnected
            _telemetryState.value = TelemetryState() // Clear stale data
            Log.d(TAG, "Disconnected")
        }
    }

    /**
     * Sends a raw command string to the ELM327 and returns the response.
     *
     * Thread-safe — the [commandMutex] ensures only one command is in-flight
     * at any time, matching the ELM327's serial constraint.
     *
     * @param command The AT or OBD-II command string (e.g. "010C", "ATZ").
     * @return The cleaned response string, or null on timeout/error.
     */
    suspend fun sendCommand(command: String): String? {
        return commandMutex.withLock {
            try {
                withContext(Dispatchers.IO) {
                    val os = outputStream ?: throw IOException("OutputStream is null")
                    val iStream = inputStream ?: throw IOException("InputStream is null")

                    // Write command with carriage return terminator
                    os.write("$command\r".toByteArray(Charsets.US_ASCII))
                    os.flush()

                    // Read response until we see the '>' prompt
                    readResponse(iStream)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                Log.w(TAG, "I/O error sending '$command': ${e.message}")
                handleConnectionLoss()
                null
            }
        }
    }

    /**
     * Debug-only helper that injects synthetic TVS Ronin 225 telemetry so UI
     * screens can be verified without a physical ELM327 adapter.
     */
    fun startDebugDemoMode(
        rpmOverride: Double = 4850.0,
        coolantOverrideC: Double = 84.0
    ) {
        if (!BuildConfig.DEBUG) return

        connectionJob?.cancel()
        pollingJob?.cancel()
        demoJob?.cancel()

        _connectionState.value = ConnectionState.Live(
            protocol = "ISO 15765-4 CAN (Demo)",
            elmVersion = "ELM327 v1.5 (Demo)"
        )

        fun emitSample() {
            val now = System.currentTimeMillis()
            _telemetryState.value = TelemetryState(
                rpm = rpmOverride,
                rpmUpdatedMs = now,
                speedKmh = 72.0,
                speedUpdatedMs = now,
                coolantTempC = coolantOverrideC,
                coolantTempUpdatedMs = now,
                throttlePct = 42.0,
                rawThrottlePct = 43.9,
                throttleUpdatedMs = now,
                engineLoadPct = 54.0,
                engineLoadUpdatedMs = now,
                intakeAirTempC = 34.0,
                intakeAirTempUpdatedMs = now,
                stftPct = 1.6,
                stftUpdatedMs = now,
                ltftPct = -0.8,
                ltftUpdatedMs = now,
                mapKpa = 72.0,
                mapUpdatedMs = now,
                mafGps = 4.85,
                mafUpdatedMs = now,
                timingAdvanceDeg = 22.5,
                timingAdvanceUpdatedMs = now,
                batteryVoltage = 14.1,
                batteryVoltageUpdatedMs = now,
                ecuVoltage = 14.3,
                ecuVoltageUpdatedMs = now,
                o2Voltage = 0.72,
                o2VoltageUpdatedMs = now,
                fuelSystemStatus = 2.0,
                fuelSystemStatusUpdatedMs = now,
                lastUpdatedMs = now
            )
        }

        emitSample()
        demoJob = serviceScope.launch {
            while (isActive) {
                delay(1000L)
                emitSample()
            }
        }
        Log.i(TAG, "Debug demo telemetry mode started")
    }

    /**
     * Updates the shared PID values map with new decoded data.
     * Called by the polling loop (PidDecoder layer, built in Prompt 3).
     */
    suspend fun updatePidValues(values: Map<String, Any>) {
        lastKnownValues.putAll(values)
        _pidValues.emit(lastKnownValues.toMap())
    }

    // ── Priority Polling Loop ───────────────────────────────────────────

    /**
     * Starts the priority-based polling loop that continuously queries
     * the ECU for PID values at different frequencies.
     *
     * ## Polling strategy
     * - **Every cycle**: HUD group (RPM, Speed, Coolant, Throttle) — ~3 Hz
     * - **Every 3rd cycle**: Health group (Load, IAT, STFT, LTFT) — ~1 Hz
     * - **Every 10th cycle**: Slow group (MAP, MAF, Timing, Voltage) — ~0.3 Hz
     *
     * Each PID is sent one at a time (mutex-guarded), decoded, and emitted
     * to [telemetryState] and [pidValues].
     *
     * ## Adaptive backoff
     * If a PID returns "NO DATA", it's skipped for [NO_DATA_BACKOFF_CYCLES]
     * to avoid wasting bandwidth on unsupported PIDs.
     */
    private fun startPollingLoop() {
        pollingJob?.cancel()
        pidBackoff.clear()

        pollingJob = serviceScope.launch {
            var cycleCount = 0L
            Log.i(TAG, "Polling loop started")

            while (isActive && _connectionState.value is ConnectionState.Live) {
                cycleCount++

                if (highSpeedMode) {
                    pollGroup(listOf(PidRegistry.SPEED, PidRegistry.RPM))
                    decrementBackoffs()
                    continue
                }

                // Always poll HUD group
                pollGroup(PidRegistry.hudGroup)

                // Poll Health group every 3rd cycle
                if (cycleCount % HEALTH_POLL_INTERVAL == 0L) {
                    pollGroup(PidRegistry.healthGroup)
                }

                // Poll Slow group every 10th cycle
                if (cycleCount % SLOW_POLL_INTERVAL == 0L) {
                    pollGroup(PidRegistry.slowGroup)
                }

                // Decrement backoff counters each cycle
                decrementBackoffs()
            }

            Log.i(TAG, "Polling loop ended (cycles: $cycleCount)")
        }
    }

    /**
     * Polls a group of PIDs sequentially, skipping any that are in backoff.
     */
    private suspend fun pollGroup(commands: List<ObdCommand>) {
        for (cmd in commands) {
            // Check adaptive backoff
            val remaining = pidBackoff[cmd.command]
            if (remaining != null && remaining > 0) {
                continue // Skip this PID — it's in backoff
            }

            // Check profile-based PID support filter
            // AT commands (e.g. ATRV) are always allowed
            // Empty supportedPids set means "poll everything"
            if (supportedPids.isNotEmpty() &&
                !cmd.command.startsWith("AT") &&
                cmd.command !in supportedPids
            ) {
                continue // Skip unsupported PID
            }

            // Bail out if no longer live
            if (_connectionState.value !is ConnectionState.Live) return

            pollSinglePid(cmd)
        }
    }

    /**
     * Sends a single PID command, parses the response, and updates telemetry state.
     */
    private suspend fun pollSinglePid(command: ObdCommand) {
        val rawResponse = sendCommand(command.command) ?: return
        var parsed = ResponseParser.parse(rawResponse, command)

        if (parsed is ObdResponse.ResponsePending && _connectionState.value is ConnectionState.Live) {
            delay(120L)
            val retryResponse = sendCommand(command.command) ?: return
            parsed = ResponseParser.parse(retryResponse, command)
        }

        when (parsed) {
            is ObdResponse.Success -> {
                val now = System.currentTimeMillis()
                updateTelemetryField(command.command, parsed.value, now)

                // Also update the legacy Map-based flow
                val values = mapOf(command.name to parsed.value)
                updatePidValues(values)
            }
            is ObdResponse.ResponsePending -> {
                Log.d(TAG, "PID ${command.command} still pending (7F ${parsed.serviceId} 78) — skipping backoff")
            }
            is ObdResponse.Error -> {
                if (parsed.reason == "NO DATA") {
                    // Adaptive backoff — skip this PID for 30 cycles
                    pidBackoff[command.command] = NO_DATA_BACKOFF_CYCLES
                    Log.d(TAG, "PID ${command.command} returned NO DATA — " +
                            "backing off for $NO_DATA_BACKOFF_CYCLES cycles")
                }
            }
        }
    }

    /**
     * Updates a single field in the [TelemetryState] based on the PID command code.
     */
    private fun updateTelemetryField(pidCode: String, value: Double, timestampMs: Long) {
        val current = _telemetryState.value
        _telemetryState.value = when (pidCode) {
            "010C" -> current.copy(rpm = value, rpmUpdatedMs = timestampMs, lastUpdatedMs = timestampMs)
            "010D" -> current.copy(speedKmh = value, speedUpdatedMs = timestampMs, lastUpdatedMs = timestampMs)
            "0105" -> current.copy(coolantTempC = value, coolantTempUpdatedMs = timestampMs, lastUpdatedMs = timestampMs)
            "0111" -> {
                // Calibrate raw SAE throttle [tpsIdlePct..tpsWotPct] (TVS Ronin defaults 12.0..88.0) -> 0..100%
                val minPct = tpsIdlePct
                val maxPct = if (tpsWotPct > minPct + 1.0) tpsWotPct else 88.0
                val calibrated = ((value - minPct) / (maxPct - minPct) * 100.0).coerceIn(0.0, 100.0)
                current.copy(
                    throttlePct = calibrated,
                    rawThrottlePct = value,
                    throttleUpdatedMs = timestampMs,
                    lastUpdatedMs = timestampMs
                )
            }
            "0104" -> current.copy(engineLoadPct = value, engineLoadUpdatedMs = timestampMs, lastUpdatedMs = timestampMs)
            "010F" -> current.copy(intakeAirTempC = value, intakeAirTempUpdatedMs = timestampMs, lastUpdatedMs = timestampMs)
            "0106" -> current.copy(stftPct = value, stftUpdatedMs = timestampMs, lastUpdatedMs = timestampMs)
            "0107" -> current.copy(ltftPct = value, ltftUpdatedMs = timestampMs, lastUpdatedMs = timestampMs)
            "010B" -> current.copy(mapKpa = value, mapUpdatedMs = timestampMs, lastUpdatedMs = timestampMs)
            "0110" -> current.copy(mafGps = value, mafUpdatedMs = timestampMs, lastUpdatedMs = timestampMs)
            "010E" -> current.copy(timingAdvanceDeg = value, timingAdvanceUpdatedMs = timestampMs, lastUpdatedMs = timestampMs)
            "ATRV" -> current.copy(batteryVoltage = value, batteryVoltageUpdatedMs = timestampMs, lastUpdatedMs = timestampMs)
            "0142" -> current.copy(ecuVoltage = value, ecuVoltageUpdatedMs = timestampMs, lastUpdatedMs = timestampMs)
            "0114" -> current.copy(o2Voltage = value, o2VoltageUpdatedMs = timestampMs, lastUpdatedMs = timestampMs)
            "0103" -> current.copy(fuelSystemStatus = value, fuelSystemStatusUpdatedMs = timestampMs, lastUpdatedMs = timestampMs)
            else -> current.copy(lastUpdatedMs = timestampMs)
        }
    }

    /**
     * Decrements all active PID backoff counters by 1 each cycle.
     */
    private fun decrementBackoffs() {
        val iterator = pidBackoff.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            val newValue = entry.value - 1
            if (newValue <= 0) {
                iterator.remove()
            } else {
                entry.setValue(newValue)
            }
        }
    }

    // ── AT Initialization ───────────────────────────────────────────────

    /**
     * Sends the AT initialization sequence to configure the ELM327 adapter.
     *
     * @return The ELM327 version string parsed from the ATZ banner.
     * @throws IOException if any AT command fails critically.
     */
    private suspend fun initializeElm327(): String {
        // ATZ — Reset adapter
        _connectionState.value = ConnectionState.Initializing("ATZ")
        val atzResponse = sendCommandDirect("ATZ")
        delay(ATZ_DELAY_MS) // Wait for adapter to fully reset

        // Parse ELM version from reset banner (e.g. "ELM327 v1.5")
        val elmVersion = parseElmVersion(atzResponse)
        Log.d(TAG, "ATZ response: '$atzResponse' → version: '$elmVersion'")

        // ATE0 — Echo off
        _connectionState.value = ConnectionState.Initializing("ATE0")
        sendCommandDirect("ATE0")

        // ATL0 — Linefeeds off
        _connectionState.value = ConnectionState.Initializing("ATL0")
        sendCommandDirect("ATL0")

        // ATH0 — Headers off
        _connectionState.value = ConnectionState.Initializing("ATH0")
        sendCommandDirect("ATH0")

        // ATSP6 — Force ISO 15765-4 CAN (11-bit, 500 kbaud)
        _connectionState.value = ConnectionState.Initializing("ATSP6")
        val sp6Response = sendCommandDirect("ATSP6")

        if (sp6Response != null && sp6Response.contains("?")) {
            // ATSP6 failed — fallback to ATSP0 (auto-detect)
            Log.w(TAG, "ATSP6 failed ('$sp6Response'), falling back to ATSP0")
            _connectionState.value = ConnectionState.Initializing("ATSP0")
            sendCommandDirect("ATSP0")
        }

        return elmVersion
    }

    /**
     * Direct command send that bypasses the public [sendCommand] mutex.
     * Used only during initialization when we already hold the logical lock.
     */
    private suspend fun sendCommandDirect(command: String): String? {
        return withContext(Dispatchers.IO) {
            try {
                val os = outputStream ?: throw IOException("OutputStream is null")
                val iStream = inputStream ?: throw IOException("InputStream is null")

                os.write("$command\r".toByteArray(Charsets.US_ASCII))
                os.flush()

                readResponse(iStream)
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                Log.e(TAG, "Init command '$command' failed: ${e.message}")
                null
            }
        }
    }

    // ── Response Reading ────────────────────────────────────────────────

    /**
     * Reads from the ELM327 until the '>' prompt character is received,
     * or until [READ_TIMEOUT_MS] elapses.
     *
     * @return The cleaned response string with whitespace, '\r', '\n', and '>' stripped.
     */
    private suspend fun readResponse(stream: InputStream): String? {
        return withTimeoutOrNull(READ_TIMEOUT_MS) {
            val buffer = StringBuilder()
            withContext(Dispatchers.IO) {
                while (true) {
                    val byte = stream.read()
                    if (byte == -1) break // Stream closed
                    val char = byte.toChar()
                    if (char == ELM_PROMPT) break // End of response
                    buffer.append(char)
                }
            }
            cleanResponse(buffer.toString())
        }
    }

    /**
     * Strips control characters, whitespace, and normalizes the ELM327 response.
     */
    private fun cleanResponse(raw: String): String {
        return raw
            .replace("\r", "")
            .replace("\n", "")
            .trim()
    }

    /**
     * Extracts the ELM327 version string from the ATZ reset banner.
     * Example input: "ELM327 v1.5" → returns "ELM327 v1.5"
     */
    private fun parseElmVersion(response: String?): String {
        if (response == null) return "Unknown"
        // Look for "ELM327" anywhere in the response
        val versionRegex = Regex("(ELM327\\s*v[\\d.]+[a-zA-Z]?)")
        return versionRegex.find(response)?.value ?: "ELM327 (unknown version)"
    }

    // ── Reconnection Logic ──────────────────────────────────────────────

    /**
     * Handles connection loss by attempting exponential-backoff reconnection.
     *
     * Backoff schedule: 1s, 2s, 4s, 8s, 16s — then give up.
     * During reconnection, [lastKnownValues] are retained so the HUD
     * shows stale data with an amber badge rather than empty gauges.
     */
    @SuppressLint("MissingPermission")
    private fun handleConnectionLoss() {
        val device = connectedDevice ?: run {
            _connectionState.value = ConnectionState.Disconnected
            return
        }

        // Don't start multiple reconnection loops
        if (_connectionState.value is ConnectionState.Reconnecting) return

        pollingJob?.cancel()
        connectionJob?.cancel()
        connectionJob = serviceScope.launch {
            for (attempt in 1..MAX_RECONNECT_ATTEMPTS) {
                _connectionState.value = ConnectionState.Reconnecting(
                    attempt = attempt,
                    maxAttempts = MAX_RECONNECT_ATTEMPTS
                )

                val backoffMs = (1L shl (attempt - 1)) * 1000L // 1s, 2s, 4s, 8s, 16s
                Log.d(TAG, "Reconnection attempt $attempt/$MAX_RECONNECT_ATTEMPTS " +
                        "(backoff: ${backoffMs}ms)")
                delay(backoffMs)

                try {
                    closeSocket()
                    val rfcommSocket = try {
                        val s = device.createRfcommSocketToServiceRecord(SPP_UUID)
                        withContext(Dispatchers.IO) { s.connect() }
                        s
                    } catch (e: IOException) {
                        val fallback = device.javaClass
                            .getMethod("createRfcommSocket", Int::class.java)
                            .invoke(device, 1) as android.bluetooth.BluetoothSocket
                        withContext(Dispatchers.IO) { fallback.connect() }
                        fallback
                    }
                    socket = rfcommSocket
                    inputStream = rfcommSocket.inputStream
                    outputStream = rfcommSocket.outputStream

                    // Re-initialize the adapter
                    val elmVersion = initializeElm327()

                    _connectionState.value = ConnectionState.Live(
                        protocol = "ISO 15765-4 CAN",
                        elmVersion = elmVersion
                    )
                    Log.i(TAG, "Reconnected successfully on attempt $attempt")

                    // Re-emit last known values so UI refreshes
                    if (lastKnownValues.isNotEmpty()) {
                        _pidValues.emit(lastKnownValues.toMap())
                    }

                    // Restart the polling loop
                    startPollingLoop()
                    return@launch

                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Reconnection attempt $attempt failed: ${e.message}")
                }
            }

            // All attempts exhausted
            Log.e(TAG, "Reconnection failed after $MAX_RECONNECT_ATTEMPTS attempts")
            closeSocket()
            _connectionState.value = ConnectionState.Disconnected
            _telemetryState.value = TelemetryState() // Clear stale data
        }
    }

    // ── Socket Cleanup ──────────────────────────────────────────────────

    private suspend fun closeSocket() {
        withContext(Dispatchers.IO) {
            try {
                inputStream?.close()
            } catch (_: IOException) { }
            try {
                outputStream?.close()
            } catch (_: IOException) { }
            try {
                socket?.close()
            } catch (_: IOException) { }
            inputStream = null
            outputStream = null
            socket = null
        }
    }
}
