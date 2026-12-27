package com.slu.campus.online

import com.slu.campus.online.ble.BleDeviceState
import com.slu.campus.online.ble.BleDownRateData
import com.slu.campus.online.ble.BleUploadResult

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private class FakeQzxyRemote : QzxyRemote {
    val usingResults = ArrayDeque<QzxyUsingOrder?>()
    val downResults = ArrayDeque<QzxyDownRateResult?>()
    val consumeResults = ArrayDeque<QzxyConsumeResult?>()
    val washerStatuses = ArrayDeque<WasherStatus>()
    var closeResult: Boolean = true
    var closeException: OnlineException? = null
    var startWasherResponse: WasherStartResponse = WasherStartResponse(false, WasherStartData(), "成功")
    var lastOrder: WasherLastOrder? = null
    var usingCalls = 0
    var downCalls = 0
    var consumeCalls = 0
    var startWaterCalls = 0
    var closeCalls = 0
    var washerStatusCalls = 0

    override suspend fun queryUsing(session: QzxySession, snCode: String): QzxyUsingOrder? {
        usingCalls++
        return usingResults.removeFirstOrNull()
    }

    override suspend fun startWater(session: QzxySession, snCode: String) {
        startWaterCalls++
    }

    override suspend fun queryDownRateResult(session: QzxySession, snCode: String): QzxyDownRateResult? {
        downCalls++
        return downResults.removeFirstOrNull()
    }

    override suspend fun closeOrder(session: QzxySession, snCode: String, orderNo: String): Boolean {
        closeCalls++
        closeException?.let { throw it }
        return closeResult
    }

    override suspend fun consumeResult(session: QzxySession, snCode: String, orderNo: String): QzxyConsumeResult? {
        consumeCalls++
        return consumeResults.removeFirstOrNull()
    }

    override suspend fun washerStatus(session: QzxySession, device: QzxyDeviceInfo): WasherStatus {
        washerStatusCalls++
        return washerStatuses.removeFirstOrNull() ?: WasherStatus(isOwner = true)
    }

    override suspend fun startWasher(session: QzxySession, device: QzxyDeviceInfo, modeId: Int): WasherStartResponse =
        startWasherResponse

    override suspend fun lastOrderByMac(session: QzxySession, device: QzxyDeviceInfo): WasherLastOrder? = lastOrder

    override suspend fun login(telephone: String, rawPassword: String): QzxySession = TODO()
    override suspend fun requestSmsCode(telephone: String) = TODO()
    override suspend fun smsLogin(telephone: String, code: String): QzxySession = TODO()
    override suspend fun wallet(session: QzxySession): QzxyWallet = TODO()
    override suspend fun accountInfo(session: QzxySession): QzxyAccountInfo = TODO()
    override suspend fun projectInfo(session: QzxySession): String? = TODO()
    override suspend fun projects(session: QzxySession): List<QzxyProject> = TODO()
    override suspend fun switchProject(session: QzxySession, projectId: String): QzxyProjectSwitchResult = TODO()
    override suspend fun bills(session: QzxySession, month: String): List<QzxyBill> = TODO()
    override suspend fun deviceInfo(session: QzxySession, mac: String): QzxyDeviceInfo = TODO()
    override suspend fun washerModes(session: QzxySession, smallTypeId: Int): List<WasherMode> = TODO()
    override suspend fun hairdryerModes(session: QzxySession, device: QzxyDeviceInfo): List<WasherMode> = TODO()
    override suspend fun campusCardInfo(session: QzxySession): QzxyCampusCardInfo? = TODO()
    override suspend fun rechargeOptions(session: QzxySession): QzxyRechargeOptions = TODO()
    override suspend fun rechargePackages(session: QzxySession): List<QzxyRechargePackage> = TODO()
    override suspend fun createRecharge(
        session: QzxySession,
        channel: QzxyRechargeChannel,
        amount: String,
    ): QzxyRechargeOrder = TODO()
    override suspend fun bluetoothRateOrder(
        session: QzxySession,
        device: QzxyDeviceInfo,
        state: BleDeviceState,
        xfModel: String,
        signature: String,
    ): BleDownRateData? = TODO()
    override suspend fun bluetoothUploadData(
        session: QzxySession,
        protocolType: String,
        randomNumber: String,
        xfData: String,
        signature: String,
    ): BleUploadResult = TODO()
    override suspend fun bluetoothFailOrder(
        session: QzxySession,
        consumeDate: String,
        signature: String,
    ) = TODO()
}

class QzxyControllerTest {

    private val session = QzxySession("code", "uid", "aid", "pid", "13800001111")
    private val device = QzxyDeviceInfo(
        macAddress = "AABBCCDDEEFF",
        snCode = "SN-1",
        deviceName = "热水器-东区-3号楼-512",
        bigTypeId = 6,
        smallTypeId = 58,
    )
    private val mode = WasherMode(modeId = 29, name = "标准洗", priceYuan = 4.0, durationSeconds = 2400)

