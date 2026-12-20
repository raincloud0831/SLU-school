package com.slu.campus.online

/**
 * Quzhi QR payloads have the official shape `KLCXKJ-Water,<type>,<12-hex MAC>`
 * (the middle field is not used to infer the device type; the server device-info
 * response is authoritative). Manual entry also accepts a plain MAC with optional
 * colons or dashes.
 */
fun parseQzxyQrCode(raw: String): String? {
    val fields = raw.trim().removePrefix("\uFEFF").split(',').map { it.trim() }
    if (fields.size < 3) return null
    if (!fields.first().equals("KLCXKJ-Water", ignoreCase = true)) return null
    if (fields[1].isBlank()) return null
    return normalizeQzxyMac(fields.last())
}

fun normalizeQzxyMac(raw: String): String? {
    val compact = QzxyDeviceInfo.normalizeMac(raw)
    return compact.takeIf { it.length == 12 && it.all { c -> c in '0'..'9' || c in 'A'..'F' } }
}

fun parseQzxyDeviceCode(raw: String): String? = parseQzxyQrCode(raw) ?: normalizeQzxyMac(raw)
