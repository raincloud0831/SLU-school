package com.slu.campus.online

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/** Some legacy replies omit the echo. An explicit, conflicting order must never be accepted. */
internal fun QzxyConsumeResult.confirmedForOrder(orderNo: String): Boolean =
    orderNo.isNotBlank() && (this.orderNo == null || this.orderNo == orderNo) &&
        amountConfirmed && amountYuan.isFinite() && amountYuan >= 0.0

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
            if (!isStillCurrent()) return null
            if (result != null && result.confirmedForOrder(orderNo)) {
                lastConfirmed = result
                if (stopWhen(result)) return result
            }
        }
        return lastConfirmed
    }

    /**
     * Resolves an actively settled water order to its confirmed yuan amount. Only returns when
     * the vendor explicitly supplied consumeMoney, including an explicitly confirmed zero.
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
        accountId: String = "",
        projectId: String = "",
    ): Double? {
        if (snCode.isBlank() || orderNo.isBlank()) return null
        val saved = runCatching { store.loadOnlineState() }.getOrNull() ?: return null
        val active = saved.qzxySession ?: return null
        if (accountId.isNotBlank() && active.userId != accountId) return null
        // Alarms written before projectId was added can still be routed by the bound device.
        val projects = saved.projectDevices.filterValues { devices -> devices.any { it.snCode == snCode } }.keys
        val target = projectId.ifBlank {
            if (projects.size > 1) return null
            projects.singleOrNull() ?: active.projectId
        }
        if (target.isBlank() || (projects.isNotEmpty() && target !in projects)) return null
        fun stillCurrent(): Boolean {
            val current = store.loadOnlineState().qzxySession ?: return false
            return current.userId == active.userId && current.telephone == active.telephone
        }
        return try {
            val session = if (active.projectId == target) active else remote.switchProject(active, target).session
            if (session.projectId != target || session.userId != active.userId ||
                session.telephone != active.telephone
            ) return null
            QzxySettlement.awaitConfirmedAmount(remote, session, snCode, orderNo, attempts, delayMs, ::stillCurrent)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // No interactive login is possible in a receiver. Use the bounded pending/retry path.
            null
        }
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
        accountId: String = "",
        projectId: String = "",
    ): Double? = gatewayFactory(context.applicationContext)
        .awaitConfirmedAmount(snCode, orderNo, attempts, delayMs, accountId, projectId)
}
