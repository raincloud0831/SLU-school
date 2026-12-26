package com.slu.campus.online

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

data class StopWaterOutcome(
    val closedConfirmed: Boolean,
    val consume: QzxyConsumeResult? = null,
)

data class WasherSnapshot(
    val ownStatus: WasherStatus,
    val lastOrder: WasherLastOrder? = null,
) {
    val ownRunning: Boolean get() = ownStatus.isRunning
    val othersRunning: Boolean
        get() = !ownStatus.isRunning && (ownStatus.isOtherRunning || lastOrder?.isRunning == true)
}

data class HairdryerSnapshot(
    val order: HairdryerOrder? = null,
    val completedConsume: QzxyConsumeResult? = null,
    val message: String? = null,
    val occupiedByOthers: Boolean = false,
    val ownershipUncertain: Boolean = false,
)

data class HairdryerStartOutcome(
    val orderNo: String,
    val status: QzxyDownRateResult? = null,
    val confirmed: Boolean,
)

sealed interface WasherStartOutcome {
    data class Started(
        val orderKey: String,
        val status: WasherStatus?,
        val confirmed: Boolean,
    ) : WasherStartOutcome

    data class OccupiedByOthers(val message: String) : WasherStartOutcome
}

/**
 * Multi-step Quzhi flows with explicit confirmation. The vendor's write APIs
 * (open/close valve, start washer) are asynchronous; these helpers poll the
 * matching read endpoints instead of assuming "HTTP 200 = success".
 */
object QzxyController {

    suspend fun startWaterAndConfirm(
        remote: QzxyRemote,
        session: QzxySession,
        snCode: String,
        attempts: Int = 6,
        delayMs: Long = 800,
    ): QzxyDownRateResult {
        remote.startWater(session, snCode)
        repeat(attempts) { index ->
            if (index > 0 && delayMs > 0) delay(delayMs)
            val result = remote.queryDownRateResult(session, snCode)
            if (result?.orderNo != null) return result
        }
        // Fallback: some schools do not expose downRateResult, but queryUsing already knows the order.
        val using = remote.queryUsing(session, snCode)
        if (using?.orderNo != null && using.isOwner == true) {
            return QzxyDownRateResult(
                orderNo = using.orderNo,
                state = using.state,
                preDeductMoneyRaw = using.preDeductMoneyRaw,
                deviceSnCode = using.snCode,
            )
        }
        throw OnlineException("开阀结果尚未确认，请刷新设备状态后再决定是否重试，避免重复下单")
    }

    suspend fun stopAndSettle(
        remote: QzxyRemote,
        session: QzxySession,
        snCode: String,
        orderNo: String,
        verifyAttempts: Int = 9,
        settleAttempts: Int = 6,
        delayMs: Long = 1000,
    ): StopWaterOutcome {
        try {
            remote.closeOrder(session, snCode, orderNo)
        } catch (e: CancellationException) {
            throw e
        } catch (e: OnlineException) {
            if (e.sessionExpired) throw e
        } catch (_: Throwable) {
            // Best-effort close; verifyAttempts below checks whether the valve actually closed.
        }

        var closed = false
        for (index in 0 until verifyAttempts) {
            if (index > 0 && delayMs > 0) delay(delayMs)
            try {
                val using = remote.queryUsing(session, snCode)
                if (using == null || using.orderNo == null || using.orderNo != orderNo) {
                    closed = true
                    break
                }
            } catch (e: OnlineException) {
                if (e.sessionExpired) throw e
                // Network/read failure: keep the current order and retry on the next round.
            }
        }
        if (!closed) return StopWaterOutcome(closedConfirmed = false)

        val lastResult = QzxySettlement.awaitConsumeResult(
            remote = remote,
            session = session,
            snCode = snCode,
            orderNo = orderNo,
            attempts = settleAttempts,
            delayMs = delayMs,
        )
        return StopWaterOutcome(closedConfirmed = true, consume = lastResult)
    }

