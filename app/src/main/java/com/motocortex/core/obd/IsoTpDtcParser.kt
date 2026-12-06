package com.motocortex.core.obd

import androidx.compose.runtime.Immutable
import org.json.JSONObject

/**
 * Pure-Kotlin ISO 15765-4 (CAN ISO-TP) & SAE J1979 DTC / Freeze-Frame parser.
 *
 * Supports:
 * - Multi-frame ELM327 (`0:` / `1:` / `2:` with optional 3-hex-digit total byte count)
 * - Raw CAN ISO-TP frames (`7E8 10 XX ...` / `7E8 21 ...` / `7E8 06 43 ...`)
 * - Mode `03` (Confirmed, response `43`), Mode `07` (Pending, `47`), Mode `0A` (Permanent, `4A`)
 * - Both CAN count-byte (`43 NN XX XX ...`) and legacy unprefixed (`43 XX XX ...`) framing
 * - Mode `02` Freeze Frame PIDs (`020200`, `020400`, `020500`, `020C00`, `020D00`, `021100`)
 */
object IsoTpDtcParser {

    enum class DtcMode(val command: String, val responsePrefix: String, val label: String) {
        CONFIRMED("03", "43", "CONFIRMED"),
        PENDING("07", "47", "PENDING"),
        PERMANENT("0A", "4A", "PERMANENT")
    }

    @Immutable
    data class FreezeFrameSnapshot(
        val triggerDtc: String? = null,
        val rpm: Int? = null,
        val speedKmh: Int? = null,
        val coolantTempC: Int? = null,
        val engineLoadPct: Int? = null,
        val throttlePct: Int? = null
    ) {
        val hasAnyData: Boolean
            get() = triggerDtc != null || rpm != null || speedKmh != null ||
                coolantTempC != null || engineLoadPct != null || throttlePct != null

        fun toJson(): String = JSONObject().apply {
            triggerDtc?.let { put("triggerDtc", it) }
            rpm?.let { put("rpm", it) }
            speedKmh?.let { put("speedKmh", it) }
            coolantTempC?.let { put("coolantTempC", it) }
            engineLoadPct?.let { put("engineLoadPct", it) }
            throttlePct?.let { put("throttlePct", it) }
        }.toString()

        companion object {
            fun fromJson(json: String?): FreezeFrameSnapshot? {
                if (json.isNullOrBlank()) return null
                return try {
                    val obj = JSONObject(json)
                    FreezeFrameSnapshot(
                        triggerDtc = obj.optString("triggerDtc", "").takeIf { it.isNotEmpty() },
                        rpm = if (obj.has("rpm")) obj.getInt("rpm") else null,
                        speedKmh = if (obj.has("speedKmh")) obj.getInt("speedKmh") else null,
                        coolantTempC = if (obj.has("coolantTempC")) obj.getInt("coolantTempC") else null,
                        engineLoadPct = if (obj.has("engineLoadPct")) obj.getInt("engineLoadPct") else null,
                        throttlePct = if (obj.has("throttlePct")) obj.getInt("throttlePct") else null
                    ).takeIf { it.hasAnyData }
                } catch (_: Exception) {
                    null
                }
            }
        }
    }

    private val NOISE_PREFIXES = listOf("SEARCHING", "BUS INIT", "NO DATA", "STOPPED", "UNABLE", "ERROR", "?")

    /**
     * Parses a raw ELM327 response for Mode `03`, `07`, or `0A` into standard DTC strings (`P0133`, `C0031`, etc.).
     */
    fun parseDtcResponse(rawResponse: String?, mode: DtcMode): List<String> {
        if (rawResponse.isNullOrBlank()) return emptyList()

        val assembledStreams = reassembleStreams(rawResponse)
        val dtcs = linkedSetOf<String>()

        for (hexStream in assembledStreams) {
            if (!hexStream.startsWith(mode.responsePrefix)) continue
            val afterMode = hexStream.substring(mode.responsePrefix.length)
            if (afterMode.isEmpty()) continue
            extractDtcsFromPayload(afterMode).forEach { dtcs.add(it) }
        }
        return dtcs.toList()
    }

