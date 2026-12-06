package com.motocortex.domain.trip

import androidx.compose.runtime.Immutable
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder

@Immutable
data class ExternalImuSample(
    val rollDeg: Float,
    val pitchDeg: Float,
    val longG: Float,
    val latG: Float,
    val timestampMs: Long
)

@Immutable
data class ExternalImuStatus(
    val enabled: Boolean = false,
    val active: Boolean = false,
    val packetCount: Long = 0L,
    val lastPacketAtMs: Long = 0L,
    val port: Int = ExternalImuPacketParser.DEFAULT_PORT
)

/**
 * Pure-Kotlin parser for remote handlebar/chassis IMU UDP telemetry (`camellia` bridge).
 *
 * Supports:
 * 1. UTF-8 JSON object (`{"rollDeg":22.4,"pitchDeg":-3.1,"longG":0.28,"latG":-0.41,"ts":1733510000123}`)
 * 2. Compact IEEE-754 big-endian `"MC"` v1 binary packet:
 *    - `0..1`: Magic `0x4D, 0x43` (`"MC"`)
 *    - `2`: Version `0x01`
 *    - `3`: Flags (`0x00`)
 *    - `4..7`: Float32 `rollDeg` (+right / -left)
 *    - `8..11`: Float32 `pitchDeg`
 *    - `12..15`: Float32 `longG` (+accel / -brake)
 *    - `16..19`: Float32 `latG` (+rightward / -leftward)
 *    - Optional `20..27`: Int64 `timestampMs`
 */
object ExternalImuPacketParser {

    const val DEFAULT_PORT = 49155
    const val FRESHNESS_TIMEOUT_MS = 500L
    private const val MAGIC_0: Byte = 0x4D // 'M'
    private const val MAGIC_1: Byte = 0x43 // 'C'
    private const val PROTOCOL_VERSION: Byte = 0x01

    fun parse(payload: ByteArray, length: Int = payload.size, receiveTimeMs: Long = 0L): ExternalImuSample? {
        if (length <= 0 || length > payload.size) return null

        // Check binary frame header first (`MC` + version 1)
        if (length >= 20 && payload[0] == MAGIC_0 && payload[1] == MAGIC_1 && payload[2] == PROTOCOL_VERSION) {
            return parseBinary(payload, length, receiveTimeMs)
        }

        // Otherwise attempt UTF-8 JSON
        val text = try {
            String(payload, 0, length, Charsets.UTF_8).trim()
        } catch (_: Exception) {
            return null
        }
        if (!text.startsWith("{")) return null
        return parseJson(text, receiveTimeMs)
    }

    fun parseJson(jsonText: String, receiveTimeMs: Long = 0L): ExternalImuSample? {
        return try {
            val obj = JSONObject(jsonText)
            val roll = extractDouble(obj, "rollDeg", "roll") ?: return null
            val pitch = extractDouble(obj, "pitchDeg", "pitch") ?: 0.0
            val longG = extractDouble(obj, "longG", "lonG") ?: 0.0
            val latG = extractDouble(obj, "latG", "lateralG") ?: 0.0
            val ts = when {
                obj.has("ts") -> obj.optLong("ts", receiveTimeMs)
                obj.has("timestampMs") -> obj.optLong("timestampMs", receiveTimeMs)
                else -> receiveTimeMs
            }
            validateAndBuild(roll.toFloat(), pitch.toFloat(), longG.toFloat(), latG.toFloat(), ts)
        } catch (_: Exception) {
            null
        }
    }

    private fun parseBinary(payload: ByteArray, length: Int, receiveTimeMs: Long): ExternalImuSample? {
        return try {
            val buf = ByteBuffer.wrap(payload, 0, length).order(ByteOrder.BIG_ENDIAN)
            buf.position(4) // skip magic(2) + version(1) + flags(1)
            val roll = buf.float
            val pitch = buf.float
            val longG = buf.float
            val latG = buf.float
            val ts = if (length >= 28) buf.long else receiveTimeMs
            validateAndBuild(roll, pitch, longG, latG, ts)
        } catch (_: Exception) {
            null
        }
    }

    private fun validateAndBuild(
        rollDeg: Float,
        pitchDeg: Float,
        longG: Float,
        latG: Float,
        ts: Long
    ): ExternalImuSample? {
        if (!rollDeg.isFinite() || !pitchDeg.isFinite() || !longG.isFinite() || !latG.isFinite()) {
            return null
        }
        return ExternalImuSample(
            rollDeg = rollDeg.coerceIn(-89.9f, 89.9f),
            pitchDeg = pitchDeg.coerceIn(-89.9f, 89.9f),
            longG = longG.coerceIn(-5.0f, 5.0f),
            latG = latG.coerceIn(-5.0f, 5.0f),
            timestampMs = ts
        )
    }

    private fun extractDouble(obj: JSONObject, primary: String, alias: String): Double? {
        return when {
            obj.has(primary) && !obj.isNull(primary) -> obj.getDouble(primary)
            obj.has(alias) && !obj.isNull(alias) -> obj.getDouble(alias)
            else -> null
        }
    }
}