    suspend fun refreshWasher(
        remote: QzxyRemote,
        session: QzxySession,
        device: QzxyDeviceInfo,
    ): WasherSnapshot {
        val status = remote.washerStatus(session, device)
        val lastOrder = try {
            remote.lastOrderByMac(session, device)
        } catch (e: OnlineException) {
            if (e.sessionExpired) throw e
            null
        }
        val activeStatus = status.takeIf {
            it.looksActive && it.liquidOrderStatus != 1 && it.liquidOrderStatus != 2
        }
        if (activeStatus == null) return WasherSnapshot(ownStatus = status, lastOrder = lastOrder)

        val runningOrder = lastOrder?.takeIf { it.isRunning }
        val foreignStatusAccount = isForeignWasherAccount(activeStatus.accountId, session)
        val foreignOrderAccount = isForeignWasherAccount(runningOrder?.accountId.orEmpty(), session)
        val differentRunningOrder = runningOrder != null &&
            activeStatus.orderKey.isNotBlank() &&
            runningOrder.orderKey.isNotBlank() &&
            runningOrder.orderKey != activeStatus.orderKey
        val belongsToOther = !activeStatus.isOwner ||
            foreignStatusAccount ||
            foreignOrderAccount ||
            differentRunningOrder
        if (belongsToOther) {
            // washer/status is authoritative that the machine is occupied by another account.
            // Its data often omits orderNo/modeName, and lastOrder/byMac may omit
            // liquidOrderStatus (null) for the currently running device order. In that case
            // promote the latest device order to running instead of letting the missing field
            // fall back to "finished" and hide the real occupancy behind an idle badge.
            val otherOrder = runningOrder
                ?: lastOrder?.takeIf { it.orderKey.isNotBlank() }?.copy(liquidOrderStatus = 0)
                ?: WasherLastOrder(
                    orderKey = activeStatus.orderKey.ifBlank { "占用中" },
                    typeName = activeStatus.modeName,
                    modeTimeSeconds = activeStatus.modeTimeSeconds,
                    liquidOrderStatus = 0,
                    liquidOrderStatusDisplay = activeStatus.statusDisplay,
                    accountId = activeStatus.accountId.takeIf { it.isNotBlank() },
                )
            return WasherSnapshot(
                ownStatus = activeStatus.copy(isOwner = false),
                lastOrder = otherOrder,
            )
        }
        return WasherSnapshot(ownStatus = activeStatus, lastOrder = null)
    }

    private fun isForeignWasherAccount(raw: String, session: QzxySession): Boolean {
        val account = raw.trim()
        if (account.isBlank()) return false
        val own = listOf(session.accountId, session.userId, session.telephone)
            .map { it.trim() }
            .filter { it.isNotBlank() }
        if (own.isEmpty()) return false
        return own.none { it == account }
    }

    suspend fun startWasherAndConfirm(
        remote: QzxyRemote,
        session: QzxySession,
        device: QzxyDeviceInfo,
        mode: WasherMode,
        attempts: Int = 5,
        delayMs: Long = 800,
    ): WasherStartOutcome {
        val response = remote.startWasher(session, device, mode.modeId)
        if (response.occupied && response.data?.isOwner == false) {
            return WasherStartOutcome.OccupiedByOthers(response.message ?: "该设备正在被他人使用")
        }
        var latest: WasherStatus? = null
        repeat(attempts) { index ->
            if (index > 0 && delayMs > 0) delay(delayMs)
            try {
                val status = remote.washerStatus(session, device)
                latest = status
                if (status.looksActive) {
                    return WasherStartOutcome.Started(
                        orderKey = response.data?.orderKey?.takeIf { it.isNotBlank() } ?: status.orderKey,
                        status = status,
                        confirmed = true,
                    )
                }
            } catch (e: OnlineException) {
                if (e.sessionExpired) throw e
            }
        }
        if (response.occupied) {
            throw OnlineException("设备显示被占用，但未获取到订单状态，请稍后刷新")
        }
        return WasherStartOutcome.Started(
            orderKey = response.data?.orderKey.orEmpty(),
            status = latest,
            confirmed = latest?.looksActive == true,
        )
    }

    /**
     * Hairdryer start uses the same /downRate/modeOrder endpoint but no order number is
     * returned by the write call; downRateResult is polled to confirm it and obtain orderNo.
     */
    suspend fun startHairdryerAndConfirm(
        remote: QzxyRemote,
        session: QzxySession,
        device: QzxyDeviceInfo,
        mode: WasherMode,
        attempts: Int = 6,
        delayMs: Long = 800,
    ): HairdryerStartOutcome {
        val response = remote.startWasher(session, device, mode.modeId)
        if (response.occupied && response.data?.isOwner == false) {
            throw OnlineException(response.message ?: "该吹风机正在被他人使用")
        }
        var latest: QzxyDownRateResult? = null
        repeat(attempts) { index ->
            if (index > 0 && delayMs > 0) delay(delayMs)
            try {
                val result = remote.queryDownRateResult(session, device.snCode)
                latest = result
                if (result?.orderNo != null) {
                    return HairdryerStartOutcome(
                        orderNo = result.orderNo,
                        status = result,
                        confirmed = true,
                    )
                }
            } catch (e: OnlineException) {
                if (e.sessionExpired) throw e
                // "网络通讯慢" / transient read failures: retry briefly, never re-submit the order.
            }
        }
        return HairdryerStartOutcome(
            orderNo = response.data?.orderKey.orEmpty().ifBlank { latest?.orderNo.orEmpty() },
            status = latest,
            confirmed = false,
        )
    }

