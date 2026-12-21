package com.slu.campus.online.ble

import com.slu.campus.online.OnlineException
import com.slu.campus.online.QzxyDeviceInfo
import com.slu.campus.online.QzxyRemote
import com.slu.campus.online.QzxySession
import com.slu.campus.online.userMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

sealed interface BleOpenOutcome {
    data class Opened(val session: BleStoredSession) : BleOpenOutcome
    data class Resumed(val session: BleStoredSession) : BleOpenOutcome
    data class Recovered(val message: String) : BleOpenOutcome
    data class Failed(val message: String) : BleOpenOutcome
    data class Unconfirmed(val message: String, val session: BleStoredSession) : BleOpenOutcome
    data class NotBleDevice(val message: String) : BleOpenOutcome
}

sealed interface BleSettleOutcome {
    data class Completed(
        val rawUpMoney: Int?,
        val writeBackConfirmed: Boolean = true,
    ) : BleSettleOutcome
    data class PartialSettlement(val message: String) : BleSettleOutcome
    data class CloseFailed(val message: String) : BleSettleOutcome
}

sealed interface BleRefreshOutcome {
    data object Idle : BleRefreshOutcome
    data class InUse(val session: BleStoredSession) : BleRefreshOutcome
    data object OccupiedByOthers : BleRefreshOutcome
    data class SettledPending(val message: String) : BleRefreshOutcome
    data class NotBleDevice(val message: String) : BleRefreshOutcome
    data class Failed(val message: String) : BleRefreshOutcome
}

/**
 * Orchestrates the Bluetooth water-meter flow that runs on the phone as the gateway:
 *
 * open: connect -> query state (randomNumber/protocolType from device) ->
 *       server rateOrder -> write 0x21 rate packet -> opened
 * close: 0x22 close -> reconnect -> query -> 0x85 collect -> server upload -> 0x86 write-back
 *
 * The rate packet and write-back blob are always produced by the server; nothing is fabricated
 * locally. A close that cannot be confirmed never reports success, and a failed settlement is
 * reported to the server so the pre-deduction is released.
 */
object BleShowerController {
    private const val XF_MODEL = "0"
    private const val ACK_OK = 0x80
    private const val CONSUMPTION_MIN_BYTES = 42

    fun connectionMac(device: QzxyDeviceInfo): String {
        val real = device.realMac?.takeIf { it.isNotBlank() }?.let(MacFormat::normalize)
        return real ?: MacFormat.connectAddressFor(device.macAddress)
    }

    private suspend fun connectIfNeeded(ble: BleClient, mac: String): BleConnectResult {
        val target = MacFormat.normalize(mac) ?: mac
        if (ble.isReady && (ble.connectedMac == null || ble.connectedMac == target)) {
            return BleConnectResult.Ready
        }
        return ble.connect(mac)
    }

    suspend fun refresh(
        ble: BleClient,
        remote: QzxyRemote,
        device: QzxyDeviceInfo,
        session: QzxySession,
        stored: BleStoredSession?,
    ): BleRefreshOutcome {
        when (val connect = connectIfNeeded(ble, connectionMac(device))) {
            BleConnectResult.Ready -> Unit
            BleConnectResult.NoService -> return BleRefreshOutcome.NotBleDevice("这台设备不支持蓝牙控制")
            is BleConnectResult.Failed -> return BleRefreshOutcome.Failed(connect.reason)
        }
        val state = ble.query()
        if (state == null) {
            ble.disconnect()
            return BleRefreshOutcome.Failed("设备无响应，请靠近后重试")
        }
        if (state.pendingSettlement) {
            val settle = settlePending(ble, remote, state, session)
            ble.disconnect()
            return if (settle is BleSettleOutcome.Completed) {
                BleRefreshOutcome.SettledPending("已结清上一笔遗留账单，请重新点击开阀")
            } else {
                BleRefreshOutcome.Failed("设备有未结算记录，自动补结算失败，请稍后重试")
            }
        }
        if (!state.idle) {
            return if (stored != null && stored.snCode == device.snCode) {
                BleRefreshOutcome.InUse(
                    stored.copy(
                        protocolType = state.protocolType.ifBlank { stored.protocolType },
                        randomNumber = state.randomNumber.ifBlank { stored.randomNumber },
                    ),
                )
            } else {
                ble.disconnect()
                BleRefreshOutcome.OccupiedByOthers
            }
        }
        // Idle: keep the connection ready so start does not need another connect.
        return BleRefreshOutcome.Idle
    }

