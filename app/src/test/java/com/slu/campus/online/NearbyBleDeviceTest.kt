package com.slu.campus.online

import com.slu.campus.online.ble.BleSignalStrength
import com.slu.campus.online.ble.NearbyBleDevice
import com.slu.campus.online.ble.mergeNearbyBleDevice
import com.slu.campus.online.ble.sortNearbyBleDevices
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NearbyBleDeviceTest {
    @Test
    fun `rssi is bucketed into green yellow and red strengths`() {
        assertEquals(BleSignalStrength.STRONG, NearbyBleDevice("KLCXKJ-Water", "AA:BB:CC:DD:EE:01", -55).signalStrength)
        assertEquals(BleSignalStrength.STRONG, NearbyBleDevice("KLCXKJ-Water", "AA:BB:CC:DD:EE:01", -70).signalStrength)
        assertEquals(BleSignalStrength.MEDIUM, NearbyBleDevice("KLCXKJ-Water", "AA:BB:CC:DD:EE:01", -71).signalStrength)
        assertEquals(BleSignalStrength.MEDIUM, NearbyBleDevice("KLCXKJ-Water", "AA:BB:CC:DD:EE:01", -78).signalStrength)
        assertEquals(BleSignalStrength.MEDIUM, NearbyBleDevice("KLCXKJ-Water", "AA:BB:CC:DD:EE:01", -85).signalStrength)
        assertEquals(BleSignalStrength.WEAK, NearbyBleDevice("KLCXKJ-Water", "AA:BB:CC:DD:EE:01", -86).signalStrength)
    }

    @Test
    fun `nearby devices sort strongest first and repeated advertisements refresh rssi`() {
        val weak = NearbyBleDevice("KLCXKJ-Water", "AA:BB:CC:DD:EE:03", -82)
        val strong = NearbyBleDevice("KLCXKJ-Water", "AA:BB:CC:DD:EE:01", -52)
        val medium = NearbyBleDevice("KLCXKJ-Water", "AA:BB:CC:DD:EE:02", -68)
        val sorted = sortNearbyBleDevices(listOf(weak, strong, medium))
        assertEquals(listOf(-52, -68, -82), sorted.map { it.rssi })
        assertEquals("AABBCCDDEE01", sorted.first().normalizedMac)

        val refreshed = mergeNearbyBleDevice(
            existing = sorted,
            incoming = weak.copy(rssi = -48),
        )
        assertEquals(3, refreshed.size)
        assertEquals(-48, refreshed.first { it.normalizedMac == "AABBCCDDEE03" }.rssi)
        // No live reordering while scanning; sort once when scan completes.
        assertEquals("AABBCCDDEE01", refreshed.first().normalizedMac)
        val finalOrder = sortNearbyBleDevices(refreshed)
        assertEquals("AABBCCDDEE03", finalOrder.first().normalizedMac)
        assertTrue(finalOrder.zipWithNext().all { (a, b) -> a.rssi >= b.rssi })
        // Small jitter <= 5 dBm is ignored to avoid noise churn.
        val jitter = mergeNearbyBleDevice(finalOrder, weak.copy(rssi = -44))
        assertEquals(-48, jitter.first { it.normalizedMac == "AABBCCDDEE03" }.rssi)
    }
}