    @Test
    fun `startWaterAndConfirm polls until an order number is confirmed`() = runBlocking {
        val remote = FakeQzxyRemote()
        remote.downResults.addAll(listOf(null, null, QzxyDownRateResult(orderNo = "ORDER-1", state = 1, result = 0)))
        val result = QzxyController.startWaterAndConfirm(remote, session, "SN-1", delayMs = 0)
        assertEquals("ORDER-1", result.orderNo)
        assertEquals(1, remote.startWaterCalls)
        assertEquals(3, remote.downCalls)
        assertEquals(0, remote.usingCalls)
    }

    @Test
    fun `startWaterAndConfirm falls back to queryUsing and rejects occupied devices`() = runBlocking {
        val remote = FakeQzxyRemote()
        remote.usingResults.add(QzxyUsingOrder(orderNo = "ORDER-OWN", isOwner = true))
        val result = QzxyController.startWaterAndConfirm(remote, session, "SN-1", attempts = 2, delayMs = 0)
        assertEquals("ORDER-OWN", result.orderNo)
        assertEquals(1, remote.usingCalls)

        val occupied = FakeQzxyRemote()
        occupied.usingResults.add(QzxyUsingOrder(orderNo = "ORDER-OTHER", isOwner = false))
        val error = runCatching {
            QzxyController.startWaterAndConfirm(occupied, session, "SN-1", attempts = 1, delayMs = 0)
        }.exceptionOrNull()
        assertTrue(error is OnlineException)
        assertTrue(error!!.message!!.contains("尚未确认"))
    }

    @Test
    fun `stopAndSettle confirms closure before querying settlement`() = runBlocking {
        val remote = FakeQzxyRemote()
        remote.usingResults.addAll(
            listOf(
                QzxyUsingOrder(orderNo = "ORDER-1", isOwner = true),
                QzxyUsingOrder(orderNo = "ORDER-1", isOwner = true),
                null,
            ),
        )
        remote.consumeResults.addAll(listOf(null, QzxyConsumeResult(amountYuan = 0.04, orderNo = "ORDER-1")))

        val outcome = QzxyController.stopAndSettle(remote, session, "SN-1", "ORDER-1", delayMs = 0)
        assertTrue(outcome.closedConfirmed)
        assertEquals(0.04, outcome.consume!!.amountYuan, 0.0000001)
        assertEquals(1, remote.closeCalls)
        assertEquals(3, remote.usingCalls)
        assertEquals(2, remote.consumeCalls)
    }

    @Test
    fun `stopAndSettle never reports success while the order is still active`() = runBlocking {
        val remote = FakeQzxyRemote()
        repeat(3) { remote.usingResults.add(QzxyUsingOrder(orderNo = "ORDER-1", isOwner = true)) }
        val outcome = QzxyController.stopAndSettle(
            remote, session, "SN-1", "ORDER-1", verifyAttempts = 3, settleAttempts = 2, delayMs = 0,
        )
        assertFalse(outcome.closedConfirmed)
        assertNull(outcome.consume)
        assertEquals(0, remote.consumeCalls)
        assertEquals(3, remote.usingCalls)
    }

    @Test
    fun `stopAndSettle rethrows session expiry`() = runBlocking {
        val remote = FakeQzxyRemote()
        remote.closeException = OnlineException("登录已失效", sessionExpired = true)
        val error = runCatching {
            QzxyController.stopAndSettle(remote, session, "SN-1", "ORDER-1", delayMs = 0)
        }.exceptionOrNull()
        assertTrue(error is OnlineException && error.sessionExpired)
        assertEquals(0, remote.usingCalls)
    }

    @Test
    fun `settlement waiter ignores missing money and accepts explicit zero only when confirmed`() = runBlocking {
        val remote = FakeQzxyRemote()
        remote.consumeResults.addAll(
            listOf(
                QzxyConsumeResult(0.0, orderNo = "ORDER-1", amountConfirmed = false),
                null,
                QzxyConsumeResult(0.0, orderNo = "ORDER-1", amountConfirmed = true),
            ),
        )
        val amount = QzxySettlement.awaitConfirmedAmount(
            remote = remote,
            session = session,
            snCode = "SN-1",
            orderNo = "ORDER-1",
            attempts = 5,
            delayMs = 0,
        )
        assertEquals(0.0, amount!!, 0.0)
        assertEquals(3, remote.consumeCalls)
    }