    suspend fun openValve(
        ble: BleClient,
        remote: QzxyRemote,
        device: QzxyDeviceInfo,
        session: QzxySession,
        stored: BleStoredSession?,
    ): BleOpenOutcome {
        if (session.loginCode.isBlank() || session.telephone.isBlank()) {
            return BleOpenOutcome.Failed("登录信息不完整，请重新登录")
        }
        when (val connect = connectIfNeeded(ble, connectionMac(device))) {
            BleConnectResult.Ready -> Unit
            BleConnectResult.NoService -> return BleOpenOutcome.NotBleDevice("这台设备不支持蓝牙控制")
            is BleConnectResult.Failed -> return BleOpenOutcome.Failed(connect.reason)
        }
        val state = ble.query()
        if (state == null) {
            ble.disconnect()
            return BleOpenOutcome.Failed("设备无响应，请靠近后重试")
        }
        if (state.pendingSettlement) {
            val settle = settlePending(ble, remote, state, session)
            ble.disconnect()
            return if (settle is BleSettleOutcome.Completed) {
                BleOpenOutcome.Recovered("已结清上一笔遗留账单，请重新点击开阀")
            } else {
                BleOpenOutcome.Failed("设备有未结算记录，自动补结算失败，请稍后重试")
            }
        }
        if (!state.idle) {
            return if (stored != null && stored.snCode == device.snCode) {
                BleOpenOutcome.Resumed(stored)
            } else {
                ble.disconnect()
                BleOpenOutcome.Failed("设备正在使用中，请稍后重试")
            }
        }
        val signature = BleSignBuilder.signRateOrder(
            loginCode = session.loginCode,
            telephone = session.telephone,
            deviceId = device.deviceId.toString(),
            xfModel = XF_MODEL,
            randomNumber = state.randomNumber,
        ) ?: return BleOpenOutcome.Failed("签名失败，请重新登录后重试")
        val rate = try {
            remote.bluetoothRateOrder(session, device, state, XF_MODEL, signature)
        } catch (e: CancellationException) {
            ble.disconnect()
            throw e
        } catch (e: OnlineException) {
            ble.disconnect()
            if (e.sessionExpired) throw e
            return BleOpenOutcome.Failed(e.userMessage("服务端未下发费率"))
        } catch (e: Throwable) {
            ble.disconnect()
            return BleOpenOutcome.Failed(e.userMessage("服务端未下发费率"))
        }
        val downBytes = BleFrame.fromHex(rate?.downData.orEmpty())
        if (downBytes == null || downBytes.isEmpty()) {
            ble.disconnect()
            return BleOpenOutcome.Failed("服务端费率数据无效，已停止启动")
        }
        val written = ble.writeRate(downBytes)
        val newSession = BleStoredSession(
            snCode = device.snCode,
            mac = connectionMac(device),
            protocolType = state.protocolType,
            randomNumber = state.randomNumber,
            consumeDate = rate?.consumeDate.orEmpty(),
            orderNo = rate?.orderNo.orEmpty().ifEmpty { rate?.liquidOrderNo.orEmpty() },
            startedAtMs = System.currentTimeMillis(),
        )
        return if (written) {
            BleOpenOutcome.Opened(newSession)
        } else {
            ble.disconnect()
            BleOpenOutcome.Unconfirmed(
                message = "费率包已发送但设备未确认，请确认水流状态后决定是否重试",
                session = newSession,
            )
        }
    }

