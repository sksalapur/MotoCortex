package com.motocortex.core.obd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ResponseParserTest {

    @Test
    fun `parses valid Mode 01 RPM response`() {
        val result = ResponseParser.parse("41 0C 15 9C \r\r>", PidRegistry.RPM)
        assertTrue(result is ObdResponse.Success)
        val ok = result as ObdResponse.Success
        assertEquals("010C", ok.pidCode)
        assertEquals(1383.0, ok.value, 0.01)
    }

    @Test
    fun `parses raw TPS 0111 using unshifted SAE formula`() {
        val idle = ResponseParser.parse("41 11 1F\r>", PidRegistry.THROTTLE) as ObdResponse.Success
        assertEquals((0x1F * 100) / 255.0, idle.value, 0.001)
    }

    @Test
    fun `parses PID 0142 control module voltage`() {
        val result = ResponseParser.parse("41 42 37 DC\r>", PidRegistry.CONTROL_MODULE_VOLTAGE)
        assertTrue(result is ObdResponse.Success)
        val ok = result as ObdResponse.Success
        // 0x37DC = 14300 -> 14.300 V
        assertEquals(14.3, ok.value, 0.001)
    }

    @Test
    fun `parses ATRV adapter voltage`() {
        val result = ResponseParser.parse("14.1V\r>", PidRegistry.ADAPTER_VOLTAGE)
        assertTrue(result is ObdResponse.Success)
        assertEquals(14.1, (result as ObdResponse.Success).value, 0.001)
    }

    @Test
    fun `handles standalone 7F xx 78 Response Pending without NO DATA error`() {
        val result = ResponseParser.parse("7F 01 78\r>", PidRegistry.RPM)
        assertTrue(result is ObdResponse.ResponsePending)
        val pending = result as ObdResponse.ResponsePending
        assertEquals("010C", pending.pidCode)
        assertEquals("01", pending.serviceId)
    }

    @Test
    fun `strips transient 7F xx 78 before subsequent valid response`() {
        val result = ResponseParser.parse("7F 01 78\r41 0D 48\r>", PidRegistry.SPEED)
        assertTrue(result is ObdResponse.Success)
        assertEquals(72.0, (result as ObdResponse.Success).value, 0.001)
    }

    @Test
    fun `handles generic negative response code explicitly`() {
        val result = ResponseParser.parse("7F 01 12\r>", PidRegistry.MAP)
        assertTrue(result is ObdResponse.Error)
        assertEquals("ECU NRC 0x12", (result as ObdResponse.Error).reason)
    }

    @Test
    fun `preserves NO DATA error reason for adaptive backoff`() {
        val result = ResponseParser.parse("NO DATA\r>", PidRegistry.MAF)
        assertTrue(result is ObdResponse.Error)
        assertEquals("NO DATA", (result as ObdResponse.Error).reason)
    }
}