    /**
     * Decodes a Mode `02` freeze-frame PID response (e.g. `42 0C 00 1F 40`).
     */
    fun parseFreezeFrameBytePayload(rawResponse: String?, pidHex: String): List<Int>? {
        if (rawResponse.isNullOrBlank()) return null
        val targetPid = pidHex.uppercase()
        val streams = reassembleStreams(rawResponse)

        for (stream in streams) {
            // Standard Mode 02 response: 42 <PID> <FRAME=00> <DATA...>
            val prefixWithFrame = "42${targetPid}00"
            val idxWithFrame = stream.indexOf(prefixWithFrame)
            if (idxWithFrame >= 0) {
                val dataHex = stream.substring(idxWithFrame + prefixWithFrame.length)
                val bytes = hexToBytes(dataHex)
                if (bytes.isNotEmpty()) return bytes
            }

            // Tolerate ECU omitting the 00 frame byte if data follows PID directly
            val prefixDirect = "42$targetPid"
            val idxDirect = stream.indexOf(prefixDirect)
            if (idxDirect >= 0) {
                val dataHex = stream.substring(idxDirect + prefixDirect.length)
                val bytes = hexToBytes(dataHex)
                if (bytes.isNotEmpty()) return bytes
            }
        }
        return null
    }

    fun decodeFreezeFrame(rawMap: Map<String, String?>): FreezeFrameSnapshot {
        val triggerDtcBytes = parseFreezeFrameBytePayload(rawMap["02"], "02")
        val triggerDtc = if (triggerDtcBytes != null && triggerDtcBytes.size >= 2) {
            val codeHex = "%02X%02X".format(triggerDtcBytes[0], triggerDtcBytes[1])
            if (codeHex == "0000") null else decodeDtcCode(codeHex)
        } else null

        val loadBytes = parseFreezeFrameBytePayload(rawMap["04"], "04")
        val loadPct = loadBytes?.firstOrNull()?.let { (it * 100) / 255 }

        val coolantBytes = parseFreezeFrameBytePayload(rawMap["05"], "05")
        val coolantC = coolantBytes?.firstOrNull()?.let { it - 40 }

        val rpmBytes = parseFreezeFrameBytePayload(rawMap["0C"], "0C")
        val rpm = if (rpmBytes != null && rpmBytes.size >= 2) {
            ((rpmBytes[0] * 256) + rpmBytes[1]) / 4
        } else null

        val speedBytes = parseFreezeFrameBytePayload(rawMap["0D"], "0D")
        val speedKmh = speedBytes?.firstOrNull()

        val tpsBytes = parseFreezeFrameBytePayload(rawMap["11"], "11")
        val tpsPct = tpsBytes?.firstOrNull()?.let { (it * 100) / 255 }

        return FreezeFrameSnapshot(
            triggerDtc = triggerDtc,
            rpm = rpm,
            speedKmh = speedKmh,
            coolantTempC = coolantC,
            engineLoadPct = loadPct,
            throttlePct = tpsPct
        )
    }

    /**
     * Reassembles ELM327 multi-frame (`0:`/`1:`/`2:`), raw CAN (`7E8 10 0C ...`), or plain hex responses
     * into one contiguous uppercase hex stream per ECU response.
     */
    internal fun reassembleStreams(rawResponse: String): List<String> {
        val rawLines = rawResponse
            .replace("\r", "\n")
            .split("\n")
            .map { it.replace(">", "").trim().uppercase() }
            .filter { line ->
                line.isNotEmpty() && NOISE_PREFIXES.none { line.contains(it) }
            }

        if (rawLines.isEmpty()) return emptyList()

        // Case 1: ELM327 `0:`, `1:`, `2:` multi-frame format (optionally preceded by 3-char hex length e.g. `00A`)
        if (rawLines.any { it.contains(":") }) {
            return parseElmNumberedMultiFrame(rawLines)
        }

        // Case 2: Raw CAN frames with 11-bit header (`7E8`, `7E9`, `7EA`...) + PCI byte
        val firstTokens = rawLines.first().split(Regex("\\s+"))
        if (firstTokens.isNotEmpty() && isCanIdToken(firstTokens[0])) {
            return parseCanHeaderedFrames(rawLines)
        }

        // Case 3: Plain space-separated or raw hex lines
        val joined = rawLines.joinToString("") { line ->
            line.replace(" ", "").filter { it in '0'..'9' || it in 'A'..'F' }
        }
        return if (joined.isNotEmpty()) listOf(joined) else emptyList()
    }

