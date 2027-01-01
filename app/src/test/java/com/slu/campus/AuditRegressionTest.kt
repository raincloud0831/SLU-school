package com.slu.campus

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.slu.campus.data.BackgroundImageStore
import com.slu.campus.data.ReminderSettings
import com.slu.campus.domain.SluBellSchedule
import com.slu.campus.domain.buildTomorrowPreview
import com.slu.campus.online.CachedXqeTimetable
import com.slu.campus.online.LibraryAuthRequiredException
import com.slu.campus.online.LibraryBookDetail
import com.slu.campus.online.LibraryBookResult
import com.slu.campus.online.LibraryHolding
import com.slu.campus.online.LibraryLoan
import com.slu.campus.online.LibraryRemote
import com.slu.campus.online.LibraryWebSession
import com.slu.campus.online.LifeCategory
import com.slu.campus.online.OfflineCacheStore
import com.slu.campus.online.OnlineException
import com.slu.campus.online.OnlineStore
import com.slu.campus.online.QzxyBill
import com.slu.campus.online.QzxyController
import com.slu.campus.online.QzxyDeviceInfo
import com.slu.campus.online.QzxyDownRateResult
import com.slu.campus.online.QzxyProject
import com.slu.campus.online.QzxyRemote
import com.slu.campus.online.QzxySession
import com.slu.campus.online.QzxyUsingOrder
import com.slu.campus.online.WasherStatus
import com.slu.campus.online.XqeCourse
import com.slu.campus.online.XqePeriodTime
import com.slu.campus.online.XqeRemote
import com.slu.campus.online.XqeSchool
import com.slu.campus.online.XqeSession
import com.slu.campus.online.XqeTerm
import com.slu.campus.online.XqeWeek
import com.slu.campus.online.YktBalance
import com.slu.campus.online.YktRemote
import com.slu.campus.online.YktSession
import com.slu.campus.online.YktTrade
import com.slu.campus.online.YktTradePage
import com.slu.campus.online.ble.BleDeviceState
import com.slu.campus.online.ble.BleSettleOutcome
import com.slu.campus.online.ble.BleShowerController
import com.slu.campus.online.ble.BleStoredSession
import com.slu.campus.online.ble.BleUploadResult
import com.slu.campus.ui.CampusViewModel
import com.slu.campus.ui.DetailRoute
import com.slu.campus.ui.LifeUsageState
import com.slu.campus.ui.controllers.QzxyFeatureController
import com.slu.campus.widget.CampusWidgetFormatter
import com.slu.campus.widget.DeviceKind
import com.slu.campus.widget.LibraryReminderScheduler
import com.slu.campus.widget.ReminderScheduler
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AuditRegressionTest {

    private lateinit var app: Application
    private lateinit var qzxy: FakeQzxyRemoteForTests
    private lateinit var xqe: FakeXqeRemoteForTests
    private lateinit var ykt: FakeYktRemoteForTests
    private lateinit var library: FakeLibraryRemoteForTests
    private lateinit var ble: FakeBleClientForTests

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        app = ApplicationProvider.getApplicationContext()
        clearAllPrefs()
        qzxy = FakeQzxyRemoteForTests()
        xqe = FakeXqeRemoteForTests()
        ykt = FakeYktRemoteForTests()
        library = FakeLibraryRemoteForTests()
        ble = FakeBleClientForTests()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun clearAllPrefs() {
        listOf(
            "slu_online_prefs",
            "slu_secure_store",
            "slu_campus_prefs",
            "slu_vault_prefs",
            OfflineCacheStore.PREFS_NAME,
            "slu_reminder_prefs",
            "slu_library_reminder_prefs",
        ).forEach { name ->
            app.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear().commit()
        }
    }

    private fun newVm(
        qzxyRemote: QzxyRemote = qzxy,
        xqeRemote: XqeRemote = xqe,
        yktRemote: YktRemote = ykt,
        libraryRemote: LibraryRemote = library,
        autoSync: Boolean = false,
    ): CampusViewModel = CampusViewModel(
        application = app,
        qzxyRemote = qzxyRemote,
        xqeRemote = xqeRemote,
        autoSync = autoSync,
        bleClient = ble,
        yktRemote = yktRemote,
        libraryRemote = libraryRemote,
    )

    // -------------------------------------------------------------------------
    // #01 [P1] 喜鹊儿解绑后不再被延迟自动重登写回绑定状态
    // -------------------------------------------------------------------------
    @Test
    fun `audit 01 xqe delayed relogin after logout does not rebind session`() {
        val reloginGate = CompletableDeferred<XqeSession>()
        var reloginStarted = false
        val delayedXqe = object : XqeRemote by xqe {
            private var loginCount = 0
            override suspend fun login(schoolCode: String, account: String, rawPassword: String): XqeSession {
                loginCount++
                if (loginCount == 1) return xqe.login(schoolCode, account, rawPassword)
                reloginStarted = true
                return reloginGate.await()
            }
        }
        val vm = newVm(xqeRemote = delayedXqe)
        vm.selectXqeSchool(XqeSchool("12623", "测试学院", "ceshi"))
        vm.submitXqeLogin("20230001", "secret")
        assertTrue(vm.uiState.value.xqe.isBound)

        xqe.expireNextWeek = true
        vm.selectXqeWeek(6)
        assertTrue(reloginStarted)

        vm.logoutXqe()
        assertFalse(vm.uiState.value.xqe.isBound)

        reloginGate.complete(
            XqeSession("12623", "测试学院", "20230001", "12623_20230001", "STU", "u2", "t2", "林知夏"),
        )
        assertFalse(vm.uiState.value.xqe.isBound)
        assertNull(OnlineStore(app).loadOnlineState().xqeSession)

        val rebuilt = newVm(xqeRemote = delayedXqe)
        assertFalse(rebuilt.uiState.value.xqe.isBound)
    }

    // -------------------------------------------------------------------------
    // #02 [P1] 趣智校园退出或换号后，旧请求响应不再污染状态或踢出新账号
    // -------------------------------------------------------------------------
    @Test
    fun `audit 02 qzxy delayed device scan after logout and delayed expiry after account switch are ignored`() {
        val deviceGate = CompletableDeferred<QzxyDeviceInfo>()
        val usingGate = CompletableDeferred<QzxyUsingOrder?>()
        val delayedQzxy = object : QzxyRemote by qzxy {
            override suspend fun deviceInfo(session: QzxySession, mac: String): QzxyDeviceInfo = deviceGate.await()
            override suspend fun queryUsing(session: QzxySession, snCode: String): QzxyUsingOrder? = usingGate.await()
        }
        val vm = newVm(qzxyRemote = delayedQzxy)
        vm.submitQzxyLogin("13800001111", "pwd1")
        assertTrue(vm.uiState.value.qzxy.isLoggedIn)

        vm.submitDeviceCode("AABBCCDDEE02")
        vm.logoutQzxy()
        assertFalse(vm.uiState.value.qzxy.isLoggedIn)

        deviceGate.complete(sampleDrinkingDevice())
        assertTrue(vm.uiState.value.qzxy.devices.isEmpty())
        assertNull(vm.uiState.value.detail)

        // Account A starts queryUsing, switches to account B, then account A's query fails with sessionExpired
        val vm2 = newVm(qzxyRemote = delayedQzxy)
        vm2.submitQzxyLogin("13800001111", "pwd1")
        // Seed a device via standard remote state before launching delayed queryUsing
        val qzxy2 = FakeQzxyRemoteForTests().apply {
            deviceByMac["AABBCCDDEE02"] = sampleDrinkingDevice()
        }
        val switchRemote = object : QzxyRemote by qzxy2 {
            override suspend fun queryUsing(session: QzxySession, snCode: String): QzxyUsingOrder? {
                return if (session.telephone == "13800001111") usingGate.await() else null
            }
        }
        val vm3 = newVm(qzxyRemote = switchRemote)
        vm3.submitQzxyLogin("13800001111", "pwd1")
        vm3.submitDeviceCode("AABBCCDDEE02")
        vm3.refreshLifeUsage(LifeCategory.DRINKING)
        // Switch to account B
        vm3.submitQzxyLogin("13900002222", "pwd2")
        assertEquals("13900002222", vm3.uiState.value.qzxy.session?.telephone)

        usingGate.completeExceptionally(OnlineException("登录已过期", sessionExpired = true))
        assertTrue(vm3.uiState.value.qzxy.isLoggedIn)
        assertEquals("13900002222", vm3.uiState.value.qzxy.session?.telephone)
    }

    // -------------------------------------------------------------------------
    // #03 & #04 [P1] 图书馆换号后清除旧提醒缓存与旧借阅列表
    // -------------------------------------------------------------------------
    @Test
    fun `audit 03 and 04 library account switch clears reminder cache and offline loans`() {
        val vm = newVm()
        library.loansValue = listOf(
            LibraryLoan("k1", "OLD-BOOK", "TP1", "一楼", 0, "2026-12-01", "2026-12-21"),
        )
        vm.submitLibraryLogin("20230001", "webA", "opacA")
        assertEquals(listOf("OLD-BOOK"), vm.uiState.value.library.loans.map { it.title })
        assertEquals("20230001", LibraryReminderScheduler.loadCachedAccount(app))

        // Session expires for A
        library.loansFailure = LibraryAuthRequiredException("登录已失效")
        vm.loadLibraryLoans(force = true, announce = false)
        assertFalse(vm.uiState.value.library.sessionValid)
        assertTrue(LibraryReminderScheduler.loadCachedLoans(app).isEmpty())

        // Seed offline snapshot for A as if restarted offline
        OfflineCacheStore(app).saveLibraryLoans("20230001", library.loansValue)
        LibraryReminderScheduler.saveCachedLoans(app, library.loansValue, account = "20230001")
        val rebuilt = newVm()
        assertEquals(listOf("OLD-BOOK"), rebuilt.uiState.value.library.loans.map { it.title })

        // User B logs in from offline screen, but B's loans fetch fails
        library.loansFailure = IllegalStateException("网络超时")
        rebuilt.submitLibraryLogin("20230002", "webB", "opacB")
        assertEquals("20230002", rebuilt.uiState.value.library.account)
        assertTrue(rebuilt.uiState.value.library.sessionValid)
        assertTrue(rebuilt.uiState.value.library.loans.isEmpty())
        assertTrue(LibraryReminderScheduler.loadCachedLoans(app).isEmpty())
    }

    // -------------------------------------------------------------------------
    // #05 [P1] 一卡通无充值订单或余额仅增 1 分时不误报充值到账
    // -------------------------------------------------------------------------
    @Test
    fun `audit 05 ykt does not falsely confirm recharge on unrelated or 1-cent balance increase`() {
        val vm = newVm()
        vm.submitYktLogin("2023123456", "pwd")
        assertEquals(5000L, vm.uiState.value.ykt.balance?.wallet0Cents)

        // No pending order: balance goes 50.00 -> 50.01
        ykt.balanceValue = YktBalance(wallet0Cents = 5001, wallet1Cents = 0, wallet2Cents = 0)
        vm.refreshYktBalance(announce = true)
        assertFalse(vm.uiState.value.ykt.notice.orEmpty().contains("充值已到账"))

        // Submit ¥20 recharge order
        vm.selectYktAmount("20")
        vm.submitYktRecharge()
        vm.dismissYktPayment()
        assertTrue(vm.uiState.value.ykt.awaitingPayment)

        // Only +1 cent arrives (50.01 -> 50.02 < +20.00): must keep awaitingPayment and not claim arrival
        ykt.balanceValue = YktBalance(wallet0Cents = 5002, wallet1Cents = 0, wallet2Cents = 0)
        vm.refreshYktAfterPayment()
        val afterPartial = vm.uiState.value.ykt
        assertTrue(afterPartial.awaitingPayment)
        assertFalse(afterPartial.notice.orEmpty().contains("充值已到账"))
        assertTrue(afterPartial.notice.orEmpty().contains("不一致"))

        // When the full ¥20 arrives (50.01 -> 70.02, delta = 2001 >= 2000), confirm cleanly
        ykt.balanceValue = YktBalance(wallet0Cents = 7002, wallet1Cents = 0, wallet2Cents = 0)
        vm.onYktAppResumed()
        val confirmed = vm.uiState.value.ykt
        assertFalse(confirmed.awaitingPayment)
        assertTrue(confirmed.notice.orEmpty().contains("充值已到账"))
    }

    // -------------------------------------------------------------------------
    // #06 [P1] 吹风机拒绝将非本人或归属不明的订单标为本人已确认订单
    // -------------------------------------------------------------------------
    @Test
    fun `audit 06 hairdryer rejects non-owner and unknown-owner orders from queryUsing`() = runBlocking {
        val session = QzxySession("code", "uid", "aid", "905", "13800001111")
        val dryer = sampleHairdryerDevice()

        qzxy.downResultQueue.add(null)
        qzxy.usingQueue.add(QzxyUsingOrder(orderNo = "OTHER-99", isOwner = false, snCode = dryer.snCode))
        val otherSnap = QzxyController.refreshHairdryer(qzxy, session, dryer)
        assertNull(otherSnap.order)
        assertTrue(otherSnap.occupiedByOthers)

        repeat(3) {
            qzxy.downResultQueue.add(null)
            qzxy.usingQueue.add(QzxyUsingOrder(orderNo = "UNKNOWN-99", isOwner = null, snCode = dryer.snCode))
        }
        val unknownSnap = QzxyController.refreshHairdryer(qzxy, session, dryer)
        assertNull(unknownSnap.order)
        assertTrue(unknownSnap.ownershipUncertain)

        val vm = newVm()
        qzxy.deviceByMac[dryer.macAddress] = dryer
        vm.submitQzxyLogin("13800001111", "pwd")
        vm.submitDeviceCode(dryer.macAddress)
        qzxy.downResultQueue.add(null)
        qzxy.usingQueue.add(QzxyUsingOrder(orderNo = "OTHER-99", isOwner = false, snCode = dryer.snCode))
        vm.refreshHairdryer(announce = true)
        assertNull(vm.uiState.value.qzxy.hairdryer.order)
        assertNotNull(vm.uiState.value.qzxy.hairdryer.occupiedMessage)
        vm.stopHairdryer()
        assertEquals(0, qzxy.closeOrderCalls)
    }

    // -------------------------------------------------------------------------
    // #07 [P1] 扫码或解绑另一台饮水机不会清掉正在使用中的饮水机状态
    // -------------------------------------------------------------------------
    @Test
    fun `audit 07 scanning or unbinding another drinking fountain preserves active machine usage`() {
        val drinkA = sampleDrinkingDevice("AABBCCDDEE02").copy(snCode = "SN-DRINK-A")
        val drinkB = sampleDrinkingDevice("AABBCCDDEE99").copy(snCode = "SN-DRINK-B", deviceName = "直饮水机-2楼")
        qzxy.deviceByMac[drinkA.macAddress] = drinkA
        qzxy.deviceByMac[drinkB.macAddress] = drinkB

        val vm = newVm()
        vm.submitQzxyLogin("13800001111", "pwd")
        vm.submitDeviceCode(drinkB.macAddress)
        vm.submitDeviceCode(drinkA.macAddress)
        assertEquals(drinkA.macAddress, vm.uiState.value.qzxy.selectedDevice(LifeCategory.DRINKING)?.macAddress)

        // Start water on drinkA
        vm.refreshLifeUsage(LifeCategory.DRINKING)
        qzxy.usingQueue.add(null)
        qzxy.downResultQueue.add(QzxyDownRateResult(orderNo = "DRINK-ORD-1", state = 1, result = 0))
        vm.startLifeWater(LifeCategory.DRINKING)
        assertTrue(vm.uiState.value.qzxy.usage[LifeCategory.DRINKING] is LifeUsageState.Mine)

        // Scanning drinkB while drinkA is active must be rejected and preserve drinkA's order
        vm.submitDeviceCode(drinkB.macAddress)
        assertEquals(drinkA.macAddress, vm.uiState.value.qzxy.selectedDevice(LifeCategory.DRINKING)?.macAddress)
        val mineAfterScan = vm.uiState.value.qzxy.usage[LifeCategory.DRINKING] as? LifeUsageState.Mine
        assertEquals("DRINK-ORD-1", mineAfterScan?.order?.orderNo)

        // Unbinding unselected drinkB must NOT clear selected drinkA's active usage
        vm.unbindDevice(drinkB)
        assertEquals(drinkA.macAddress, vm.uiState.value.qzxy.selectedDevice(LifeCategory.DRINKING)?.macAddress)
        val mineAfterUnbind = vm.uiState.value.qzxy.usage[LifeCategory.DRINKING] as? LifeUsageState.Mine
        assertEquals("DRINK-ORD-1", mineAfterUnbind?.order?.orderNo)
    }

    // -------------------------------------------------------------------------
    // #08 [P1] 吹风机启动未返回时拦截跨项目充值切换
    // -------------------------------------------------------------------------
    @Test
    fun `audit 08 rechargeProject switch is blocked while hairdryer start is in flight`() {
        val startGate = CompletableDeferred<QzxyDownRateResult?>()
        val dryer = sampleHairdryerDevice()
        qzxy.projectsValue = listOf(QzxyProject("905", "项目905"), QzxyProject("906", "项目906"))
        qzxy.deviceByMac[dryer.macAddress] = dryer
        val delayedQzxy = object : QzxyRemote by qzxy {
            var reads = 0
            override suspend fun queryDownRateResult(session: QzxySession, snCode: String): QzxyDownRateResult? =
                if (++reads <= 2) null else startGate.await()
        }
        val vm = newVm(qzxyRemote = delayedQzxy)
        vm.submitQzxyLogin("13800001111", "pwd")
        vm.submitDeviceCode(dryer.macAddress)

        vm.refreshHairdryer()
        vm.startHairdryer(qzxy.hairdryerModesValue.first())
        assertEquals("start", vm.uiState.value.qzxy.hairdryer.busy)

        vm.rechargeProject(QzxyProject("906", "项目906"))
        assertEquals("905", vm.uiState.value.qzxy.session?.projectId)

        startGate.complete(QzxyDownRateResult(orderNo = "HAIR-905", modeName = "电吹风模式一"))
        assertEquals("HAIR-905", vm.uiState.value.qzxy.hairdryer.order?.orderNo)
    }

    // -------------------------------------------------------------------------
    // #09 [P2] + BLE 写回：蓝牙补结算后清除会话；写回失败标明 writeBackConfirmed=false
    // -------------------------------------------------------------------------
    @Test
    fun `audit 09 ble settled pending clears stored session and reports writeback status`() = runBlocking {
        val bleShower = sampleShowerDevice().copy(isBle = true, bigTypeId = 4, smallTypeId = 1)
        qzxy.deviceByMac[bleShower.macAddress] = bleShower
        val vm = newVm()
        vm.submitQzxyLogin("13800001111", "pwd")
        vm.submitDeviceCode(bleShower.macAddress, fromBle = true)

        // Open valve to persist bleSession
        ble.queryStates.add(BleDeviceState("10", "1A2B3C4D", 0, 4, 5))
        vm.startLifeWater(LifeCategory.SHOWER)
        assertTrue(vm.uiState.value.qzxy.bleSessions.containsKey(bleShower.snCode))

        // Device reports state 3 (pending settlement) on refresh -> settles and clears bleSession
        ble.queryStates.add(BleDeviceState("10", "1A2B3C4D", 3, 4, 5))
        vm.refreshLifeUsage(LifeCategory.SHOWER)
        assertTrue(vm.uiState.value.qzxy.bleSessions.isEmpty())
        assertTrue(OnlineStore(app).loadOnlineState().bleSessions.isEmpty())

        // Write-back failure propagates writeBackConfirmed = false instead of silently ignoring boolean
        val wbBle = FakeBleClientForTests().apply {
            isReady = true
            writeBackResult = false
            queryStates.add(BleDeviceState("10", "1A2B3C4D", 0, 4, 5))
        }
        val wbRemote = FakeQzxyRemoteForTests().apply {
            // Encrypted 16-byte AES block that yields valid writeback hex or direct non-null test via real cipher
            val plain = "prefix-80010203".toByteArray(Charsets.US_ASCII)
            val padded = ByteArray(16)
            plain.copyInto(padded)
            for (i in plain.size until 16) padded[i] = (16 - plain.size).toByte()
            val engine = org.bouncycastle.crypto.engines.AESEngine.newInstance()
            engine.init(true, org.bouncycastle.crypto.params.KeyParameter("20210118klcx@002".toByteArray(Charsets.US_ASCII)))
            val enc = ByteArray(16)
            engine.processBlock(padded, 0, enc, 0)
            bluetoothUploadResult = BleUploadResult(
                clData = java.util.Base64.getEncoder().encodeToString(enc),
                upMoneyRaw = 40,
            )
        }
        val stored = BleStoredSession(bleShower.snCode, "EABBCCDDEE01", "10", "1A2B3C4D", "20261219170000", "O1", 1000L)
        val outcome = BleShowerController.closeAndSettle(
            wbBle, wbRemote, stored, QzxySession("code", "uid", "aid", "905", "13800001111"),
        )
        assertTrue(outcome is BleSettleOutcome.Completed)
        assertFalse((outcome as BleSettleOutcome.Completed).writeBackConfirmed)
    }

    // -------------------------------------------------------------------------
    // #10 [P2] 冷启动未知设备状态时不撤销已排期的洗衣结束提醒
    // -------------------------------------------------------------------------
    @Test
    fun `audit 10 cold start syncPeriodicFeatures preserves active washer alarm before status refresh`() {
        val washer = sampleWasherDevice()
        qzxy.deviceByMac[washer.macAddress] = washer
        val vm = newVm()
        vm.submitQzxyLogin("13800001111", "pwd")
        vm.submitDeviceCode(washer.macAddress)
        vm.updateReminderSettings(ReminderSettings(deviceReminderEnabled = true))

        val now = System.currentTimeMillis()
        ReminderScheduler.scheduleDeviceReminder(
            app, ReminderSettings(deviceReminderEnabled = true), DeviceKind.WASHER, now + 1_200_000L, "标准洗",
        )
        assertNotNull(ReminderScheduler.loadScheduleSnapshot(app, nowMs = now).activeDeviceSummary)

        // Rebuild ViewModel (cold start) and syncPeriodicFeatures before washer status is queried
        val coldVm = newVm()
        coldVm.syncPeriodicFeatures()
        assertTrue(
            ReminderScheduler.loadScheduleSnapshot(app, nowMs = now).activeDeviceSummary.orEmpty().contains("洗衣机"),
        )
    }

    // -------------------------------------------------------------------------
    // #11 [P2] 吹风时长/开始时间未知时不安排 1.5 秒后的虚假结束提醒
    // -------------------------------------------------------------------------
    @Test
    fun `audit 11 restored hairdryer order with unknown timing does not schedule finish alarm`() {
        val dryer = sampleHairdryerDevice()
        qzxy.deviceByMac[dryer.macAddress] = dryer
        val vm = newVm()
        vm.submitQzxyLogin("13800001111", "pwd")
        vm.submitDeviceCode(dryer.macAddress)
        vm.updateReminderSettings(ReminderSettings(deviceReminderEnabled = true))

        // Server restores active order without startedAtMs / modeTimeSeconds (0)
        qzxy.downResultQueue.add(QzxyDownRateResult(orderNo = "HAIR-RESTORED", modeName = "模式一", isOwner = true))
        qzxy.consumeQueue.add(null)
        vm.refreshHairdryer()

        val order = vm.uiState.value.qzxy.hairdryer.order
        assertNotNull(order)
        assertFalse(order!!.hasReliableEndTime)
        assertNull(ReminderScheduler.loadScheduleSnapshot(app).activeDeviceSummary)
    }

    // -------------------------------------------------------------------------
    // #12 [P2] 图书馆退出后，延迟完成的静默登录不把 sessionValid 改回 true
    // -------------------------------------------------------------------------
    @Test
    fun `audit 12 library delayed ensureSession after logout does not restore sessionValid`() {
        val loginGate = CompletableDeferred<LibraryWebSession>()
        val delayedLib = object : LibraryRemote by library {
            override suspend fun login(account: String, webVpnPassword: String, opacPassword: String): LibraryWebSession =
                loginGate.await()
        }
        // Pre-populate stored credentials so rebuilt VM triggers silent ensureSession
        val setupVm = newVm()
        setupVm.submitLibraryLogin("20230001", "webPwd", "opacPwd")

        val vm = newVm(libraryRemote = delayedLib)
        assertTrue(vm.uiState.value.library.hasSavedSession)
        vm.loadLibraryLoans(force = true, announce = false)

        // User logs out before silent login finishes
        vm.logoutLibrary()
        assertFalse(vm.uiState.value.library.hasSavedSession)
        assertFalse(vm.uiState.value.library.sessionValid)

        loginGate.complete(LibraryWebSession())
        assertFalse(vm.uiState.value.library.sessionValid)
        assertFalse(vm.uiState.value.library.hasSavedSession)
    }

    // -------------------------------------------------------------------------
    // #13 [P2] 翻看其他周课表不会清空本周已排好的课前提醒
    // -------------------------------------------------------------------------
    @Test
    fun `audit 13 viewing another week preserves current week class reminders`() {
        val today = LocalDate.now()
        val futureWeek = sampleWeek("20260", 5, TEST_PERIODS, today)
        val futureDay = if (today.dayOfWeek.value < 7) today.dayOfWeek.value + 1 else 7
        val lateCourse = XqeCourse(
            id = "late-1",
            weekday = futureDay,
            name = "晚间测试课",
            teacher = "张老师",
            room = "A101",
            sectionsText = "11-12节",
            startSection = 11,
            endSection = 12,
            startTime = "23:50",
            endTime = "23:59",
            weeksText = "1-16周",
            teachingClass = "",
            courseCode = "LATE1",
        )
        val weekWithFuture = futureWeek.copy(days = futureWeek.days + (futureDay to listOf(lateCourse)))
        val customXqe = object : XqeRemote by xqe {
            override suspend fun weekTimetable(
                session: XqeSession,
                termCode: String,
                week: Int,
                periods: Map<Int, XqePeriodTime>,
            ): XqeWeek = if (week == 5) weekWithFuture else sampleWeek(termCode, week, periods, today)
        }
        val vm = newVm(xqeRemote = customXqe)
        vm.selectXqeSchool(XqeSchool("12623", "测试学院", "ceshi"))
        vm.submitXqeLogin("20230001", "pwd")
        vm.updateReminderSettings(ReminderSettings(classReminderEnabled = true, classLeadMinutes = 10))
        val beforeCount = ReminderScheduler.loadScheduleSnapshot(app).upcomingClassCount
        assertTrue(beforeCount > 0)

        // Switch view to week 6 and trigger syncPeriodicFeatures
        vm.selectXqeWeek(6)
        vm.syncPeriodicFeatures()
        // Viewing week 6 may make the cached next week eligible for long-lead reminders, so the
        // total can grow; the original current-week late course must still remain scheduled.
        assertTrue(ReminderScheduler.loadScheduleSnapshot(app).upcomingClassCount >= beforeCount)
        val plansJson = app.getSharedPreferences("slu_reminder_prefs", 0)
            .getString("class_plans", "[]")
            .orEmpty()
        assertTrue(plansJson.contains("晚间测试课"))
    }

    // -------------------------------------------------------------------------
    // #14 [P2] 跨周切换目标周时同步更新 currentWeek 字段
    // -------------------------------------------------------------------------
    @Test
    fun `audit 14 selectWeek updates currentWeek when semester date has crossed into next week`() {
        val today = LocalDate.now()
        var simulatedOffset = 4L // week 5 initially
        val shiftingXqe = object : XqeRemote by xqe {
            override suspend fun weekTimetable(
                session: XqeSession,
                termCode: String,
                week: Int,
                periods: Map<Int, XqePeriodTime>,
            ): XqeWeek = sampleWeek(termCode, week, periods, today, weekOffsetFromCurrent = simulatedOffset)
        }
        val vm = newVm(xqeRemote = shiftingXqe)
        vm.selectXqeSchool(XqeSchool("12623", "测试学院", "ceshi"))
        vm.submitXqeLogin("20230001", "pwd")
        assertEquals(5, vm.uiState.value.xqe.currentWeek)

        // Now date has crossed into week 6
        simulatedOffset = 5L
        vm.selectXqeWeek(6)
        assertEquals(6, vm.uiState.value.xqe.selectedWeek)
        assertEquals(6, vm.uiState.value.xqe.currentWeek)
    }

    // -------------------------------------------------------------------------
    // #15 [P2] 新学期开始后，手动刷新重新拉取学期并切换到新学期
    // -------------------------------------------------------------------------
    @Test
    fun `audit 15 manual timetable refresh discovers newly published semester from cold cache`() {
        val vm1 = newVm()
        vm1.selectXqeSchool(XqeSchool("12623", "测试学院", "ceshi"))
        vm1.submitXqeLogin("20230001", "pwd")
        assertEquals("20260", vm1.uiState.value.xqe.selectedTerm?.code)

        // Server publishes new current term 20261
        xqe.termsList = listOf(
            XqeTerm("20261", "2026-2027学年第二学期", isCurrent = true),
            XqeTerm("20260", "2026-2027学年第一学期", isCurrent = false),
        )
        // Cold start from cache still has old terms
        val vm2 = newVm()
        assertEquals("20260", vm2.uiState.value.xqe.selectedTerm?.code)

        // Manual refresh discovers new term 20261 and switches to it
        vm2.refreshXqeTimetable(announce = true)
        assertEquals("20261", vm2.uiState.value.xqe.selectedTerm?.code)
        assertTrue(vm2.uiState.value.xqe.terms.any { it.code == "20261" && it.isCurrent })
    }

    // -------------------------------------------------------------------------
    // #16 & #17 [P2] 自定义教室按账号学期隔离；离线清空后立即恢复教务原教室
    // -------------------------------------------------------------------------
    @Test
    fun `audit 16 and 17 custom room is isolated per account and offline clear restores raw room`() {
        val vm = newVm()
        vm.selectXqeSchool(XqeSchool("12623", "测试学院", "ceshi"))
        vm.submitXqeLogin("userA", "pwdA")
        val mathCourse = vm.uiState.value.xqe.week!!.coursesFor(1).first()
        assertEquals("B203", mathCourse.room)

        vm.setCourseCustomRoom(mathCourse, "CUSTOM-777")
        assertEquals("CUSTOM-777", vm.uiState.value.xqe.week!!.coursesFor(1).first().room)

        // #17 Cold start from offline cache, then clear custom room offline -> restores B203
        val offlineVm = newVm()
        val cachedMath = offlineVm.uiState.value.xqe.week!!.coursesFor(1).first()
        assertEquals("CUSTOM-777", cachedMath.room)
        offlineVm.setCourseCustomRoom(cachedMath, "")
        assertEquals("B203", offlineVm.uiState.value.xqe.week!!.coursesFor(1).first().room)

        // Re-apply for userA, then logout and bind userB -> userB must NOT inherit CUSTOM-777
        offlineVm.setCourseCustomRoom(cachedMath, "CUSTOM-777")
        offlineVm.logoutXqe()
        offlineVm.selectXqeSchool(XqeSchool("12623", "测试学院", "ceshi"))
        offlineVm.submitXqeLogin("userB", "pwdB")
        assertEquals("B203", offlineVm.uiState.value.xqe.week!!.coursesFor(1).first().room)

        // Rebinding userA restores userA's own setting
        offlineVm.logoutXqe()
        offlineVm.selectXqeSchool(XqeSchool("12623", "测试学院", "ceshi"))
        offlineVm.submitXqeLogin("userA", "pwdA")
        assertEquals("CUSTOM-777", offlineVm.uiState.value.xqe.week!!.coursesFor(1).first().room)
    }

    // -------------------------------------------------------------------------
    // #18 & #19 [P2/P3] 桌面组件不跨学期串课、不把已结课当今日课；按自定义开始时间选下一节
    // -------------------------------------------------------------------------
    @Test
    fun `audit 18 and 19 widget rejects wrong term and ended term and sorts by custom start time`() {
        val monday = LocalDate.of(2026, 12, 21)
        val oldWeek5 = XqeWeek(
            termCode = "20251",
            week = 5,
            firstMonday = monday.minusWeeks(4),
            maxWeek = 18,
            days = mapOf(
                1 to listOf(
                    XqeCourse("old", 1, "旧学期课程", "王", "A101", "1-2", 1, 2, "08:15", "09:50", "1-16", "", "OLD"),
                ),
            ),
        )
        val curWeek4 = XqeWeek(
            termCode = "20260",
            week = 4,
            firstMonday = monday.minusWeeks(4),
            maxWeek = 18,
            days = mapOf(1 to emptyList()),
        )
        val cacheCrossTerm = CachedXqeTimetable(
            userId = "u1",
            terms = listOf(
                XqeTerm("20260", "新学期", isCurrent = true),
                XqeTerm("20251", "旧学期", isCurrent = false),
            ),
            selectedTermCode = "20260",
            periodTimes = TEST_PERIODS,
            weeks = mapOf("20260:4" to curWeek4, "20251:5" to oldWeek5),
            maxWeek = 18,
            updatedAtMs = 1L,
        )
        val crossModel = CampusWidgetFormatter.buildTimetableModel(cacheCrossTerm, today = monday, now = LocalTime.of(8, 0))
        assertEquals("需要同步", crossModel.badge)
        assertFalse(crossModel.primaryName.contains("旧学期课程"))

        // After semester ended (week 26 > maxWeek 18)
        val week18 = XqeWeek(
            termCode = "20260",
            week = 18,
            firstMonday = LocalDate.of(2026, 8, 31),
            maxWeek = 18,
            days = mapOf(
                1 to listOf(
                    XqeCourse("c18", 1, "期末课", "李", "B203", "1-2", 1, 2, "08:15", "09:50", "1-18", "", "END"),
                ),
            ),
        )
        val endedCache = CachedXqeTimetable(
            userId = "u1",
            terms = listOf(XqeTerm("20260", "2026第一学期", isCurrent = true)),
            selectedTermCode = "20260",
            periodTimes = TEST_PERIODS,
            weeks = mapOf("20260:18" to week18),
            maxWeek = 18,
            updatedAtMs = 1L,
        )
        val endedModel = CampusWidgetFormatter.buildTimetableModel(
            endedCache,
            today = LocalDate.of(2026, 8, 31).plusWeeks(25),
            now = LocalTime.of(8, 0),
        )
        assertEquals("非教学周", endedModel.badge)
        assertFalse(endedModel.primaryName.contains("期末课"))

        // #19 Section 1 moved to 17:00, section 2 stays at 10:05 -> at 07:00, "数据结构" (10:05) comes first
        val weekCustomTime = XqeWeek(
            termCode = "20260",
            week = 1,
            firstMonday = monday,
            maxWeek = 18,
            days = mapOf(
                1 to listOf(
                    XqeCourse("s1", 1, "高等数学", "王", "A101", "1-2", 1, 2, "17:00", "18:30", "1-16", "", "M1"),
                    XqeCourse("s2", 1, "数据结构", "李", "B203", "3-4", 3, 4, "10:05", "11:45", "1-16", "", "D1"),
                ),
                2 to listOf(
                    XqeCourse("t1", 2, "晚间改期课", "王", "A101", "1-2", 1, 2, "19:00", "20:30", "1-16", "", "M2"),
                    XqeCourse("t2", 2, "早间数据结构", "李", "B203", "3-4", 3, 4, "08:15", "09:50", "1-16", "", "D2"),
                ),
            ),
        )
        val customTimeCache = endedCache.copy(weeks = mapOf("20260:1" to weekCustomTime))
        val morningModel = CampusWidgetFormatter.buildTimetableModel(customTimeCache, today = monday, now = LocalTime.of(7, 0))
        assertEquals("数据结构", morningModel.primaryName)

        val preview = buildTomorrowPreview(
            today = monday,
            now = LocalTime.of(21, 0),
            isBound = true,
            currentWeek = 1,
            maxWeek = 18,
            currentTermCode = "20260",
            currentWeekLoaded = true,
            currentWeekData = weekCustomTime,
        )
        assertEquals("早间数据结构", preview?.earliestCourse?.name)
    }

    // -------------------------------------------------------------------------
    // #20 [P2] Android 8 旧版背景图解码路径不再提前返回 null
    // -------------------------------------------------------------------------
    @Test
    fun `audit 20 legacy bitmap decoder decodes valid png on api 26-27 path`() {
        val tempFile = File(app.cacheDir, "audit_legacy_test.png")
        val src = Bitmap.createBitmap(64, 48, Bitmap.Config.ARGB_8888)
        FileOutputStream(tempFile).use { out ->
            assertTrue(src.compress(Bitmap.CompressFormat.PNG, 100, out))
        }
        src.recycle()

        val decoded = BackgroundImageStore.decodeLegacy(
            tempFile,
            androidx.compose.ui.unit.IntSize(64, 48),
            4 * 1024 * 1024,
        )
        assertNotNull(decoded)
        assertEquals(64, decoded!!.width)
        assertEquals(48, decoded.height)
        decoded.recycle()
        tempFile.delete()
    }

    // -------------------------------------------------------------------------
    // #21 [P2] 服务端返回空账单时覆盖旧缓存，重开不再复活旧记录
    // -------------------------------------------------------------------------
    @Test
    fun `audit 21 empty bills from server overwrite offline cache for both ykt and qzxy`() {
        val vm = newVm()
        vm.submitYktLogin("2023123456", "pwd")
        vm.submitQzxyLogin("13800001111", "pwd")
        assertEquals(3, vm.uiState.value.ykt.trades.size)
        assertEquals(3, vm.uiState.value.qzxy.projectBills.size)

        // Server now returns empty lists
        ykt.tradesValue = emptyList()
        qzxy.allBills = emptyList()
        vm.loadYktTrades(force = true)
        vm.loadAllProjectBills(force = true)
        assertTrue(vm.uiState.value.ykt.trades.isEmpty())
        assertTrue(vm.uiState.value.qzxy.projectBills.isEmpty())

        // Cold restart must stay empty instead of reviving old 3 records
        val rebuilt = newVm()
        assertTrue(rebuilt.uiState.value.ykt.trades.isEmpty())
        assertTrue(rebuilt.uiState.value.qzxy.projectBills.isEmpty())
    }

    // -------------------------------------------------------------------------
    // #22 [P2] 从 30 天缓存切到 7 天请求失败时，15 天前记录不进入 7 天统计
    // -------------------------------------------------------------------------
    @Test
    fun `audit 22 switching cached ykt trades from 30d to 7d on failure filters out older records`() {
        val today = LocalDate.now()
        val recentDate = "${today.minusDays(1)} 12:00:00"
        val oldDate = "${today.minusDays(15)} 12:00:00"
        ykt.tradesValue = listOf(
            YktTrade("R-1", "食堂", -1000, recentDate, isRecharge = 0, payWay = 2),
            YktTrade("O-1", "旧消费1", -500, oldDate, isRecharge = 0, payWay = 2),
            YktTrade("O-2", "旧消费2", -600, oldDate, isRecharge = 0, payWay = 2),
            YktTrade("O-3", "旧消费3", -700, oldDate, isRecharge = 0, payWay = 2),
        )
        val vm1 = newVm()
        vm1.submitYktLogin("2023123456", "pwd")
        assertEquals(4, vm1.uiState.value.ykt.trades.size)

        // Rebuild from offline cache, fail network, switch to 7 days
        ykt.tradeFailure = OnlineException("网络异常")
        val vm2 = newVm()
        assertTrue(vm2.uiState.value.ykt.tradesFromCache)
        vm2.selectYktTradeDays(7)
        val state = vm2.uiState.value.ykt
        assertEquals(7, state.tradesDays)
        assertEquals(1, state.trades.size)
        assertEquals(1, state.tradesTotal)
        assertEquals("R-1", state.trades.single().tradeNo)
    }

    // -------------------------------------------------------------------------
    // #23 [P2] 30 天查询进行中立即请求 90 天不会被丢弃
    // -------------------------------------------------------------------------
    @Test
    fun `audit 23 selecting 90d while 30d trades load is in flight still executes 90d query`() {
        val firstGate = CompletableDeferred<YktTradePage>()
        val requestedDays = mutableListOf<Int>()
        val racingYkt = object : YktRemote by ykt {
            override suspend fun tradeList(session: YktSession, days: Int, pageNum: Int, pageSize: Int): YktTradePage {
                requestedDays += days
                if (days == 30) return firstGate.await()
                return YktTradePage(
                    items = listOf(YktTrade("T-90", "90天账单", -900, "2026-10-05 12:00:00")),
                    total = 1,
                )
            }
        }
        val vm = newVm(yktRemote = racingYkt)
        vm.submitYktLogin("2023123456", "pwd")
        // 30d load is still in flight; immediately enter SpendingStats and select 90d
        vm.selectYktTradeDays(90)

        firstGate.complete(YktTradePage(listOf(YktTrade("T-30", "30天账单", -300, "2026-12-20 12:00:00")), 1))
        assertEquals(90, vm.uiState.value.ykt.tradesDays)
        assertEquals(90, vm.uiState.value.ykt.tradesDataDays)
        assertEquals("T-90", vm.uiState.value.ykt.trades.single().tradeNo)
        assertTrue(90 in requestedDays)
    }

    // -------------------------------------------------------------------------
    // #24 [P3] 超过 300 笔（如 305 笔）一卡通账单完整分页拉取
    // -------------------------------------------------------------------------
    @Test
    fun `audit 24 ykt trades loads all 305 trades beyond 3 pages`() {
        val all305 = (1..305).map { idx ->
            YktTrade("T-$idx", "消费$idx", -100, "2026-12-20 12:00:00", isRecharge = 0, payWay = 2)
        }
        val pagedYkt = object : YktRemote by ykt {
            override suspend fun tradeList(session: YktSession, days: Int, pageNum: Int, pageSize: Int): YktTradePage {
                val from = (pageNum - 1) * pageSize
                if (from >= all305.size) return YktTradePage(emptyList(), all305.size)
                val slice = all305.subList(from, minOf(from + pageSize, all305.size))
                return YktTradePage(slice, all305.size)
            }
        }
        val vm = newVm(yktRemote = pagedYkt)
        vm.submitYktLogin("2023123456", "pwd")
        assertEquals(305, vm.uiState.value.ykt.trades.size)
        assertEquals(305, vm.uiState.value.ykt.tradesTotal)
    }

    // -------------------------------------------------------------------------
    // #25 & #26 [P2] 近 90 天跨越 4 个自然月完整拉取；单月失败保留旧记录并暴露错误
    // -------------------------------------------------------------------------
    @Test
    fun `audit 25 and 26 recentBillMonths covers 4 calendar months and partial failure preserves existing bills`() {
        val months = QzxyFeatureController.recentBillMonths(today = LocalDate.of(2026, 12, 21), windowDays = 90)
        assertEquals(listOf("2026-12", "2026-11", "2026-10", "2026-09"), months)

        val crossYear = QzxyFeatureController.recentBillMonths(today = LocalDate.of(2027, 1, 15), windowDays = 90)
        assertEquals(listOf("2027-01", "2026-12", "2026-11", "2026-10"), crossYear)

        // Partial month failure preserves previous month data and records projectBillErrors
        val curYm = YearMonth.now().format(DateTimeFormatter.ofPattern("yyyy-MM"))
        var failCurrentMonth = false
        val partialQzxy = object : QzxyRemote by qzxy {
            override suspend fun bills(session: QzxySession, month: String): List<QzxyBill> {
                if (failCurrentMonth && month == curYm) throw OnlineException("当月查询超时")
                return qzxy.bills(session, month)
            }
        }
        val vm = newVm(qzxyRemote = partialQzxy)
        vm.submitQzxyLogin("13800001111", "pwd")
        assertEquals(3, vm.uiState.value.qzxy.projectBills.size)
        assertTrue(vm.uiState.value.qzxy.projectBillErrors.isEmpty())

        failCurrentMonth = true
        vm.loadAllProjectBills(force = true)
        assertEquals(3, vm.uiState.value.qzxy.projectBills.size)
        assertTrue(vm.uiState.value.qzxy.projectBillErrors.containsKey("905"))
    }

    // -------------------------------------------------------------------------
    // #27 [P3] 前一本书延迟失败不覆盖后一本书的加载态与错误提示
    // -------------------------------------------------------------------------
    @Test
    fun `audit 27 stale book detail failure does not overwrite newer book loading state`() {
        val bookAGate = CompletableDeferred<LibraryBookDetail>()
        val bookBGate = CompletableDeferred<LibraryBookDetail>()
        val delayedLib = object : LibraryRemote by library {
            override suspend fun book(session: LibraryWebSession, id: String): LibraryBookDetail =
                if (id == "BOOK-A") bookAGate.await() else bookBGate.await()
        }
        val vm = newVm(libraryRemote = delayedLib)
        vm.submitLibraryLogin("20230001", "web", "opac")

        vm.loadLibraryBook("BOOK-A")
        vm.loadLibraryBook("BOOK-B")
        assertEquals("BOOK-B", vm.uiState.value.library.selectedBookId)
        assertTrue(vm.uiState.value.library.bookLoading)

        bookAGate.completeExceptionally(IllegalStateException("甲书网络错误"))
        assertTrue(vm.uiState.value.library.bookLoading)
        assertNull(vm.uiState.value.library.bookError)

        bookBGate.complete(
            LibraryBookDetail(
                id = "BOOK-B",
                title = "乙书",
                author = "作者",
                isbn = "ISBN",
                callNumber = "TP2",
                clc = "TP",
                publisher = "社",
                publishDate = "2024",
                holdings = listOf(LibraryHolding(location = "一楼", callNumber = "TP2", barcode = "1")),
            ),
        )
        assertFalse(vm.uiState.value.library.bookLoading)
        assertEquals("乙书", vm.uiState.value.library.selectedBook?.title)
        assertNull(vm.uiState.value.library.bookError)
    }

    // -------------------------------------------------------------------------
    // #28 [P3] 批量查在馆遇到登录失效时及时失效会话并提示重登
    // -------------------------------------------------------------------------
    @Test
    fun `audit 28 batch availability check surfaces session expiry instead of swallowing error`() {
        val vm = newVm()
        vm.submitLibraryLogin("20230001", "web", "opac")
        library.searchResultsValue = listOf(
            LibraryBookResult("B1", "测试书1", "O1", "作者", "社", "2023"),
            LibraryBookResult("B2", "测试书2", "O2", "作者", "社", "2023"),
        )
        vm.searchLibraryBooks("测试")
        assertEquals(2, vm.uiState.value.library.searchResults.size)

        library.bookFailure = LibraryAuthRequiredException("登录已过期")
        vm.checkLibraryPageAvailability()
        assertFalse(vm.uiState.value.library.sessionValid)
        assertFalse(vm.uiState.value.library.checkingAvailability)
        assertEquals("测试", vm.uiState.value.library.searchQuery)
    }
}
