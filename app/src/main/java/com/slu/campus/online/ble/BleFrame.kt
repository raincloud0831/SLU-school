package com.slu.campus.online.ble

/**
 * Wire protocol for Quzhi KLCXKJ Bluetooth water meters. A frame is sent as
 * `#` + uppercase hex of the binary frame + `\n`. The binary frame is
 * `60 00 (len+3) 80 cmd 00 data... crc 16` where crc = (sum(data) + 0x80 + cmd) % 256.
 *
 * Protocol facts come from the MIT-licensed LinYu and Muguang client notes.
 */
object BleFrame {
    const val HEAD = 0x60
    const val TAIL = 0x16
    const val WIRE_START = 0x23
    const val WIRE_END = 0x0A
    private const val FLAG = 0x80
    private const val HEX = "0123456789ABCDEF"

    fun build(cmd: Int, data: ByteArray = ByteArray(0)): ByteArray {
        val length = data.size + 3
        val frame = ByteArray(data.size + 8)
        frame[0] = HEAD.toByte()
        frame[1] = 0
        frame[2] = length.toByte()
        frame[3] = FLAG.toByte()
        frame[4] = cmd.toByte()
        frame[5] = 0
        System.arraycopy(data, 0, frame, 6, data.size)
        var sum = 0
        for (b in data) sum += b.toInt() and 0xFF
        frame[6 + data.size] = ((sum + FLAG + cmd) % 256).toByte()
        frame[7 + data.size] = TAIL.toByte()
        return frame
    }

    fun toWire(frame: ByteArray): ByteArray {
        val hex = toHex(frame).toByteArray(Charsets.US_ASCII)
        val out = ByteArray(hex.size + 2)
        out[0] = WIRE_START.toByte()
        System.arraycopy(hex, 0, out, 1, hex.size)
        out[out.size - 1] = WIRE_END.toByte()
        return out
    }

    fun cmdToWire(cmd: Int, data: ByteArray = ByteArray(0)): ByteArray = toWire(build(cmd, data))

    fun parseWire(wire: ByteArray): ByteArray? {
        if (wire.isEmpty() || (wire.last().toInt() and 0xFF) != WIRE_END) return null
        val start = if ((wire[0].toInt() and 0xFF) == WIRE_START) 1 else 0
        val hexLen = wire.size - start - 1
        if (hexLen <= 0 || hexLen % 2 != 0) return null
        val frame = fromHex(String(wire, start, hexLen, Charsets.US_ASCII)) ?: return null
        return frame.takeIf(::verify)
    }

    fun verify(frame: ByteArray): Boolean {
        if (frame.size < 8) return false
        if ((frame[0].toInt() and 0xFF) != HEAD) return false
        val len = frame[2].toInt() and 0xFF
        if (frame.size != len + 5) return false
        if ((frame.last().toInt() and 0xFF) != TAIL) return false
        val dataLen = len - 3
        if (dataLen < 0) return false
        var sum = 0
        for (i in 0 until dataLen) sum += frame[6 + i].toInt() and 0xFF
        val expected = (sum + (frame[3].toInt() and 0xFF) + (frame[4].toInt() and 0xFF)) % 256
        return (frame[frame.size - 2].toInt() and 0xFF) == expected
    }

    fun payloadOf(frame: ByteArray): ByteArray? {
        if (!verify(frame)) return null
        val dataLen = (frame[2].toInt() and 0xFF) - 3
        if (dataLen < 0) return null
        return frame.copyOfRange(6, 6 + dataLen)
    }

    fun cmdOf(frame: ByteArray): Int = frame[4].toInt() and 0xFF

    fun toHex(bytes: ByteArray): String {
        val sb = StringBuilder(bytes.size * 2)
        for (b in bytes) {
            val v = b.toInt() and 0xFF
            sb.append(HEX[v shr 4]).append(HEX[v and 0x0F])
        }
        return sb.toString()
    }

    fun fromHex(hex: String): ByteArray? {
        if (hex.isEmpty() || hex.length % 2 != 0) return null
        val out = ByteArray(hex.length / 2)
        for (i in out.indices) {
            val hi = hexVal(hex[i * 2]) ?: return null
            val lo = hexVal(hex[i * 2 + 1]) ?: return null
            out[i] = ((hi shl 4) or lo).toByte()
        }
        return out
    }

    private fun hexVal(c: Char): Int? = when (c) {
        in '0'..'9' -> c - '0'
        in 'a'..'f' -> c - 'a' + 10
        in 'A'..'F' -> c - 'A' + 10
        else -> null
    }
}