    private fun parseElmNumberedMultiFrame(lines: List<String>): List<String> {
        val streams = mutableListOf<String>()
        var expectedByteLength: Int? = null
        val frameParts = mutableListOf<Pair<Int, String>>()

        fun flushCurrent() {
            if (frameParts.isEmpty()) return
            val combined = frameParts
                .sortedBy { it.first }
                .joinToString("") { it.second }
            val trimmed = expectedByteLength?.let { byteLen ->
                val hexLen = byteLen * 2
                if (combined.length >= hexLen) combined.substring(0, hexLen) else combined
            } ?: combined
            if (trimmed.isNotEmpty()) streams.add(trimmed)
            frameParts.clear()
            expectedByteLength = null
        }

        for (line in lines) {
            // Optional 3-hex-digit byte count line before `0:` e.g. "00C" or "7E8 00C"
            val colonIdx = line.indexOf(':')
            if (colonIdx < 0) {
                val stripped = line.replace(" ", "")
                if (stripped.length == 3 && stripped.all { it.isHexDigit() }) {
                    flushCurrent()
                    expectedByteLength = stripped.toInt(16)
                }
                continue
            }

            val prefixPart = line.substring(0, colonIdx).trim()
            val seqToken = prefixPart.split(Regex("\\s+")).lastOrNull() ?: continue
            val seq = seqToken.toIntOrNull(16) ?: continue
            val dataHex = line.substring(colonIdx + 1)
                .replace(" ", "")
                .filter { it.isHexDigit() }
            if (seq == 0 && frameParts.isNotEmpty()) {
                flushCurrent()
            }
            frameParts.add(seq to dataHex)
        }
        flushCurrent()

        return streams
    }

    private fun parseCanHeaderedFrames(lines: List<String>): List<String> {
        // Group lines by CAN arbitration ID (7E8, 7E9, 7EA...)
        val byEcu = linkedMapOf<String, MutableList<List<String>>>()
        for (line in lines) {
            val tokens = line.split(Regex("\\s+")).filter { it.isNotEmpty() }
            if (tokens.size < 2 || !isCanIdToken(tokens[0])) continue
            byEcu.getOrPut(tokens[0]) { mutableListOf() }.add(tokens.drop(1))
        }

        val results = mutableListOf<String>()
        for ((_, frames) in byEcu) {
            val firstFrame = frames.first()
            val pciByte = firstFrame[0].toIntOrNull(16) ?: continue
            val frameType = (pciByte and 0xF0) shr 4

            when (frameType) {
                0 -> {
                    // Single Frame: low nibble = payload byte count
                    val len = pciByte and 0x0F
                    val payloadBytes = firstFrame.drop(1).take(len)
                    results.add(payloadBytes.joinToString(""))
                }
                1 -> {
                    // First Frame: 12-bit length + up to 6 payload bytes, followed by Consecutive Frames (2x)
                    if (firstFrame.size < 2) continue
                    val secondByte = firstFrame[1].toIntOrNull(16) ?: continue
                    val totalLen = ((pciByte and 0x0F) shl 8) or secondByte
                    val buf = mutableListOf<String>()
                    buf.addAll(firstFrame.drop(2))

                    val consecutive = frames.drop(1)
                        .filter { frame ->
                            val b0 = frame.firstOrNull()?.toIntOrNull(16) ?: return@filter false
                            (b0 and 0xF0) == 0x20
                        }
                    for (cf in consecutive) {
                        buf.addAll(cf.drop(1))
                    }
                    results.add(buf.take(totalLen).joinToString(""))
                }
                else -> {
                    // Unrecognized PCI framing — concatenate raw data tokens
                    results.add(frames.flatten().joinToString(""))
                }
            }
        }
        return results
    }

