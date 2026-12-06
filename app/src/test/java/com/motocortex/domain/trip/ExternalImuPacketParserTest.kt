package com.motocortex.domain.trip

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class ExternalImuPacketParserTest {

    @Test
    fun `parses valid JSON camellia UDP packet`() {
        val json = """{"rollDeg":24.6,"pitchDeg":-2.1,"longG":-0.45,"latG":0.42,"ts":1733510000123}"""
        val bytes = json.toByteArray(Charsets.UTF_8)

        val sample = ExternalImuPacketParser.parse(bytes, bytes.size, receiveTimeMs = 999L)
        assertNotNull(sample)
        assertEquals(24.6f, sample!!.rollDeg, 0.001f)
        assertEquals(-2.1f, sample.pitchDeg, 0.001f)
        assertEquals(-0.45f, sample.longG, 0.001f)
        assertEquals(0.42f, sample.latG, 0.001f)
        assertEquals(1733510000123L, sample.timestampMs)
    }

    @Test
    fun `parses big-endian MC v1 binary packet with timestamp`() {
        val buf = ByteBuffer.allocate(28).order(ByteOrder.BIG_ENDIAN).apply {
            put(0x4D.toByte())
            put(0x43.toByte())
            put(0x01.toByte())
            put(0x00.toByte())
            putFloat(-31.2f)
            putFloat(1.4f)
            putFloat(0.38f)
            putFloat(-0.56f)
            putLong(1733519999000L)
        }

        val sample = ExternalImuPacketParser.parse(buf.array(), 28, receiveTimeMs = 111L)
        assertNotNull(sample)
        assertEquals(-31.2f, sample!!.rollDeg, 0.001f)
        assertEquals(1.4f, sample.pitchDeg, 0.001f)
        assertEquals(0.38f, sample.longG, 0.001f)
        assertEquals(-0.56f, sample.latG, 0.001f)
        assertEquals(1733519999000L, sample.timestampMs)
    }

    @Test
    fun `rejects NaN values and malformed payloads safely`() {
        val badBuf = ByteBuffer.allocate(20).order(ByteOrder.BIG_ENDIAN).apply {
            put(0x4D.toByte())
            put(0x43.toByte())
            put(0x01.toByte())
            put(0x00.toByte())
            putFloat(Float.NaN)
            putFloat(0f)
            putFloat(0f)
            putFloat(0f)
        }
        assertNull(ExternalImuPacketParser.parse(badBuf.array(), 20, receiveTimeMs = 1L))

        val garbage = "NOT_A_PACKET".toByteArray(Charsets.UTF_8)
        assertNull(ExternalImuPacketParser.parse(garbage, garbage.size, receiveTimeMs = 1L))
    }
}