    @Test
    fun `washer start refuses occupied devices without polling`() = runBlocking {
        val remote = FakeQzxyRemote()
        remote.startWasherResponse = WasherStartResponse(
            occupied = true,
            data = WasherStartData(orderKey = "OTHER", isOwner = false),
            message = "设备使用中",
        )
        val outcome = QzxyController.startWasherAndConfirm(remote, session, device, mode, delayMs = 0)
        assertTrue(outcome is WasherStartOutcome.OccupiedByOthers)
        assertEquals(0, remote.washerStatusCalls)
    }

    @Test
    fun `washer start polls until the machine reports an active order`() = runBlocking {
        val remote = FakeQzxyRemote()
        remote.startWasherResponse = WasherStartResponse(false, WasherStartData(orderKey = "W-1"), "成功")
        remote.washerStatuses.addAll(
            listOf(
                WasherStatus(isOwner = true),
                WasherStatus(isOwner = true, orderKey = "W-1", modeTimeSeconds = 2400, remainingSeconds = 2390, liquidOrderStatus = 0),
            ),
        )
        val outcome = QzxyController.startWasherAndConfirm(remote, session, device, mode, delayMs = 0)
        assertTrue(outcome is WasherStartOutcome.Started)
        val started = outcome as WasherStartOutcome.Started
        assertTrue(started.confirmed)
        assertEquals("W-1", started.orderKey)
        assertEquals(2, remote.washerStatusCalls)
    }

    @Test
    fun `refreshWasher falls back to device-perspective last order for other users`() = runBlocking {
        val remote = FakeQzxyRemote()
        remote.washerStatuses.add(WasherStatus(isOwner = true))
        remote.lastOrder = WasherLastOrder(
            orderKey = "OTHER-1",
            typeName = "标准洗",
            modeTimeSeconds = 2400,
            liquidOrderStatus = 0,
            liquidOrderStatusDisplay = "运行中",
            consumeDate = "2026-12-19 12:00:00",
        )
        val snapshot = QzxyController.refreshWasher(remote, session, device)
        assertFalse(snapshot.ownRunning)
        assertTrue(snapshot.othersRunning)
        assertEquals("OTHER-1", snapshot.lastOrder!!.orderKey)
        assertEquals(2400, snapshot.lastOrder!!.modeTimeSeconds)
    }

    @Test
    fun `refreshWasher rejects active status owned by another account`() = runBlocking {
        val remote = FakeQzxyRemote()
        remote.washerStatuses.add(
            WasherStatus(
                isOwner = true,
                modeName = "标准洗",
                modeTimeSeconds = 2400,
                remainingSeconds = 1800,
                orderKey = "OTHER-ACTIVE",
                liquidOrderStatus = 0,
            ),
        )
        remote.lastOrder = WasherLastOrder(
            orderKey = "OTHER-ACTIVE",
            typeName = "标准洗",
            modeTimeSeconds = 2400,
            liquidOrderStatus = 0,
            consumeDate = "2026-12-26 10:00:00",
            accountId = "someone-else",
        )
        val snapshot = QzxyController.refreshWasher(remote, session, device)
        assertFalse(snapshot.ownStatus.isRunning)
        assertTrue(snapshot.ownStatus.isOtherRunning)
        assertTrue(snapshot.othersRunning)
        assertFalse(snapshot.ownRunning)
        assertEquals("someone-else", snapshot.lastOrder!!.accountId)
    }

    @Test
    fun `refreshWasher keeps active order when ownership matches current account`() = runBlocking {
        val remote = FakeQzxyRemote()
        remote.washerStatuses.add(
            WasherStatus(
                isOwner = true,
                accountId = "aid",
                modeName = "标准洗",
                modeTimeSeconds = 2400,
                remainingSeconds = 1800,
                orderKey = "MY-ACTIVE",
                liquidOrderStatus = 0,
            ),
        )
        remote.lastOrder = WasherLastOrder(
            orderKey = "MY-ACTIVE",
            typeName = "标准洗",
            modeTimeSeconds = 2400,
            liquidOrderStatus = 0,
            accountId = "aid",
        )
        val snapshot = QzxyController.refreshWasher(remote, session, device)
        assertTrue(snapshot.ownRunning)
        assertFalse(snapshot.othersRunning)
        assertNull(snapshot.lastOrder)
        assertEquals(1800, snapshot.ownStatus.remainingSeconds)
    }

    @Test
    fun `refreshWasher non-owner status never reports own running time`() = runBlocking {
        val remote = FakeQzxyRemote()
        remote.washerStatuses.add(
            WasherStatus(
                isOwner = false,
                modeName = "标准洗",
                modeTimeSeconds = 2400,
                remainingSeconds = 1200,
                orderKey = "OTHER-2",
                liquidOrderStatus = 0,
            ),
        )
        val snapshot = QzxyController.refreshWasher(remote, session, device)
        assertFalse(snapshot.ownRunning)
        assertTrue(snapshot.othersRunning)
        assertTrue(snapshot.ownStatus.isOtherRunning)
        assertEquals("OTHER-2", snapshot.lastOrder!!.orderKey)
    }

