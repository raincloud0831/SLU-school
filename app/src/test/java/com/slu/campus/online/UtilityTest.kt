package com.slu.campus.online

import com.slu.campus.domain.formatClock
import com.slu.campus.domain.formatMoney
import com.slu.campus.domain.formatYuan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UtilityTest {

    @Test
    fun `device code parser accepts QR payloads and MAC formats`() {
        assertEquals("AABBCCDDEEFF", parseQzxyDeviceCode("KLCXKJ-Water,M,AABBCCDDEEFF"))
        assertEquals("AABBCCDDEEFF", parseQzxyDeviceCode("klcxkj-water,W,AABBCCDDEEFF"))
        assertEquals("AABBCCDDEEFF", parseQzxyDeviceCode("AA:BB:CC:DD:EE:FF"))
        assertEquals("AABBCCDDEEFF", parseQzxyDeviceCode("aa-bb-cc-dd-ee-ff"))
        assertNull(parseQzxyDeviceCode("设备编码: AABBCCDDEEFF 请扫码"))
        assertNull(parseQzxyDeviceCode("https://example.test/device?mac=AABBCCDDEEFF"))
        assertNull(parseQzxyDeviceCode(""))
        assertNull(parseQzxyDeviceCode("not-a-device-code"))
        assertNull(parseQzxyDeviceCode("AABBCCDDEEF")) // 11 hex chars
        assertNull(parseQzxyQrCode("AABBCCDDEEFF"))
        assertNull(parseQzxyQrCode("KLCXKJ-Water,M"))
        assertNull(parseQzxyQrCode("KLCXKJ-Water,,AABBCCDDEEFF"))
        assertNull(parseQzxyQrCode("OTHER,M,AABBCCDDEEFF"))
        assertEquals("AABBCCDDEEFF", parseQzxyQrCode("\uFEFFKLCXKJ-Water,W,aabbccddeeff"))
    }

    @Test
    fun `display formatters produce stable strings`() {
        assertEquals("268.50", formatMoney(268.5))
        assertEquals("¥268.50", formatYuan(268.5))
        assertEquals("40:00", formatClock(2400))
        assertEquals("1:05:05", formatClock(3905))
        assertEquals("00:00", formatClock(-5))
    }

    @Test
    fun `xqe term short labels are compact`() {
        assertEquals("26-27 第一学期", XqeTerm("20260", "2026-2027学年第一学期", true).shortLabel)
        assertEquals("25-26 第二学期", XqeTerm("20251", "2025—2026 学年 第二学期", false).shortLabel)
        assertEquals("26-27 第一学期", XqeTerm("x", "2026-2027学年第一学期").shortLabel)
        assertEquals("自定义学期", XqeTerm("2026", "自定义学期").shortLabel)
    }
}
