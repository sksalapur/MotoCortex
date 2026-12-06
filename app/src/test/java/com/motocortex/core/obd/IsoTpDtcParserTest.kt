package com.motocortex.core.obd

import com.motocortex.core.obd.IsoTpDtcParser.DtcMode
import com.motocortex.core.obd.IsoTpDtcParser.FreezeFrameSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IsoTpDtcParserTest {

    @Test
    fun `parses ELM327 multiline 0-1-2 frame Mode 03 response with byte count header`() {
        val raw = """
            00C
            0: 43 04 01 33 01 71
            1: 03 00 41 33 00 00
            >
        """.trimIndent()

        val dtcs = IsoTpDtcParser.parseDtcResponse(raw, DtcMode.CONFIRMED)
        assertEquals(listOf("P0133", "P0171", "P0300", "C0133"), dtcs)
    }

    @Test
    fun `parses raw CAN 7E8 ISO-TP first and consecutive frames across P C B U prefixes`() {
        // Total length 0x0D (13 bytes): 43 + 05 count + 5 DTCs (10 bytes) + trailing
        // Actually 43 (1) + 05 (1) + 5*2 (10) = 12 bytes = 0x0C
        val raw = """
            7E8 10 0C 43 05 01 33 01 71
            7E8 21 03 00 40 31 C1 00
        """.trimIndent()

        val dtcs = IsoTpDtcParser.parseDtcResponse(raw, DtcMode.CONFIRMED)
        assertEquals(listOf("P0133", "P0171", "P0300", "C0031", "U0100"), dtcs)
    }

    @Test
    fun `parses Pending Mode 07 and Permanent Mode 0A single-frame CAN responses`() {
        val pending = IsoTpDtcParser.parseDtcResponse("7E8 06 47 02 05 62 03 35\r>", DtcMode.PENDING)
        assertEquals(listOf("P0562", "P0335"), pending)

        val permanent = IsoTpDtcParser.parseDtcResponse("4A 01 01 20\r>", DtcMode.PERMANENT)
        assertEquals(listOf("P0120"), permanent)
    }

    @Test
    fun `parses legacy unprefixed 43 01 33 00 00 and returns empty for 43 00`() {
        val legacy = IsoTpDtcParser.parseDtcResponse("43 01 33 00 00\r>", DtcMode.CONFIRMED)
        assertEquals(listOf("P0133"), legacy)

        val clean = IsoTpDtcParser.parseDtcResponse("43 00\r>", DtcMode.CONFIRMED)
        assertTrue(clean.isEmpty())

        val noData = IsoTpDtcParser.parseDtcResponse("NO DATA\r>", DtcMode.PENDING)
        assertTrue(noData.isEmpty())
    }

    @Test
    fun `decodes Mode 02 Freeze Frame PIDs and round-trips JSON cleanly`() {
        val rawMap = mapOf(
            "02" to "42 02 00 01 33\r>",
            "05" to "42 05 00 7E\r>", // 126 - 40 = 86°C
            "0C" to "42 0C 00 40 60\r>", // (64*256 + 96) / 4 = 4120 RPM
            "0D" to "42 0D 00 3A\r>", // 58 km/h
            "04" to "42 04 00 73\r>", // (115*100)/255 = 45%
            "11" to "42 11 00 5C\r>" // (92*100)/255 = 36%
        )

        val ff = IsoTpDtcParser.decodeFreezeFrame(rawMap)
        assertEquals("P0133", ff.triggerDtc)
        assertEquals(86, ff.coolantTempC)
        assertEquals(4120, ff.rpm)
        assertEquals(58, ff.speedKmh)
        assertEquals(45, ff.engineLoadPct)
        assertEquals(36, ff.throttlePct)

        val restored = FreezeFrameSnapshot.fromJson(ff.toJson())
        assertNotNull(restored)
        assertEquals(ff, restored)
    }
}
