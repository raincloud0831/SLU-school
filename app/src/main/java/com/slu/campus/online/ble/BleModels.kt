package com.slu.campus.online.ble

import com.slu.campus.online.intOrNull
import com.slu.campus.online.stringOrNull
import org.json.JSONObject

sealed interface BleConnectResult {
    data object Ready : BleConnectResult
    data object NoService : BleConnectResult
    data class Failed(val reason: String) : BleConnectResult
}

interface BleClient {
    val isReady: Boolean
    /** Currently connected BLE MAC (normalized 12-char uppercase), or null if unknown/disconnected. */
    val connectedMac: String? get() = null
    suspend fun connect(mac: String, timeoutMs: Long = 15_000L): BleConnectResult
    fun disconnect()
    suspend fun query(timeoutMs: Long = 8_000L): BleDeviceState?
    suspend fun writeRate(downData: ByteArray, timeoutMs: Long = 8_000L): Boolean
    suspend fun closeValve(timeoutMs: Long = 8_000L): Boolean
    suspend fun collect(timeoutMs: Long = 8_000L): ByteArray?
    suspend fun writeBack(data: ByteArray, timeoutMs: Long = 8_000L): Boolean
}

data class BleDeviceState(
    /** Empty for the short (28-byte) layout. */
    val protocolType: String,
    /** Challenge nonce from the device. Keep its original width (4 or 8 hex chars). */
    val randomNumber: String,
    /** 0 idle, 1 using, 3/6 pending settlement, others unknown. */
    val state: Int,
    val devType: Int,
    val a1: Int,
) {
    val pendingSettlement: Boolean get() = state == 3 || state == 6
    val idle: Boolean get() = state == 0
}

object BleStateParser {
    const val STATE_IDLE = 0
    const val STATE_PENDING_SETTLE = 3
    const val STATE_PENDING_SETTLE_ALT = 6

    fun requestData(): ByteArray = byteArrayOf(0)

    fun parse(payload: ByteArray): BleDeviceState? {
        if (payload.isEmpty() || (payload[0].toInt() and 0xFF) != 0x80) return null
        return when {
            payload.size == 28 -> BleDeviceState(
                protocolType = "",
                randomNumber = BleFrame.toHex(payload.copyOfRange(21, 23)),
                state = payload[19].toInt() and 0xFF,
                devType = payload[23].toInt() and 0xFF,
                a1 = payload[24].toInt() and 0xFF,
            )
            payload.size >= 31 -> BleDeviceState(
                protocolType = String.format("%02X", payload[19].toInt() and 0xFF),
                randomNumber = BleFrame.toHex(payload.copyOfRange(24, 28)),
                state = payload[28].toInt() and 0xFF,
                devType = payload[29].toInt() and 0xFF,
                a1 = payload[30].toInt() and 0xFF,
            )
            else -> null
        }
    }
}

data class BleDownRateData(
    val downData: String? = null,
    val perMoney: String? = null,
    val consumeDate: String? = null,
    val orderNo: String? = null,
    val liquidOrderNo: String? = null,
    val rate: String? = null,
)

fun parseBleDownRateData(json: JSONObject?): BleDownRateData? {
    if (json == null) return null
    return BleDownRateData(
        downData = json.stringOrNull("downData"),
        perMoney = json.stringOrNull("perMoney"),
        consumeDate = json.stringOrNull("consumeDate"),
        orderNo = json.stringOrNull("orderNo"),
        liquidOrderNo = json.stringOrNull("liquidOrderNo"),
        rate = json.stringOrNull("rate"),
    )
}

data class BleUploadResult(
    val clData: String? = null,
    val upMoneyRaw: Int? = null,
    val upLeadMoneyRaw: Int? = null,
    val perMoneyRaw: Int? = null,
    val fishTime: String? = null,
    val accepted: Boolean = true,
    val errorCode: Int = 0,
    val message: String? = null,
)

fun parseBleUploadResult(json: JSONObject?, accepted: Boolean = true, errorCode: Int = 0, message: String? = null): BleUploadResult {
    if (json == null) return BleUploadResult(accepted = accepted, errorCode = errorCode, message = message)
    return BleUploadResult(
        clData = json.stringOrNull("clData"),
        upMoneyRaw = json.intOrNull("upMoney") ?: json.intOrNull("consumeMoney"),
        upLeadMoneyRaw = json.intOrNull("upLeadMoney") ?: json.intOrNull("preDeductMoneyAfter"),
        perMoneyRaw = json.intOrNull("perMoney") ?: json.intOrNull("preDeductMoney"),
        fishTime = json.stringOrNull("fishTime") ?: json.stringOrNull("consumeTime"),
        accepted = accepted,
        errorCode = errorCode,
        message = message,
    )
}

/** Active Bluetooth session persisted until close + settlement completes. */
data class BleStoredSession(
    val snCode: String,
    /** Connection (broadcast) address with no colons, uppercase. */
    val mac: String,
    val protocolType: String,
    val randomNumber: String,
    val consumeDate: String,
    val orderNo: String,
    val startedAtMs: Long = 0L,
)
