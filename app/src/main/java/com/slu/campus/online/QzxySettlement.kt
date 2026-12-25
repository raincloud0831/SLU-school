package com.slu.campus.online

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/** Shared confirmation loop for consumeOrder/result/query used by cloud stop and background wakeups. */
object QzxySettlement {
    suspend fun awaitConsumeResult(
        remote: QzxyRemote,
        session: QzxySession,
        snCode: String,
        orderNo: String,
        attempts: Int,
        delayMs: Long,
        isStillCurrent: () -> Boolean = { true },
        stopWhen: (QzxyConsumeResult) -> Boolean = { it.amountConfirmed && it.amountYuan > 0.0 },
    ): QzxyConsumeResult? {
        var lastConfirmed: QzxyConsumeResult? = null
        repeat(attempts.coerceAtLeast(0)) { index ->
            if (index > 0 && delayMs > 0) delay(delayMs)
            if (!isStillCurrent()) return null
            val result = try {
                remote.consumeResult(session, snCode, orderNo)
            } catch (e: CancellationException) {
                throw e
            } catch (e: OnlineException) {
                if (e.sessionExpired) throw e
                null
            } catch (_: Throwable) {
                null
            }
            if (result != null && result.amountConfirmed) {
                lastConfirmed = result
                if (stopWhen(result)) return result
            }
        }
        return lastConfirmed
    }

    /**
     * Resolves an actively settled water order to its confirmed yuan amount. Only returns when
     * the vendor explicitly supplied consumeMoney; omitted/zero placeholders are never treated
     * as a confirmed zero-cost settlement.
     */
    suspend fun awaitConfirmedAmount(
        remote: QzxyRemote,
        session: QzxySession,
        snCode: String,
        orderNo: String,
        attempts: Int,
        delayMs: Long,
        isStillCurrent: () -> Boolean = { true },
    ): Double? {
        val result = awaitConsumeResult(
            remote = remote,
            session = session,
            snCode = snCode,
            orderNo = orderNo,
            attempts = attempts,
            delayMs = delayMs,
            isStillCurrent = isStillCurrent,
            stopWhen = { it.amountConfirmed },
        )
        return result?.takeIf { it.amountConfirmed }?.amountYuan
    }
}

/** Testable bridge for the alarm receiver; uses the same encrypted session and QzxyRemote contract. */
class QzxyBackgroundSettlementGateway(
    private val store: OnlineStore,
    private val remote: QzxyRemote,
) {
    suspend fun awaitConfirmedAmount(
        snCode: String,
        orderNo: String,
        attempts: Int = 5,
        delayMs: Long = 1_000L,
    ): Double? {
        val session = runCatching { store.loadOnlineState().qzxySession }.getOrNull() ?: return null
        return QzxySettlement.awaitConfirmedAmount(remote, session, snCode, orderNo, attempts, delayMs)
    }
}

object QzxyBackgroundSettlements {
    @Volatile
    var gatewayFactory: (Context) -> QzxyBackgroundSettlementGateway = { context ->
        QzxyBackgroundSettlementGateway(OnlineStore(context.applicationContext), QzxyApi())
    }

    suspend fun awaitConfirmedAmount(
        context: Context,
        snCode: String,
        orderNo: String,
        attempts: Int = 5,
        delayMs: Long = 1_000L,
    ): Double? = gatewayFactory(context.applicationContext)
        .awaitConfirmedAmount(snCode, orderNo, attempts, delayMs)
}