    internal fun extractDtcsFromPayload(payloadHex: String): List<String> {
        val totalBytes = payloadHex.length / 2
        if (totalBytes <= 0) return emptyList()
        if (totalBytes == 1 && payloadHex == "00") return emptyList()

        val firstByte = payloadHex.substring(0, 2).toIntOrNull(16) ?: return emptyList()

        // Disambiguate ISO 15765-4 CAN count-prefixed format (`[NN][2*NN bytes...]`)
        // from legacy ISO-9141/KWP format (`[DTC1_hi][DTC1_lo]...` with `0000` padding).
        val usesCountByte = when {
            // Exact odd byte length (`1 + 2*N`) matches CAN ISO-TP exact-length frames
            totalBytes % 2 == 1 -> firstByte <= (totalBytes - 1) / 2
            // Even byte count with count == 0 and all zeros
            firstByte == 0 -> payloadHex.all { it == '0' }
            // Even byte count when ELM327 padded an 8-byte CAN response with trailing `00`
            totalBytes >= 4 -> {
                val neededEndHex = (1 + firstByte * 2) * 2
                neededEndHex <= payloadHex.length &&
                    firstByte <= 10 &&
                    payloadHex.substring(neededEndHex).all { it == '0' } &&
                    // Ensure skipping byte 0 wouldn't leave a valid non-zero code starting at 0 with trailing 0000
                    totalBytes > 4
            }
            else -> false
        }

        val dtcHexStart: Int
        val maxDtcs: Int
        if (usesCountByte) {
            if (firstByte == 0) return emptyList()
            dtcHexStart = 2
            maxDtcs = firstByte
        } else {
            dtcHexStart = 0
            maxDtcs = totalBytes / 2
        }

        val results = mutableListOf<String>()
        var idx = dtcHexStart
        var parsed = 0
        while (idx + 3 < payloadHex.length && parsed < maxDtcs) {
            val dtcHex = payloadHex.substring(idx, idx + 4)
            if (dtcHex != "0000" && dtcHex != "FFFF") {
                decodeDtcCode(dtcHex)?.let { results.add(it) }
                parsed++
            } else if (!usesCountByte) {
                // In unprefixed 0000-padded frames, padding marks end of DTCs
                parsed++
            }
            idx += 4
        }
        return results
    }

    /**
     * Decodes a 4-hex-char SAE J2012 DTC word (`0133` -> `P0133`, `4031` -> `C0031`, `8100` -> `B0100`, `C100` -> `U0100`).
     */
    fun decodeDtcCode(hex: String): String? {
        if (hex.length != 4) return null
        val firstNibble = hex[0].digitToIntOrNull(16) ?: return null
        val prefix = when (firstNibble shr 2) {
            0 -> 'P'
            1 -> 'C'
            2 -> 'B'
            3 -> 'U'
            else -> return null
        }
        val secondChar = firstNibble and 0x03
        val tail = hex.substring(1, 4).uppercase()
        if (!tail.all { it.isHexDigit() }) return null
        return "$prefix$secondChar$tail"
    }

    private fun isCanIdToken(token: String): Boolean =
        token.length == 3 && token.startsWith("7E") && token[2].isHexDigit()

    private fun hexToBytes(hex: String): List<Int> {
        val clean = hex.filter { it.isHexDigit() }
        val result = mutableListOf<Int>()
        var i = 0
        while (i + 1 < clean.length) {
            clean.substring(i, i + 2).toIntOrNull(16)?.let { result.add(it) }
            i += 2
        }
        return result
    }

    private fun Char.isHexDigit(): Boolean =
        this in '0'..'9' || this in 'A'..'F' || this in 'a'..'f'
}
