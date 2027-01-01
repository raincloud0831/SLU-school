package com.slu.campus.online

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException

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
    val occupiedUntilMs: Long? = null,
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

    data class OccupiedByOthers(val message: String, val snapshot: WasherSnapshot? = null) : WasherStartOutcome
}

/**
 * Multi-step Quzhi flows with explicit confirmation. The vendor's write APIs
 * (open/close valve, start washer) are asynchronous; these helpers poll the
 * matching read endpoints instead of assuming "HTTP 200 = success".
 */
object QzxyController {

    private fun verifyDevice(returned: String?, expected: String) {
        if (!returned.isNullOrBlank() && returned != expected) {
            throw OnlineException("返回订单与当前设备不一致，请刷新核对，勿重复下单")
        }
    }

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
            val result = try {
                remote.queryDownRateResult(session, snCode)
            } catch (e: OnlineException) {
                if (e.stopsDeviceReads) throw e
                return@repeat
            }
            if (result?.isOwner == false) throw OnlineException("设备正在被他人使用")
            if (!result?.orderNo.isNullOrBlank()) {
                verifyDevice(result.deviceSnCode, snCode)
                return result
            }
        }
        // Fallback: some schools do not expose downRateResult, but queryUsing already knows the order.
        val using = remote.queryUsing(session, snCode)
        if (using?.isOwner == true && !using.orderNo.isNullOrBlank()) {
            verifyDevice(using.snCode, snCode)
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
                verifyDevice(using?.snCode, snCode)
                if (using == null || (!using.orderNo.isNullOrBlank() && using.orderNo != orderNo)) {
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

    private val statusRetryDelaysMs = longArrayOf(800L, 1_600L)

    private val OnlineException.stopsDeviceReads: Boolean
        get() = sessionExpired || code == 401 || code == 403 || code == 429

    // The account endpoint may use timeIds as its primary key alongside liquidOrderNo.
    private fun WasherStatus.matchesOrder(key: String): Boolean =
        key.isNotBlank() && (key == orderKey || key == liquidOrderNo)

    /** Repeat a complete read, never a command or a mixture of different rounds. */
    private suspend fun <T> retryStatus(stillCurrent: () -> Boolean, read: suspend () -> T): T {
        var retry = 0
        while (true) {
            if (!stillCurrent()) throw CancellationException()
            try {
                return read()
            } catch (failure: OnlineException) {
                if (failure.stopsDeviceReads || retry == statusRetryDelaysMs.size) throw failure
                delay(statusRetryDelaysMs[retry++])
            }
        }
    }

    // A successful null (no order) and an unavailable endpoint carry different evidence.
    private suspend fun <T> statusRead(read: suspend () -> T): Result<T> = try {
        withTimeoutOrNull(4_000L) { Result.success(read()) }
            ?: Result.failure(OnlineException("设备状态查询超时"))
    } catch (failure: OnlineException) {
        if (failure.stopsDeviceReads) throw failure
        Result.failure(failure)
    } catch (_: IOException) {
        Result.failure(OnlineException("网络连接失败，无法核实设备状态"))
    }

    suspend fun refreshWater(
        remote: QzxyRemote,
        session: QzxySession,
        snCode: String,
        stillCurrent: () -> Boolean,
    ): QzxyUsingOrder? = retryStatus(stillCurrent) { readWaterOnce(remote, session, snCode) }

    internal suspend fun readWaterOnce(remote: QzxyRemote, session: QzxySession, snCode: String): QzxyUsingOrder? {
        val order = statusRead { remote.queryUsing(session, snCode) }.getOrThrow() ?: return null
        verifyDevice(order.snCode, snCode)
        if (order.isOwner == null || (order.isOwner && order.orderNo.isNullOrBlank())) {
            throw OnlineException("设备订单归属待确认")
        }
        return order
    }

    suspend fun refreshWasher(
        remote: QzxyRemote,
        session: QzxySession,
        device: QzxyDeviceInfo,
        nowMs: Long = System.currentTimeMillis(),
        stillCurrent: () -> Boolean = { true },
    ): WasherSnapshot = retryStatus(stillCurrent) {
        readWasherOnce(remote, session, device, nowMs, stillCurrent)
    }

    internal suspend fun readWasherOnce(
        remote: QzxyRemote,
        session: QzxySession,
        device: QzxyDeviceInfo,
        nowMs: Long = System.currentTimeMillis(),
        stillCurrent: () -> Boolean = { true },
    ): WasherSnapshot {
        if (!stillCurrent()) throw CancellationException()
        val accountRead = statusRead { remote.washerStatus(session, device) }
        if (!stillCurrent()) throw CancellationException()
        val deviceRead = statusRead { remote.lastOrderByMac(session, device) }
        if (!stillCurrent()) throw CancellationException()
        val status = accountRead.getOrElse { failure ->
            // A failed account lookup cannot establish idleness or start a personal timer.
            val order = deviceRead.getOrNull()
            if (order?.isRunning != true || !isForeignWasherAccount(order.accountId.orEmpty(), session)) {
                throw failure
            }
            return WasherSnapshot(WasherStatus(isOwner = false), order)
        }
        val lastOrder = deviceRead.getOrElse { failure ->
            // A current occupation survives a failed secondary read. An empty account response
            // alone only tells us that this student has no order, not that the machine is free.
            if (!status.isRunning && !status.isOtherRunning) throw failure
            null
        }
        // Only compare lifecycle flags for the same order. A completed previous order
        // must not invalidate a new occupation whose detail has not propagated yet.
        if (lastOrder != null && status.matchesOrder(lastOrder.orderKey)) {
            val statusActive = status.isRunning || status.isOtherRunning
            if ((statusActive && lastOrder.isFinished) || (status.liquidOrderStatus in 1..2 && lastOrder.isRunning)) {
                throw OnlineException("同一笔洗衣订单的运行状态不一致")
            }
        }
        if (!status.isRunning && !status.isOtherRunning) {
            if (lastOrder != null && !lastOrder.isRunning && !lastOrder.isFinished) {
                if (!lastOrder.isClearlyHistorical(nowMs)) {
                    throw OnlineException("设备订单状态不明确，请稍后刷新")
                }
                // Both read endpoints succeeded: the status endpoint reports no active use and
                // the only device order has outlived its whole programme plus grace. Keep it as
                // a finished historical record instead of a permanent pending state.
                return WasherSnapshot(ownStatus = status, lastOrder = lastOrder.copy(liquidOrderStatus = 1))
            }
            return WasherSnapshot(ownStatus = status, lastOrder = lastOrder)
        }
        val activeStatus = status
        val runningOrder = lastOrder?.takeIf { it.isRunning }
        val foreignStatusAccount = isForeignWasherAccount(activeStatus.accountId, session)
        val foreignOrderAccount = isForeignWasherAccount(runningOrder?.accountId.orEmpty(), session)
        val differentRunningOrder = runningOrder != null &&
            activeStatus.orderKey.isNotBlank() &&
            runningOrder.orderKey.isNotBlank() &&
            !activeStatus.matchesOrder(runningOrder.orderKey)
        val belongsToOther = !activeStatus.isOwner ||
            foreignStatusAccount ||
            foreignOrderAccount ||
            differentRunningOrder
        if (belongsToOther) {
            // Never repurpose the details of a finished order as the current occupant.
            val otherOrder = runningOrder
                ?: lastOrder?.takeIf { it.liquidOrderStatus == null && it.orderKey.isNotBlank() }
                    ?.copy(liquidOrderStatus = 0)
                ?: WasherLastOrder(
                    orderKey = activeStatus.orderKey,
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
        if (response.data?.isOwner == false || (response.occupied && response.data == null)) {
            return WasherStartOutcome.OccupiedByOthers(
                response.message ?: "该设备正在被他人使用",
                WasherSnapshot(WasherStatus(isOwner = false, orderKey = response.data?.orderKey.orEmpty())),
            )
        }
        val expected = response.data?.orderKey.orEmpty()
        for (index in 0 until attempts) {
            if (index > 0 && delayMs > 0) delay(delayMs)
            try {
                // This loop already owns the order-confirmation retry budget.
                val snapshot = readWasherOnce(remote, session, device)
                val status = snapshot.ownStatus
                if (snapshot.othersRunning) {
                    return WasherStartOutcome.OccupiedByOthers("该设备正在被他人使用", snapshot)
                }
                val matches = expected.isBlank() || status.orderKey.isBlank() || status.matchesOrder(expected)
                if (status.isRunning && matches) {
                    return WasherStartOutcome.Started(
                        orderKey = expected.ifBlank { status.orderKey },
                        status = status,
                        confirmed = true,
                    )
                }
            } catch (e: OnlineException) {
                if (e.sessionExpired) throw e
                if (e.stopsDeviceReads) break
            }
        }
        if (response.occupied) {
            return WasherStartOutcome.OccupiedByOthers(
                "设备显示被占用，请稍后刷新",
                WasherSnapshot(WasherStatus(isOwner = false)),
            )
        }
        return WasherStartOutcome.Started(
            orderKey = expected,
            status = null,
            confirmed = false,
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
        if (response.data?.isOwner == false || (response.occupied && response.data == null)) {
            throw OnlineException(response.message ?: "该吹风机正在被他人使用")
        }
        var latest: QzxyDownRateResult? = null
        repeat(attempts) { index ->
            if (index > 0 && delayMs > 0) delay(delayMs)
            val result = try {
                remote.queryDownRateResult(session, device.snCode)
            } catch (e: OnlineException) {
                if (e.stopsDeviceReads) throw e
                // "网络通讯慢" / transient read failures: retry briefly, never re-submit the order.
                return@repeat
            }
            if (result?.isOwner == false) throw OnlineException("该吹风机正在被他人使用")
            latest = result
            val number = result?.orderNo?.takeIf { it.isNotBlank() }
            if (result != null && number != null) {
                verifyDevice(result.deviceSnCode, device.snCode)
                return HairdryerStartOutcome(orderNo = number, status = result, confirmed = true)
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
     * Only a matching result with an explicit amount confirms settlement.
     */
    suspend fun refreshHairdryer(
        remote: QzxyRemote,
        session: QzxySession,
        device: QzxyDeviceInfo,
        existing: HairdryerOrder? = null,
        nowMs: Long = System.currentTimeMillis(),
        includeTiming: Boolean = true,
        stillCurrent: () -> Boolean = { true },
    ): HairdryerSnapshot = try {
        retryStatus(stillCurrent) {
            readHairdryerOnce(remote, session, device, existing, nowMs, includeTiming, stillCurrent)
        }
    } catch (e: OnlineException) {
        if (e.stopsDeviceReads) throw e
        HairdryerSnapshot(ownershipUncertain = true, message = "暂时无法核实吹风机状态，请稍后刷新")
    }

    internal suspend fun readHairdryerOnce(
        remote: QzxyRemote,
        session: QzxySession,
        device: QzxyDeviceInfo,
        existing: HairdryerOrder? = null,
        nowMs: Long = System.currentTimeMillis(),
        includeTiming: Boolean = true,
        stillCurrent: () -> Boolean = { true },
    ): HairdryerSnapshot {
        val downRead = statusRead { remote.queryDownRateResult(session, device.snCode) }
        if (!stillCurrent()) throw CancellationException()
        val down = downRead.getOrNull()
        verifyDevice(down?.deviceSnCode, device.snCode)
        val number = down?.orderNo?.takeIf { it.isNotBlank() }
        if (down?.isOwner == false) {
            return occupiedHairdryer(remote, session, device, number, nowMs, includeTiming,
                down.remainingSeconds, down.consumeDate, down.autoDisConSeconds)
        }

        // An order number alone does not authorize settlement, reminders or stop controls.
        val known = existing?.takeIf {
            it.isActive && it.orderNo.isNotBlank() && (it.deviceSnCode.isBlank() || it.deviceSnCode == device.snCode)
        }
        val verified = number != null && (down.isOwner == true || number == known?.orderNo)
        val using = if (verified) null else readWaterOnce(remote, session, device.snCode)
        if (!stillCurrent()) throw CancellationException()
        if (using?.isOwner == false) {
            return occupiedHairdryer(remote, session, device, using.orderNo, nowMs, includeTiming,
                using.remainingSeconds, using.consumeDate, using.durationSeconds)
        }
        if (number != null && !verified && number != using?.orderNo) {
            throw OnlineException("吹风机订单归属待确认")
        }
        val orderNo = number ?: using?.orderNo ?: known?.orderNo
        if (orderNo == null) {
            // An empty using endpoint is common on dryers, even during a live operation.
            // A transport failure cannot prove idle. Code 1 needs an independent device read.
            downRead.getOrThrow()
            if (down?.pending == true) {
                val last = statusRead { remote.lastOrderByMac(session, device) }.getOrThrow()
                if (last?.isRunning == true && isForeignWasherAccount(last.accountId.orEmpty(), session)) {
                    return occupiedHairdryer(remote, session, device, last.orderKey, nowMs, false,
                        last.remainingSeconds, last.consumeDate, last.modeTimeSeconds)
                }
                if (last != null && !last.isFinished && !last.isClearlyHistorical(nowMs)) {
                    throw OnlineException("吹风机最近订单状态不明确")
                }
            } else if (down != null) {
                throw OnlineException("吹风机订单缺少有效标记")
            }
            return HairdryerSnapshot()
        }
        val consume = statusRead { remote.consumeResult(session, device.snCode, orderNo) }.getOrNull()
        if (consume != null && consume.confirmedForOrder(orderNo)) {
            return HairdryerSnapshot(order = null, completedConsume = consume)
        }
        if (number == null && using == null) return HairdryerSnapshot(order = known)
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

    private suspend fun occupiedHairdryer(
        remote: QzxyRemote,
        session: QzxySession,
        device: QzxyDeviceInfo,
        orderNo: String?,
        nowMs: Long,
        includeTiming: Boolean,
        remaining: Int?,
        start: String?,
        duration: Int?,
    ): HairdryerSnapshot {
        // Never use a full package duration as remaining time. A historical order can
        // supplement the live result only if both responses identify the same active order.
        fun deadline(seconds: Int?, date: String?, total: Int?): Long? {
            if (seconds != null) return seconds.takeIf { it in 1..86_400 }?.let { nowMs + it * 1000L }
            val started = parseServerTimeMs(date)?.takeIf { it <= nowMs } ?: return null
            val length = total?.takeIf { it in 1..86_400 } ?: return null
            return (started + length * 1000L).takeIf { it > nowMs }
        }
        var end = deadline(remaining, start, duration)
        if (includeTiming && remaining == null && end == null && !orderNo.isNullOrBlank()) {
            val last = try {
                remote.lastOrderByMac(session, device)
            } catch (e: Exception) {
                if (e is CancellationException || e is OnlineException && e.sessionExpired) throw e
                null // Optional timing failure must not clear the occupied flag.
            }
            if (last != null && last.orderKey == orderNo && !last.isFinished) {
                end = deadline(last.remainingSeconds, last.consumeDate, last.modeTimeSeconds)
            }
        }
        return HairdryerSnapshot(
            occupiedByOthers = true,
            message = "该吹风机正在被他人使用",
            occupiedUntilMs = end,
        )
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
                if (result != null && result.confirmedForOrder(orderNo)) {
                    return StopWaterOutcome(closedConfirmed = true, consume = result)
                }
            } catch (e: OnlineException) {
                if (e.sessionExpired) throw e
            }
        }
        return StopWaterOutcome(closedConfirmed = false)
    }
}
