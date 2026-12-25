package com.slu.campus.online.ble

/** Human-facing RSSI buckets; thresholds follow common BLE proximity guidelines. */
enum class BleSignalStrength(val label: String, val bars: Int) {
    STRONG("信号强", 3),
    MEDIUM("信号中等", 2),
    WEAK("信号弱", 1),
}

data class NearbyBleDevice(
    val name: String,
    val macAddress: String,
    val rssi: Int,
) {
    val normalizedMac: String get() = MacFormat.normalize(macAddress) ?: macAddress.trim().uppercase()

    val displayName: String
        get() = if (name.contains("KLCXKJ-Water", ignoreCase = true)) "校园热水器" else name.ifBlank { "校园热水器" }

    val signalStrength: BleSignalStrength
        get() = when {
            rssi >= -70 -> BleSignalStrength.STRONG
            rssi >= -85 -> BleSignalStrength.MEDIUM
            else -> BleSignalStrength.WEAK
        }
}

/** Strongest signal first; equal RSSI falls back to MAC for deterministic rendering. */
fun sortNearbyBleDevices(devices: List<NearbyBleDevice>): List<NearbyBleDevice> =
    devices.sortedWith(
        compareByDescending<NearbyBleDevice> { it.rssi }.thenBy { it.normalizedMac },
    )

/**
 * Keeps one row per MAC while refreshing meaningful RSSI changes (matching LinYu's >5 dBm
 * hysteresis). Deliberately does not reorder during a scan: live RSSI jitter would move rows
 * while the user is about to tap them. Sort once with [sortNearbyBleDevices] when scan ends.
 */
fun mergeNearbyBleDevice(
    existing: List<NearbyBleDevice>,
    incoming: NearbyBleDevice,
): List<NearbyBleDevice> {
    val mac = incoming.normalizedMac
    val index = existing.indexOfFirst { it.normalizedMac == mac }
    if (index < 0) return existing + incoming
    val previous = existing[index]
    if (kotlin.math.abs(previous.rssi - incoming.rssi) <= 5) return existing
    return existing.toMutableList().also { it[index] = previous.copy(rssi = incoming.rssi) }
}