    @Test
    fun `an occupied washer without timer or order data is not idle`() = runBlocking {
        val remote = FakeQzxyRemote()
        remote.washerStatuses.add(WasherStatus(isOwner = false))
        val snapshot = QzxyController.refreshWasher(remote, session, device)
        assertTrue(snapshot.othersRunning)
        assertFalse(snapshot.ownRunning)
        assertFalse(snapshot.ownStatus.copy(liquidOrderStatus = 1).isOtherRunning)
    }

    @Test
    fun `refreshWasher keeps other user occupancy when status has no order and last order omits liquid status`() = runBlocking {
        val remote = FakeQzxyRemote()
        // Captured shape from the real server: 307 + isOwner=false + only expireTimes.
        remote.washerStatuses.add(
            WasherStatus(
                isOwner = false,
                remainingSeconds = 409,
                orderKey = "",
                modeName = null,
                modeTimeSeconds = 0,
                liquidOrderStatus = 0,
            ),
        )
        // Device-perspective last order has null liquidOrderStatus, parsed conservatively as 1.
        remote.lastOrder = WasherLastOrder(
            orderKey = "13202612261937588881",
            typeName = "快速洗",
            modeTimeSeconds = 1500,
            liquidOrderStatus = 1,
            consumeDate = "2026-12-26 19:37:58",
            accountId = "17900",
        )
        val snapshot = QzxyController.refreshWasher(remote, session, device)
        assertFalse(snapshot.ownRunning)
        assertTrue(snapshot.ownStatus.isOtherRunning)
        assertTrue(snapshot.othersRunning)
        assertEquals("13202612261937588881", snapshot.lastOrder!!.orderKey)
        assertEquals(0, snapshot.lastOrder!!.liquidOrderStatus)
        assertTrue(snapshot.lastOrder!!.isRunning)
    }

    @Test
    fun `hairdryer start polls downRateResult and refresh uses consumeResult`() = runBlocking {
        val remote = FakeQzxyRemote()
        remote.downResults.add(
            QzxyDownRateResult(
                orderNo = "HAIR-1",
                state = 1,
                result = 0,
                deviceSnCode = "SN-1",
                modeName = "电吹风模式一",
            ),
        )
        val started = QzxyController.startHairdryerAndConfirm(remote, session, device, mode, delayMs = 0)
        assertTrue(started.confirmed)
        assertEquals("HAIR-1", started.orderNo)
        assertEquals("电吹风模式一", started.status?.modeName)
        assertEquals(1, remote.downCalls)

        remote.downResults.add(QzxyDownRateResult(orderNo = "HAIR-1", modeName = "电吹风模式一"))
        remote.consumeResults.add(null)
        val active = QzxyController.refreshHairdryer(remote, session, device)
        assertEquals("HAIR-1", active.order?.orderNo)
        assertEquals("电吹风模式一", active.order?.modeName)
        assertEquals(0, remote.usingCalls)
        assertNull(active.completedConsume)

        remote.downResults.add(QzxyDownRateResult(orderNo = "HAIR-1"))
        remote.consumeResults.add(QzxyConsumeResult(0.10, "2026-12-19 22:30:00", "HAIR-1"))
        val settled = QzxyController.refreshHairdryer(remote, session, device)
        assertNull(settled.order)
        assertEquals(0.10, settled.completedConsume!!.amountYuan, 0.001)
        assertEquals(0, remote.usingCalls)
    }

    @Test
    fun `hairdryer stop confirms only through consumeResult not queryUsing`() = runBlocking {
        val remote = FakeQzxyRemote()
        remote.consumeResults.addAll(
            listOf(
                null,
                QzxyConsumeResult(0.10, "2026-12-19 22:30:00", "HAIR-1"),
            ),
        )
        val stopped = QzxyController.stopHairdryerAndConfirm(
            remote, session, device, "HAIR-1", delayMs = 0,
        )
        assertTrue(stopped.closedConfirmed)
        assertEquals(0.10, stopped.consume!!.amountYuan, 0.001)
        assertEquals(1, remote.closeCalls)
        assertEquals(2, remote.consumeCalls)
        assertEquals(0, remote.usingCalls)

        val pending = FakeQzxyRemote()
        pending.consumeResults.add(null)
        val unconfirmed = QzxyController.stopHairdryerAndConfirm(
            pending, session, device, "HAIR-2", settleAttempts = 2, delayMs = 0,
        )
        assertFalse(unconfirmed.closedConfirmed)
        assertEquals(2, pending.consumeCalls)
        assertEquals(0, pending.usingCalls)
    }
}