    suspend fun closeAndSettle(
        ble: BleClient,
        remote: QzxyRemote,
        session: BleStoredSession,
        auth: QzxySession,
    ): BleSettleOutcome {
        when (val connect = connectIfNeeded(ble, session.mac)) {
            BleConnectResult.Ready -> Unit
            BleConnectResult.NoService -> return BleSettleOutcome.CloseFailed("这台设备不支持蓝牙控制")
            is BleConnectResult.Failed -> return BleSettleOutcome.CloseFailed("无法连接设备：${connect.reason}")
        }
        if (!ble.closeValve()) {
            reportFail(ble, remote, auth, session)
            return BleSettleOutcome.CloseFailed("关闭设备未确认，请靠近设备后重试")
        }
        // The vendor accepts consumption data more reliably after a fresh connection.
        ble.disconnect()
        var reconnected = false
        for (attempt in 0 until 2) {
            if (attempt > 0) delay(500)
            if (ble.connect(session.mac) is BleConnectResult.Ready) {
                reconnected = true
                break
            }
        }
        if (!reconnected) {
            return BleSettleOutcome.PartialSettlement("设备已关闭，但结算未完成，下次连接会自动结清")
        }
        val state = ble.query()
        if (state == null) {
            return BleSettleOutcome.PartialSettlement("设备已关闭，但读取状态失败，下次连接会自动结清")
        }
        val settled = settlePending(ble, remote, state, auth)
        if (settled !is BleSettleOutcome.Completed) {
            reportFail(ble, remote, auth, session)
        }
        return settled
    }

    private suspend fun settlePending(
        ble: BleClient,
        remote: QzxyRemote,
        state: BleDeviceState,
        auth: QzxySession,
    ): BleSettleOutcome {
        val payload = ble.collect()
        if (payload == null || payload.isEmpty()) {
            return BleSettleOutcome.PartialSettlement("未能读取消费数据")
        }
        if (payload.size < CONSUMPTION_MIN_BYTES || (payload[0].toInt() and 0xFF) != ACK_OK) {
            return BleSettleOutcome.PartialSettlement("设备返回的消费数据无效，请靠近后重试")
        }
        val xfData = BleFrame.toHex(payload).lowercase()
        val signature = BleSignBuilder.signUpload(auth.loginCode, auth.telephone, xfData)
            ?: return BleSettleOutcome.PartialSettlement("结算签名失败，请重新登录后重试")
        val result = try {
            remote.bluetoothUploadData(
                session = auth,
                protocolType = state.protocolType,
                randomNumber = state.randomNumber.lowercase(),
                xfData = xfData,
                signature = signature,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: OnlineException) {
            if (e.sessionExpired) throw e
            return BleSettleOutcome.PartialSettlement(e.userMessage("上传消费数据失败"))
        } catch (e: Throwable) {
            return BleSettleOutcome.PartialSettlement(e.userMessage("上传消费数据失败"))
        }
        if (!result.accepted) {
            return BleSettleOutcome.PartialSettlement(result.message ?: "结算上传被拒绝，请稍后重试")
        }
        val writeBackHex = KlcxkjCrypto.extractWriteBackHex(result.clData)
        val writeBack = writeBackHex?.let(BleFrame::fromHex)
        val writeBackConfirmed = if (writeBack != null && writeBack.isNotEmpty()) {
            ble.writeBack(writeBack)
        } else {
            true
        }
        return BleSettleOutcome.Completed(result.upMoneyRaw, writeBackConfirmed = writeBackConfirmed)
    }

    private suspend fun reportFail(
        ble: BleClient,
        remote: QzxyRemote,
        auth: QzxySession,
        session: BleStoredSession,
    ) {
        if (session.consumeDate.isBlank()) return
        val signature = BleSignBuilder.signFail(auth.loginCode, auth.telephone, session.consumeDate) ?: return
        try {
            remote.bluetoothFailOrder(auth, session.consumeDate, signature)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            // Best-effort failure notification.
        }
    }
}