    /**
     * Hairdryer does not reliably expose query/rateOrder/using; use downRateResult + consumeResult.
     * A non-null consumeResult for the order means it has been settled and is no longer active.
     */
    suspend fun refreshHairdryer(
        remote: QzxyRemote,
        session: QzxySession,
        device: QzxyDeviceInfo,
        existing: HairdryerOrder? = null,
        nowMs: Long = System.currentTimeMillis(),
    ): HairdryerSnapshot {
        var down: QzxyDownRateResult? = null
        try {
            down = remote.queryDownRateResult(session, device.snCode)
        } catch (e: OnlineException) {
            if (e.sessionExpired) throw e
        }
        var using: QzxyUsingOrder? = null
        if (down?.orderNo == null) {
            try {
                using = remote.queryUsing(session, device.snCode)
            } catch (e: OnlineException) {
                if (e.sessionExpired) throw e
            }
        }
        val downOrderNo = down?.orderNo?.takeIf { it.isNotBlank() }
        val downDeviceMatches = down == null || down.deviceSnCode.isNullOrBlank() || down.deviceSnCode == device.snCode
        val usingOrderNo = using?.orderNo?.takeIf { it.isNotBlank() }
        val usingDeviceMatches = using == null || using.snCode.isNullOrBlank() || using.snCode == device.snCode
        if (downOrderNo == null && using != null) {
            if (using.isOwner == false) {
                return HairdryerSnapshot(
                    order = null,
                    occupiedByOthers = true,
                    message = "该吹风机正在被他人使用",
                )
            }
            if (using.isOwner != true || !usingDeviceMatches) {
                return HairdryerSnapshot(
                    order = null,
                    ownershipUncertain = true,
                    message = "吹风机使用中，订单归属待确认，请稍后刷新",
                )
            }
        }
        val orderNo = when {
            downOrderNo != null && downDeviceMatches -> downOrderNo
            downOrderNo != null -> return HairdryerSnapshot(
                order = null,
                ownershipUncertain = true,
                message = "返回订单与当前设备不一致，请刷新核对",
            )
            usingOrderNo != null && using.isOwner == true && usingDeviceMatches -> usingOrderNo
            else -> null
        }
        if (orderNo == null) return HairdryerSnapshot()
        val consume = try {
            remote.consumeResult(session, device.snCode, orderNo)
        } catch (e: OnlineException) {
            if (e.sessionExpired) throw e
            null
        }
        if (consume != null) {
            return HairdryerSnapshot(order = null, completedConsume = consume)
        }
        val kept = existing?.takeIf {
            it.orderNo == orderNo && it.isOwner &&
                (it.deviceSnCode.isBlank() || it.deviceSnCode == device.snCode)
        }
        val order = kept?.copy(confirmed = true, isOwner = true, deviceSnCode = device.snCode) ?: HairdryerOrder(
            orderNo = orderNo,
            modeName = down?.modeName?.takeIf { it.isNotBlank() }
                ?: existing?.modeName?.takeIf { it.isNotBlank() }
                ?: "吹风机套餐",
            startedAtMs = null,
            refreshedAtMs = nowMs,
            confirmed = true,
            isOwner = true,
            deviceSnCode = device.snCode,
        )
        return HairdryerSnapshot(order = order)
    }

    /**
     * Sends closeOrder and polls consumeResult as the stop/settlement confirmation. The
     * shower-oriented query/rateOrder/using may stay null for hairdryers and is not used here.
     */
    suspend fun stopHairdryerAndConfirm(
        remote: QzxyRemote,
        session: QzxySession,
        device: QzxyDeviceInfo,
        orderNo: String,
        settleAttempts: Int = 8,
        delayMs: Long = 1000,
    ): StopWaterOutcome {
        if (orderNo.isNotBlank()) {
            try {
                remote.closeOrder(session, device.snCode, orderNo)
            } catch (e: CancellationException) {
                throw e
            } catch (e: OnlineException) {
                if (e.sessionExpired) throw e
            } catch (_: Throwable) {
                // Best-effort close; consumeResult polling confirms stop and settlement.
            }
        }
        for (index in 0 until settleAttempts) {
            if (index > 0 && delayMs > 0) delay(delayMs)
            try {
                val result = remote.consumeResult(session, device.snCode, orderNo)
                if (result != null) return StopWaterOutcome(closedConfirmed = true, consume = result)
            } catch (e: OnlineException) {
                if (e.sessionExpired) throw e
            }
        }
        return StopWaterOutcome(closedConfirmed = false)
    }
}
