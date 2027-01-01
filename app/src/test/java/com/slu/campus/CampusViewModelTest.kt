package com.slu.campus

import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import androidx.test.core.app.ApplicationProvider
import com.slu.campus.data.ReminderSettings
import com.slu.campus.data.ClassReminderMode
import com.slu.campus.data.MainTab
import com.slu.campus.data.AppearanceConfig
import com.slu.campus.data.GlassStyle
import com.slu.campus.data.ThemeMode
import com.slu.campus.data.ThemePalette
import com.slu.campus.data.TimetableAppearance
import com.slu.campus.online.LifeCategory
import com.slu.campus.online.LibraryAuthRequiredException
import com.slu.campus.online.LibraryBookResult
import com.slu.campus.online.LibraryFirstLoginChallenge
import com.slu.campus.online.LibraryFirstLoginRequiredException
import com.slu.campus.online.LibraryHistoryItem
import com.slu.campus.online.LibraryLoginException
import com.slu.campus.online.LibraryLoan
import com.slu.campus.online.OnlineException
import com.slu.campus.online.OnlineStore
import com.slu.campus.online.QzxyConsumeResult
import com.slu.campus.online.QzxyBill
import com.slu.campus.online.QzxyAlipayResult
import com.slu.campus.online.QzxyDeviceInfo
import com.slu.campus.online.QzxyDownRateResult
import com.slu.campus.online.QzxyRechargeChannel
import com.slu.campus.online.QzxyRechargeOptions
import com.slu.campus.online.QzxyRechargePackage
import com.slu.campus.online.QzxyProject
import com.slu.campus.online.QzxySession
import com.slu.campus.online.QzxyUsingOrder
import com.slu.campus.online.QzxyWallet
import com.slu.campus.online.WasherStartData
import com.slu.campus.online.WasherStartResponse
import com.slu.campus.online.WasherStatus
import com.slu.campus.online.XqeTerm
import com.slu.campus.online.YktBalance
import com.slu.campus.online.ble.BleConnectResult
import com.slu.campus.online.ble.BleDeviceState
import com.slu.campus.ui.CampusViewModel
import com.slu.campus.ui.DetailRoute
import com.slu.campus.ui.LifeUsageState
import com.slu.campus.ui.QzxyPaymentLaunch
import com.slu.campus.widget.LibraryReminderScheduler
import com.slu.campus.widget.ReminderNotifications
import com.slu.campus.widget.ReminderScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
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
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CampusViewModelTest {

    private lateinit var app: Application
    private lateinit var qzxy: FakeQzxyRemoteForTests
    private lateinit var xqe: FakeXqeRemoteForTests
    private lateinit var ykt: FakeYktRemoteForTests
    private lateinit var library: FakeLibraryRemoteForTests
    private lateinit var viewModel: CampusViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        app = ApplicationProvider.getApplicationContext()
        listOf("slu_online_prefs", "slu_secure_store", "slu_campus_prefs", "slu_offline_cache").forEach { name ->
            app.getSharedPreferences(name, 0).edit().clear().commit()
        }
        qzxy = FakeQzxyRemoteForTests()
        xqe = FakeXqeRemoteForTests()
        ykt = FakeYktRemoteForTests()
        library = FakeLibraryRemoteForTests()
        viewModel = newViewModel()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun newViewModel(): CampusViewModel =
        CampusViewModel(
            app,
            qzxy,
            xqe,
            OnlineStore(app),
            autoSync = false,
            bleClient = FakeBleClientForTests(),
            yktRemote = ykt,
            libraryRemote = library,
        )

    private fun loginQzxy() {
        viewModel.submitQzxyLogin("13800001111", "secret")
        assertTrue(viewModel.uiState.value.qzxy.isLoggedIn)
    }

    private fun bindSampleDevices() {
        qzxy.deviceByMac["AABBCCDDEE01"] = sampleShowerDevice()
        qzxy.deviceByMac["AABBCCDDEE02"] = sampleDrinkingDevice()
        qzxy.deviceByMac["AABBCCDDEE03"] = sampleWasherDevice()
        viewModel.submitDeviceCode("KLCXKJ-Water,M,AABBCCDDEE01")
        viewModel.closeDetail()
        viewModel.submitDeviceCode("AA:BB:CC:DD:EE:02")
        viewModel.closeDetail()
        viewModel.submitDeviceCode("AABBCCDDEE03")
    }

    @Test
    fun `qzxy password login syncs wallet profile bills and persists`() {
        loginQzxy()
        assertEquals("13800001111", qzxy.lastLoginPhone)
        assertEquals("secret", qzxy.lastLoginPassword)
        val state = viewModel.uiState.value
        assertEquals(MainTab.LIFE, state.tab)
        assertNull(state.detail)
        assertEquals("login-code-1", state.qzxy.session?.loginCode)
        assertEquals(268.50, state.qzxy.wallet!!.balance, 0.0)
        assertEquals("林知夏", state.qzxy.accountName)
        assertEquals("2023123456", state.qzxy.studentNumber)
        assertEquals("测试大学", state.qzxy.schoolName)
        assertTrue(state.qzxy.billsLoaded)
        assertEquals(3, state.qzxy.bills.size)
        assertTrue(state.qzxy.hasStoredPassword)
        assertTrue(state.qzxy.loading.isEmpty())

        val reloaded = newViewModel().uiState.value.qzxy
        assertTrue(reloaded.isLoggedIn)
        assertTrue(reloaded.hasStoredPassword)
        assertEquals("测试大学", reloaded.schoolName)
        assertEquals("林知夏", reloaded.accountName)
        assertEquals("login-code-1", reloaded.session?.loginCode)

        viewModel.logoutQzxy()
        assertFalse(viewModel.uiState.value.qzxy.isLoggedIn)
        assertTrue(viewModel.uiState.value.qzxy.devices.isEmpty())
        assertFalse(newViewModel().uiState.value.qzxy.isLoggedIn)
    }

    @Test
    fun `qzxy sms login requests codes and stores session without a password`() {
        viewModel.requestQzxySmsCode("13800001111")
        assertEquals(1, qzxy.smsRequestCount)
        assertEquals(1L, viewModel.uiState.value.qzxy.smsRequestId)
        viewModel.requestQzxySmsCode("13800001111")
        assertEquals(2L, viewModel.uiState.value.qzxy.smsRequestId)

        viewModel.submitQzxySmsLogin("13800001111", "123456")
        val qzxyState = viewModel.uiState.value.qzxy
        assertTrue(qzxyState.isLoggedIn)
        assertTrue(qzxyState.session!!.loginCode.startsWith("sms-login"))
        assertFalse(qzxyState.hasStoredPassword)
        assertEquals(268.50, qzxyState.wallet!!.balance, 0.0)
    }

    @Test
    fun `qzxy login rejects invalid phone before calling remote`() {
        viewModel.submitQzxyLogin("123", "secret")
        assertEquals(0, qzxy.loginCalls)
        assertNotNull(viewModel.uiState.value.qzxy.authError)
        viewModel.submitQzxySmsLogin("13800001111", "1")
        assertNotNull(viewModel.uiState.value.qzxy.authError)
        assertEquals(0, qzxy.loginCalls)
    }

    @Test
    fun `device binding classifies devices persists and rejects unsupported devices`() {
        loginQzxy()
        qzxy.deviceByMac["AABBCCDDEE01"] = sampleShowerDevice()
        qzxy.deviceByMac["AABBCCDDEE02"] = sampleDrinkingDevice()
        qzxy.deviceByMac["AABBCCDDEE03"] = sampleWasherDevice()
        qzxy.deviceByMac["AABBCCDDEE04"] = sampleShowerDevice("AABBCCDDEE04").copy(
            deviceName = "吹风机-洗漱间",
            bigTypeId = 7,
            snCode = "SN-HAIR-001",
            deviceId = 18227,
            smallTypeId = 58,
            communicationTypeId = 5,
        )
        qzxy.deviceByMac["AABBCCDDEE05"] = sampleShowerDevice("AABBCCDDEE05").copy(projectId = "999")
        qzxy.deviceByMac["AABBCCDDEE06"] = sampleShowerDevice("AABBCCDDEE06").copy(
            deviceName = "吹风机-蓝牙",
            bigTypeId = 7,
            snCode = "SN-HAIR-BLE",
            deviceId = 18228,
            isBle = true,
        )

        viewModel.submitDeviceCode("KLCXKJ-Water,M,AABBCCDDEE01")
        assertEquals(1, viewModel.uiState.value.qzxy.devices.size)
        assertEquals(LifeCategory.SHOWER, viewModel.uiState.value.qzxy.selectedDevice(LifeCategory.SHOWER)?.category)
        assertEquals(DetailRoute.LifeDevice(LifeCategory.SHOWER), viewModel.uiState.value.detail)
        viewModel.closeDetail()

        viewModel.submitDeviceCode("AA:BB:CC:DD:EE:02")
        assertEquals(LifeCategory.DRINKING, viewModel.uiState.value.qzxy.selectedDevice(LifeCategory.DRINKING)?.category)
        assertEquals(DetailRoute.LifeDevice(LifeCategory.DRINKING), viewModel.uiState.value.detail)
        viewModel.closeDetail()

        viewModel.submitDeviceCode("AABBCCDDEE03")
        assertEquals(LifeCategory.WASHER, viewModel.uiState.value.qzxy.selectedDevice(LifeCategory.WASHER)?.category)
        assertEquals(DetailRoute.Washer, viewModel.uiState.value.detail)
        viewModel.closeDetail()

        viewModel.submitDeviceCode("not-a-device-code")
        assertNotNull(viewModel.uiState.value.qzxy.deviceError)
        assertEquals(3, viewModel.uiState.value.qzxy.devices.size)

        viewModel.submitDeviceCode("AABBCCDDEE04")
        assertEquals(LifeCategory.HAIR_DRYER, viewModel.uiState.value.qzxy.selectedDevice(LifeCategory.HAIR_DRYER)?.category)
        assertEquals(DetailRoute.HairDryer, viewModel.uiState.value.detail)
        viewModel.closeDetail()
        viewModel.submitDeviceCode("AABBCCDDEE06")
        assertTrue(viewModel.uiState.value.qzxy.deviceError!!.contains("蓝牙直连吹风机"))
        viewModel.submitDeviceCode("AABBCCDDEE05")
        assertTrue(viewModel.uiState.value.qzxy.deviceError!!.contains("其他校园项目"))
        assertEquals(4, viewModel.uiState.value.qzxy.devices.size)

        val reloaded = newViewModel().uiState.value.qzxy
        assertTrue(reloaded.isLoggedIn)
        assertEquals(4, reloaded.devices.size)
        assertEquals("AABBCCDDEE03", reloaded.selectedDevice(LifeCategory.WASHER)?.macAddress)
        assertEquals("AABBCCDDEE04", reloaded.selectedDevice(LifeCategory.HAIR_DRYER)?.macAddress)
    }

    @Test
    fun `nearby Bluetooth label lookup resolves server location without binding the device`() {
        loginQzxy()
        qzxy.deviceByMac["AABBCCDDEE01"] = sampleShowerDevice()
        viewModel.resolveNearbyBleDeviceLabel("AA:BB:CC:DD:EE:01")
        val state = viewModel.uiState.value.qzxy
        assertEquals("东区 3号楼 5层 512", state.nearbyBleLabels["AABBCCDDEE01"])
        assertTrue(state.devices.isEmpty())

        viewModel.resolveNearbyBleDeviceLabel("AABBCCDDEE99")
        assertFalse(viewModel.uiState.value.qzxy.nearbyBleLabels.containsKey("AABBCCDDEE99"))
        viewModel.clearNearbyBleHints()
        assertTrue(viewModel.uiState.value.qzxy.nearbyBleLabels.isEmpty())
    }

    @Test
    fun `shower refresh start stop and occupied flows use confirmed controller semantics`() {
        loginQzxy()
        qzxy.deviceByMac["AABBCCDDEE01"] = sampleShowerDevice()
        viewModel.submitDeviceCode("AABBCCDDEE01")
        viewModel.closeDetail()

        qzxy.usingQueue.add(null)
        viewModel.refreshLifeUsage(LifeCategory.SHOWER)
        assertEquals(LifeUsageState.Idle, viewModel.uiState.value.qzxy.usage[LifeCategory.SHOWER])

        qzxy.usingQueue.add(null)
        qzxy.downResultQueue.add(
            QzxyDownRateResult(
                orderNo = "ORDER-1",
                state = 1,
                result = 0,
                preDeductMoneyRaw = 0.0,
                autoDisConSeconds = 600,
                deviceSnCode = "SN-SHOWER-001",
            ),
        )
        viewModel.startLifeWater(LifeCategory.SHOWER)
        val mine = viewModel.uiState.value.qzxy.usage[LifeCategory.SHOWER] as? LifeUsageState.Mine
        assertNotNull(mine)
        assertEquals("ORDER-1", mine!!.order.orderNo)
        assertEquals(600, mine.autoDisConSeconds)
        assertNotNull(mine.startedAtMs)
        assertEquals(1, qzxy.startWaterCalls)
        assertTrue(viewModel.uiState.value.qzxy.loading.none { it.startsWith("start_") })
        val scheduled = ReminderScheduler.loadScheduleSnapshot(app, nowMs = mine.startedAtMs!!)
        assertTrue(scheduled.activeDeviceSummary.orEmpty().contains("热水器"))

        qzxy.usingQueue.add(null)
        qzxy.consumeQueue.add(QzxyConsumeResult(0.04, "2026-12-19 15:06:27", "ORDER-1"))
        viewModel.stopLifeWater(LifeCategory.SHOWER)
        assertEquals(LifeUsageState.Idle, viewModel.uiState.value.qzxy.usage[LifeCategory.SHOWER])
        assertEquals(1, qzxy.closeOrderCalls)
        assertEquals(1, qzxy.consumeResultCalls)
        assertNull(ReminderScheduler.loadScheduleSnapshot(app).activeDeviceSummary)

        qzxy.usingQueue.add(QzxyUsingOrder(orderNo = "OTHER-ORDER", isOwner = false, snCode = "SN-SHOWER-001"))
        viewModel.startLifeWater(LifeCategory.SHOWER)
        val occupied = viewModel.uiState.value.qzxy.usage[LifeCategory.SHOWER] as? LifeUsageState.Occupied
        assertNotNull(occupied)
        assertEquals(1, qzxy.startWaterCalls)
    }

    @Test
    fun `stopping drinking water posts a system notification with actual cost`() {
        org.robolectric.Shadows.shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        loginQzxy()
        val device = sampleDrinkingDevice()
        qzxy.deviceByMac[device.macAddress] = device
        viewModel.submitDeviceCode(device.macAddress)

        viewModel.refreshLifeUsage(LifeCategory.DRINKING)
        qzxy.usingQueue.add(null)
        qzxy.downResultQueue.add(
            QzxyDownRateResult(
                orderNo = "DRINK-ORDER-1",
                state = 1,
                result = 0,
                preDeductMoneyRaw = 1000.0,
                autoDisConSeconds = 120,
                deviceSnCode = device.snCode,
            ),
        )
        viewModel.startLifeWater(LifeCategory.DRINKING)
        assertTrue(viewModel.uiState.value.qzxy.usage[LifeCategory.DRINKING] is LifeUsageState.Mine)
        viewModel.updateReminderSettings(ReminderSettings(deviceReminderEnabled = false))

        qzxy.usingQueue.add(null)
        qzxy.consumeQueue.add(QzxyConsumeResult(0.12, "2026-12-25 21:40:00", "DRINK-ORDER-1"))
        viewModel.stopLifeWater(LifeCategory.DRINKING)
        assertEquals(LifeUsageState.Idle, viewModel.uiState.value.qzxy.usage[LifeCategory.DRINKING])

        val manager = app.getSystemService(NotificationManager::class.java)
        val notifications = org.robolectric.Shadows.shadowOf(manager).allNotifications
        val finished = notifications.lastOrNull {
            it.channelId == ReminderNotifications.CHANNEL_WATER_FINISHED &&
                it.extras.getString(Notification.EXTRA_TITLE).orEmpty().contains("喝水已结束")
        }
        assertNotNull("Expected a water finished notification", finished)
        val title = finished!!.extras.getString(Notification.EXTRA_TITLE).orEmpty()
        val text = finished.extras.getString(Notification.EXTRA_TEXT).orEmpty()
        assertTrue("title=$title", title.contains("¥0.12"))
        assertTrue("text=$text", text.contains("¥0.12"))
        assertTrue("text=$text", text.contains(device.displayName))
    }

    @Test
    fun `washer refresh modes and start flows update status`() {
        loginQzxy()
        qzxy.deviceByMac["AABBCCDDEE03"] = sampleWasherDevice()
        viewModel.submitDeviceCode("AABBCCDDEE03")
        assertEquals(DetailRoute.Washer, viewModel.uiState.value.detail)

        qzxy.washerStatusQueue.add(WasherStatus(isOwner = true))
        viewModel.refreshWasher()
        assertFalse(viewModel.uiState.value.qzxy.washer.ownStatus!!.looksActive)
        assertNull(viewModel.uiState.value.qzxy.washer.busy)
        assertNotNull(viewModel.uiState.value.qzxy.washer.refreshedAtMs)

        viewModel.loadWasherModes()
        assertEquals(2, viewModel.uiState.value.qzxy.washer.modes.size)
        assertEquals("AABBCCDDEE03", viewModel.uiState.value.qzxy.washer.modesDeviceKey)

        qzxy.startWasherResponse = WasherStartResponse(false, WasherStartData(orderKey = "W-9"), "成功")
        qzxy.washerStatusQueue.add(WasherStatus()) // recheck at confirmation before submission
        qzxy.washerStatusQueue.add(
            WasherStatus(
                isOwner = true,
                modeName = "标准洗",
                orderKey = "W-9",
                modeTimeSeconds = 2400,
                remainingSeconds = 2390,
                liquidOrderStatus = 0,
                statusDisplay = "运行中",
            ),
        )
        val mode = viewModel.uiState.value.qzxy.washer.modes.first()
        viewModel.startWasher(mode)
        val status = viewModel.uiState.value.qzxy.washer.ownStatus!!
        assertTrue(status.isRunning)
        assertEquals("W-9", status.orderKey)
        assertEquals(1, qzxy.startWasherCalls)
        assertEquals(29, qzxy.lastWasherModeId)
        assertNull(viewModel.uiState.value.qzxy.washer.busy)
    }

    @Test
    fun calendarJumpUsesTheRequestedWeekWithoutLoadingAnIntermediateWeek() {
        viewModel.selectXqeSchool(xqe.schoolsList.first())
        viewModel.submitXqeLogin("student", "sample")
        viewModel.selectXqeTerm(viewModel.uiState.value.xqe.terms.first { !it.isCurrent })
        xqe.weekRequests.clear()
        viewModel.openDetail(DetailRoute.SchoolCalendar)
        viewModel.openTimetableDay(8, 3)
        assertNull(viewModel.uiState.value.detail)
        assertEquals(MainTab.TIMETABLE, viewModel.uiState.value.tab)
        assertEquals(8, viewModel.uiState.value.xqe.week?.week)
        assertEquals(3, viewModel.uiState.value.xqe.selectedDay)
        assertFalse(xqe.weekRequests.contains("20260" to 5))
    }

    @Test
    fun `xiqueer bind switches terms and weeks relogins on expiry and logs out`() {
        viewModel.loadXqeSchools()
        assertEquals(2, viewModel.uiState.value.xqe.schools.size)
        viewModel.updateXqeSchoolQuery("测试")
        assertEquals(1, viewModel.uiState.value.xqe.filteredSchools().size)
        val school = viewModel.uiState.value.xqe.filteredSchools().first()
        viewModel.selectXqeSchool(school)
        assertEquals(school, viewModel.uiState.value.xqe.selectedSchool)
        viewModel.submitXqeLogin("2024001", "xqe-secret")

        val bound = viewModel.uiState.value
        assertEquals(MainTab.TIMETABLE, bound.tab)
        assertTrue(bound.xqe.isBound)
        assertEquals("token-1", bound.xqe.session?.token)
        assertEquals("测试学院", bound.xqe.session?.schoolName)
        assertEquals("xqe-secret", xqe.lastLoginPassword)
        assertEquals(2, bound.xqe.terms.size)
        assertEquals("20260", bound.xqe.selectedTerm?.code)
        assertEquals(5, bound.xqe.currentWeek)
        assertEquals(5, bound.xqe.selectedWeek)
        assertEquals(18, bound.xqe.maxWeek)
        assertEquals(LocalDate.now().dayOfWeek.value, bound.xqe.selectedDay)
        assertEquals(5, bound.xqe.week?.week)
        assertEquals(10, bound.xqe.periodTimes.size)
        assertEquals(listOf("20260" to 1, "20260" to 5), xqe.weekRequests)

        viewModel.selectXqeWeek(3)
        assertEquals(3, viewModel.uiState.value.xqe.selectedWeek)
        assertEquals(3, viewModel.uiState.value.xqe.week?.week)
        assertEquals("20260" to 3, xqe.weekRequests.last())

        xqe.expireNextWeek = true
        viewModel.refreshXqeTimetable(announce = false)
        assertEquals(2, xqe.loginCalls)
        assertEquals(3, viewModel.uiState.value.xqe.week?.week)
        assertEquals("token-2", viewModel.uiState.value.xqe.session?.token)
        assertTrue(viewModel.uiState.value.xqe.isBound)

        val nonCurrent = XqeTerm("20261", "2026-2027学年第二学期", isCurrent = false)
        viewModel.selectXqeTerm(nonCurrent)
        assertEquals("20261", viewModel.uiState.value.xqe.selectedTerm?.code)
        assertEquals(1, viewModel.uiState.value.xqe.selectedWeek)
        assertEquals(1, viewModel.uiState.value.xqe.week?.week)
        assertEquals("20261" to 1, xqe.weekRequests.last())

        viewModel.selectXqeWeek(2)
        assertEquals(2, viewModel.uiState.value.xqe.selectedWeek)
        assertEquals(2, viewModel.uiState.value.xqe.week?.week)

        val reloaded = newViewModel().uiState.value.xqe
        assertTrue(reloaded.isBound)
        assertEquals("token-2", reloaded.session?.token)
        assertTrue(reloaded.hasStoredPassword)

        viewModel.logoutXqe()
        assertFalse(viewModel.uiState.value.xqe.isBound)
        assertNull(viewModel.uiState.value.xqe.week)
        assertTrue(viewModel.uiState.value.xqe.terms.isEmpty())
        assertFalse(newViewModel().uiState.value.xqe.isBound)
    }

    @Test
    fun `qzxy expired session clears login and devices on refresh`() {
        loginQzxy()
        qzxy.deviceByMac["AABBCCDDEE01"] = sampleShowerDevice()
        viewModel.submitDeviceCode("AABBCCDDEE01")
        val before = viewModel.uiState.value.qzxy
        assertTrue(before.devices.isNotEmpty())

        qzxy.walletFailure = OnlineException("登录已失效，请重新登录", code = 401, sessionExpired = true)
        viewModel.refreshQzxy()
        val after = viewModel.uiState.value.qzxy
        assertFalse(after.isLoggedIn)
        assertTrue(after.sessionExpired)
        assertTrue(after.devices.isEmpty())
        assertFalse(after.hasStoredPassword)
        assertFalse(newViewModel().uiState.value.qzxy.isLoggedIn)
    }

    @Test
    fun `campus card syncs and recharge defaults to campus channel browser flow`() {
        loginQzxy()
        val synced = viewModel.uiState.value.qzxy
        assertEquals(88.60, synced.campusCard?.amountYuan!!, 0.001)
        assertTrue(synced.campusCardLoaded)
        assertNull(synced.campusCardError)

        viewModel.loadRechargeOptions()
        val loaded = viewModel.uiState.value.qzxy.recharge
        assertTrue(loaded.loaded)
        assertEquals(
            listOf(QzxyRechargeChannel.CAMPUS, QzxyRechargeChannel.ALIPAY, QzxyRechargeChannel.JUHE),
            loaded.channels,
        )
        assertEquals(QzxyRechargeChannel.CAMPUS, loaded.selectedChannel)
        assertEquals(101L, loaded.selectedPackageId)
        assertEquals(3, loaded.packages.size)
        assertEquals("充值到账以学校一卡通系统为准", loaded.noSaveMessage)

        viewModel.selectRechargePackage(102L)
        viewModel.submitRecharge()
        val submitted = viewModel.uiState.value.qzxy.recharge
        assertEquals(1, qzxy.rechargeOrderCalls)
        assertEquals(QzxyRechargeChannel.CAMPUS, qzxy.lastRechargeChannel)
        assertEquals("20", qzxy.lastRechargeAmount)
        assertTrue(submitted.awaitingConfirmation)
        assertFalse(submitted.placing)
        val launch = submitted.paymentLaunch as QzxyPaymentLaunch.Browser
        assertTrue(launch.campusChannel)
        assertEquals("https://campus.example.test/recharge?order=R1", launch.url)

        viewModel.ackPaymentLaunch(launch.requestId)
        assertNull(viewModel.uiState.value.qzxy.recharge.paymentLaunch)
        assertTrue(viewModel.uiState.value.qzxy.recharge.awaitingConfirmation)

        viewModel.refreshAfterRecharge()
        val refreshed = viewModel.uiState.value.qzxy.recharge
        assertFalse(refreshed.awaitingConfirmation)
        assertNull(refreshed.error)
        assertTrue(viewModel.uiState.value.qzxy.loading.isEmpty())
    }

    @Test
    fun `alipay recharge launch completes with notice and refreshes server balance`() {
        loginQzxy()
        viewModel.loadRechargeOptions()
        viewModel.selectRechargeChannel(QzxyRechargeChannel.ALIPAY)
        viewModel.submitRecharge()
        val paying = viewModel.uiState.value.qzxy.recharge
        assertTrue(paying.paying)
        val launch = paying.paymentLaunch as QzxyPaymentLaunch.Alipay
        assertTrue(launch.orderInfo.contains("sign="))
        assertEquals(1, qzxy.rechargeOrderCalls)
        assertEquals(QzxyRechargeChannel.ALIPAY, qzxy.lastRechargeChannel)

        viewModel.ackPaymentLaunch(launch.requestId)
        viewModel.completeAlipayPayment(launch.requestId, "9000")
        val completed = viewModel.uiState.value.qzxy.recharge
        assertFalse(completed.paying)
        assertEquals(QzxyAlipayResult.SUCCESS.notice, completed.notice)
        assertNull(completed.paymentLaunch)
        assertTrue(viewModel.uiState.value.qzxy.loading.isEmpty())
    }

    @Test
    fun `recharge open failure and order failure surface server or local error`() {
        loginQzxy()
        viewModel.loadRechargeOptions()
        viewModel.selectRechargeChannel(QzxyRechargeChannel.JUHE)
        viewModel.submitRecharge()
        val launch = viewModel.uiState.value.qzxy.recharge.paymentLaunch as QzxyPaymentLaunch.Browser
        viewModel.notifyPaymentOpenFailed(launch.requestId, "无法打开充值页面")
        val failed = viewModel.uiState.value.qzxy.recharge
        assertFalse(failed.awaitingConfirmation)
        assertEquals("无法打开充值页面", failed.error)
        assertNull(failed.paymentLaunch)

        qzxy.rechargeOrderFailure = OnlineException("签名错误")
        viewModel.selectRechargeChannel(QzxyRechargeChannel.ALIPAY)
        viewModel.submitRecharge()
        val orderFailed = viewModel.uiState.value.qzxy.recharge
        assertFalse(orderFailed.placing)
        assertTrue(orderFailed.error!!.contains("签名错误"))
    }

    @Test
    fun `schools without campus channel show available wallet channels or empty error`() {
        qzxy.rechargeOptionsValue = QzxyRechargeOptions(payWays = listOf("2"), notice = null)
        loginQzxy()
        viewModel.loadRechargeOptions()
        val onlyAlipay = viewModel.uiState.value.qzxy.recharge
        assertEquals(listOf(QzxyRechargeChannel.ALIPAY), onlyAlipay.channels)
        assertEquals(QzxyRechargeChannel.ALIPAY, onlyAlipay.selectedChannel)
        assertNull(onlyAlipay.error)

        qzxy.rechargeOptionsValue = QzxyRechargeOptions(payWays = emptyList(), notice = null)
        viewModel.loadRechargeOptions(force = true)
        val none = viewModel.uiState.value.qzxy.recharge
        assertTrue(none.channels.isEmpty())
        assertTrue(none.error!!.contains("未在趣智校园开通"))
    }

    @Test
    fun `bluetooth shower refresh start stop and channel switch flow`() {
        org.robolectric.Shadows.shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        val ble = FakeBleClientForTests()
        val vm = CampusViewModel(app, qzxy, xqe, OnlineStore(app), autoSync = false, bleClient = ble)
        vm.submitQzxyLogin("13800001111", "secret")
        qzxy.deviceByMac["AABBCCDDEE01"] = sampleShowerDevice().copy(
            isBle = true,
            bigTypeId = 4,
            smallTypeId = 1,
            deviceId = 3145,
        )
        vm.submitDeviceCode("AABBCCDDEE01")
        assertEquals(DetailRoute.LifeDevice(LifeCategory.SHOWER), vm.uiState.value.detail)
        assertTrue(vm.uiState.value.qzxy.selectedDevice(LifeCategory.SHOWER)!!.shouldUseBluetooth)

        val idleState = BleDeviceState("10", "1A2B3C4D", 0, 4, 5)
        ble.queryStates.add(idleState)
        vm.refreshLifeUsage(LifeCategory.SHOWER)
        assertEquals(LifeUsageState.Idle, vm.uiState.value.qzxy.usage[LifeCategory.SHOWER])
        assertTrue(vm.uiState.value.qzxy.ble.connected)
        assertNull(vm.uiState.value.qzxy.ble.error)
        assertEquals(0, qzxy.bluetoothRateCalls)

        ble.queryStates.add(idleState)
        vm.startLifeWater(LifeCategory.SHOWER)
        val mine = vm.uiState.value.qzxy.usage[LifeCategory.SHOWER] as LifeUsageState.Mine
        assertEquals("BLE-ORDER-1", mine.order.orderNo)
        assertEquals(1, qzxy.bluetoothRateCalls)
        assertEquals(1, ble.writeRateCalls)
        assertEquals(1, vm.uiState.value.qzxy.bleSessions.size)
        assertTrue(vm.uiState.value.qzxy.loading.isEmpty())

        ble.queryStates.add(idleState)
        vm.stopLifeWater(LifeCategory.SHOWER)
        assertEquals(LifeUsageState.Idle, vm.uiState.value.qzxy.usage[LifeCategory.SHOWER])
        assertTrue(vm.uiState.value.qzxy.bleSessions.isEmpty())
        assertEquals(1, ble.closeCalls)
        assertEquals(1, qzxy.bluetoothUploadCalls)
        assertTrue(vm.uiState.value.qzxy.loading.isEmpty())
        val manager = app.getSystemService(NotificationManager::class.java)
        val finished = org.robolectric.Shadows.shadowOf(manager).allNotifications.lastOrNull {
            it.channelId == ReminderNotifications.CHANNEL_WATER_FINISHED &&
                it.extras.getString(Notification.EXTRA_TITLE).orEmpty().contains("洗澡已结束")
        }
        assertNotNull("Expected BLE shower finish notification", finished)
        assertTrue(finished!!.extras.getString(Notification.EXTRA_TITLE).orEmpty().contains("¥0.04"))

        val device = vm.uiState.value.qzxy.selectedDevice(LifeCategory.SHOWER)!!
        vm.setShowerChannel(device, useBluetooth = false)
        assertFalse(vm.uiState.value.qzxy.selectedDevice(LifeCategory.SHOWER)!!.shouldUseBluetooth)
        assertEquals(LifeUsageState.Idle, vm.uiState.value.qzxy.usage[LifeCategory.SHOWER])
        assertTrue(vm.uiState.value.qzxy.ble.error == null)

        ble.queryStates.add(idleState)
        vm.setShowerChannel(vm.uiState.value.qzxy.selectedDevice(LifeCategory.SHOWER)!!, useBluetooth = true)
        assertTrue(vm.uiState.value.qzxy.selectedDevice(LifeCategory.SHOWER)!!.shouldUseBluetooth)
        assertTrue(vm.uiState.value.qzxy.ble.connected)
    }

    @Test
    fun `bluetooth no-service automatically falls back to cloud control`() {
        val ble = FakeBleClientForTests().apply { connectResult = BleConnectResult.NoService }
        val vm = CampusViewModel(app, qzxy, xqe, OnlineStore(app), autoSync = false, bleClient = ble)
        vm.submitQzxyLogin("13800001111", "secret")
        qzxy.deviceByMac["AABBCCDDEE01"] = sampleShowerDevice().copy(
            isBle = true,
            bigTypeId = 4,
            smallTypeId = 1,
            deviceId = 3145,
        )
        vm.submitDeviceCode("AABBCCDDEE01")
        vm.refreshLifeUsage(LifeCategory.SHOWER)
        val device = vm.uiState.value.qzxy.selectedDevice(LifeCategory.SHOWER)!!
        assertFalse(device.shouldUseBluetooth)
        assertEquals(false, device.blePreference)
        assertNull(vm.uiState.value.qzxy.ble.error)
        assertEquals(LifeUsageState.Idle, vm.uiState.value.qzxy.usage[LifeCategory.SHOWER])
        assertTrue(vm.uiState.value.qzxy.loading.isEmpty())
    }

    @Test
    fun `nearby ble binding retries derived ledger mac and stores bluetooth preference`() {
        loginQzxy()
        qzxy.deviceByMac["00158304D300"] = sampleShowerDevice("00158304D300").copy(
            isBle = null,
            realMac = null,
            bigTypeId = 4,
            smallTypeId = 1,
            deviceId = 3145,
        )
        // C0... is the air address; MacFormat derives the 00... ledger address as a second try.
        viewModel.submitDeviceCode("C0158304D300", fromBle = true)
        val device = viewModel.uiState.value.qzxy.selectedDevice(LifeCategory.SHOWER)!!
        assertEquals("00158304D300", device.macAddress)
        assertEquals(true, device.blePreference)
        assertTrue(device.shouldUseBluetooth)
        assertEquals(DetailRoute.LifeDevice(LifeCategory.SHOWER), viewModel.uiState.value.detail)
    }

    @Test
    fun `project switching isolates active wallet while devices from all projects stay bound`() {
        val projectA = QzxyProject("905", "测试大学洗浴", "洗浴")
        val projectB = QzxyProject("906", "测试大学洗衣饮水吹风", "洗衣饮水吹风")
        qzxy.projectsValue = listOf(projectA, projectB)
        qzxy.walletByProject["905"] = QzxyWallet(12.40, 10.0, 2.40)
        qzxy.walletByProject["906"] = QzxyWallet(26.32, 26.32, 0.0)
        qzxy.deviceByMac["AABBCCDDEE01"] = sampleShowerDevice().copy(projectId = "905")
        qzxy.deviceByMac["AABBCCDDEE03"] = sampleWasherDevice().copy(projectId = "906")

        loginQzxy()
        val initial = viewModel.uiState.value.qzxy
        assertEquals(2, initial.projects.size)
        assertEquals("905", initial.session?.projectId)
        assertEquals("测试大学洗浴", initial.currentProjectName)
        assertEquals("测试大学洗浴", initial.schoolName)
        assertEquals(12.40, initial.wallet!!.balance, 0.001)
        assertEquals(12.40, initial.projectWallets["905"]?.wallet?.balance ?: 0.0, 0.001)
        assertEquals(26.32, initial.projectWallets["906"]?.wallet?.balance ?: 0.0, 0.001)
        val contextCall = qzxy.switchProjectCalls

        viewModel.submitDeviceCode("AABBCCDDEE01")
        assertEquals(1, viewModel.uiState.value.qzxy.devices.size)
        viewModel.closeDetail()

        viewModel.switchQzxyProject(projectB)
        val afterSwitch = viewModel.uiState.value.qzxy
        assertEquals(contextCall + 1, qzxy.switchProjectCalls)
        assertEquals("906", qzxy.lastSwitchProjectId)
        assertEquals("906", afterSwitch.session?.projectId)
        assertEquals("测试大学洗衣饮水吹风", afterSwitch.currentProjectName)
        assertEquals("测试大学洗衣饮水吹风", afterSwitch.schoolName)
        assertEquals(1, afterSwitch.devices.size)
        assertEquals("SN-SHOWER-001", afterSwitch.selectedDevice(LifeCategory.SHOWER)?.snCode)
        assertEquals(26.32, afterSwitch.wallet!!.balance, 0.001)
        assertEquals(12.40, afterSwitch.projectWallets["905"]?.wallet?.balance ?: 0.0, 0.001)
        assertEquals(26.32, afterSwitch.projectWallets["906"]?.wallet?.balance ?: 0.0, 0.001)
        assertTrue(afterSwitch.loading.isEmpty())

        viewModel.submitDeviceCode("AABBCCDDEE03")
        assertEquals(2, viewModel.uiState.value.qzxy.devices.size)
        assertEquals("SN-WASH-001", viewModel.uiState.value.qzxy.selectedDevice(LifeCategory.WASHER)?.snCode)
        assertEquals("SN-SHOWER-001", viewModel.uiState.value.qzxy.selectedDevice(LifeCategory.SHOWER)?.snCode)
        viewModel.closeDetail()

        val callsBeforeBack = qzxy.switchProjectCalls
        viewModel.switchQzxyProject(projectA)
        val backToA = viewModel.uiState.value.qzxy
        assertEquals(callsBeforeBack + 1, qzxy.switchProjectCalls)
        assertEquals("905", backToA.session?.projectId)
        assertEquals("测试大学洗浴", backToA.schoolName)
        assertEquals(2, backToA.devices.size)
        assertEquals(setOf("SN-SHOWER-001", "SN-WASH-001"), backToA.devices.map { it.snCode }.toSet())
        assertEquals(12.40, backToA.wallet!!.balance, 0.001)

        val reloaded = newViewModel().uiState.value.qzxy
        assertEquals("905", reloaded.session?.projectId)
        assertTrue(reloaded.projects.any { it.projectId == "905" })
        assertEquals(2, reloaded.devices.size)
        assertEquals(setOf("SN-SHOWER-001", "SN-WASH-001"), reloaded.devices.map { it.snCode }.toSet())
        assertEquals("测试大学洗浴", reloaded.currentProjectName)
    }

    @Test
    fun `shower and laundry drinking hairdryer devices coexist across projects without changing active project`() {
        val projectA = QzxyProject("905", "测试大学洗浴", "洗浴")
        val projectB = QzxyProject("906", "测试大学洗衣饮水吹风", "洗衣饮水吹风")
        qzxy.projectsValue = listOf(projectA, projectB)
        qzxy.walletByProject["905"] = QzxyWallet(12.40, 10.0, 2.40)
        qzxy.walletByProject["906"] = QzxyWallet(26.32, 26.32, 0.0)
        qzxy.deviceByMac["AABBCCDDEE01"] = sampleShowerDevice().copy(projectId = "905")
        qzxy.deviceByMac["AABBCCDDEE02"] = sampleDrinkingDevice().copy(projectId = "906")
        qzxy.deviceByMac["AABBCCDDEE03"] = sampleWasherDevice().copy(projectId = "906")
        qzxy.deviceByMac["AABBCCDDEE04"] = sampleHairdryerDevice().copy(projectId = "906")

        loginQzxy()
        assertEquals("905", viewModel.uiState.value.qzxy.session?.projectId)
        listOf("AABBCCDDEE01", "AABBCCDDEE02", "AABBCCDDEE03", "AABBCCDDEE04").forEach { mac ->
            viewModel.submitDeviceCode(mac)
            assertEquals("Binding $mac must not change the active wallet project", "905", viewModel.uiState.value.qzxy.session?.projectId)
        }
        val state = viewModel.uiState.value.qzxy
        assertEquals(4, state.devices.size)
        assertEquals(setOf("905", "906"), state.devices.mapNotNull { it.projectId }.toSet())
        LifeCategory.entries.forEach { category ->
            assertNotNull("Expected selected $category device", state.selectedDevice(category))
        }
        assertEquals("SN-SHOWER-001", state.selectedDevice(LifeCategory.SHOWER)?.snCode)
        assertEquals("SN-DRINK-001", state.selectedDevice(LifeCategory.DRINKING)?.snCode)
        assertEquals("SN-WASH-001", state.selectedDevice(LifeCategory.WASHER)?.snCode)
        assertEquals("SN-HAIR-001", state.selectedDevice(LifeCategory.HAIR_DRYER)?.snCode)

        val restored = newViewModel().uiState.value.qzxy
        assertEquals("905", restored.session?.projectId)
        assertEquals(setOf("SN-SHOWER-001", "SN-DRINK-001", "SN-WASH-001", "SN-HAIR-001"), restored.devices.map { it.snCode }.toSet())
        LifeCategory.entries.forEach { category ->
            assertNotNull("Expected restored selected $category device", restored.selectedDevice(category))
        }
    }

    @Test
    fun `device operations use the owning project session while active wallet project remains unchanged`() {
        val projectA = QzxyProject("905", "测试大学洗浴", "洗浴")
        val projectB = QzxyProject("906", "测试大学洗衣饮水吹风", "洗衣饮水吹风")
        qzxy.projectsValue = listOf(projectA, projectB)
        qzxy.walletByProject["905"] = QzxyWallet(12.40, 10.0, 2.40)
        qzxy.walletByProject["906"] = QzxyWallet(26.32, 26.32, 0.0)
        qzxy.deviceByMac["AABBCCDDEE02"] = sampleDrinkingDevice().copy(projectId = "906")
        qzxy.deviceByMac["AABBCCDDEE03"] = sampleWasherDevice().copy(projectId = "906")
        loginQzxy()
        viewModel.submitDeviceCode("AABBCCDDEE02")
        viewModel.submitDeviceCode("AABBCCDDEE03")
        assertEquals("905", viewModel.uiState.value.qzxy.session?.projectId)

        qzxy.usingQueue.add(null)
        viewModel.refreshLifeUsage(LifeCategory.DRINKING)
        assertEquals("906", qzxy.lastQueryUsingProjectId)
        assertEquals("905", viewModel.uiState.value.qzxy.session?.projectId)
        assertEquals(LifeUsageState.Idle, viewModel.uiState.value.qzxy.usage[LifeCategory.DRINKING])

        qzxy.washerStatusQueue.add(WasherStatus(isOwner = true))
        viewModel.refreshWasher()
        assertEquals("906", qzxy.lastWasherStatusProjectId)
        assertEquals("905", viewModel.uiState.value.qzxy.session?.projectId)
    }

    @Test
    fun `washer modes requested during status refresh load automatically once refresh completes`() {
        val gate = kotlinx.coroutines.CompletableDeferred<WasherStatus>()
        val delayedRemote = object : com.slu.campus.online.QzxyRemote by qzxy {
            override suspend fun washerStatus(session: QzxySession, device: QzxyDeviceInfo): WasherStatus = gate.await()
        }
        val vm = CampusViewModel(
            app,
            delayedRemote,
            xqe,
            OnlineStore(app),
            autoSync = false,
            bleClient = FakeBleClientForTests(),
        )
        vm.submitQzxyLogin("13800001111", "secret")
        qzxy.deviceByMac["AABBCCDDEE03"] = sampleWasherDevice()
        vm.submitDeviceCode("AABBCCDDEE03")

        // Mirrors WasherScreen's entry effect: status refresh starts first, modes request arrives
        // while the shared busy slot is occupied.
        vm.refreshWasher()
        vm.loadWasherModes()
        assertEquals("refresh", vm.uiState.value.qzxy.washer.busy)
        assertTrue(vm.uiState.value.qzxy.washer.modes.isEmpty())

        gate.complete(WasherStatus(isOwner = true))
        val washer = vm.uiState.value.qzxy.washer
        assertNull(washer.busy)
        assertEquals(2, washer.modes.size)
        assertEquals("AABBCCDDEE03", washer.modesDeviceKey)
    }

    @Test
    fun `hairdryer modes requested during status refresh load automatically once refresh completes`() {
        val gate = kotlinx.coroutines.CompletableDeferred<QzxyDownRateResult?>()
        val delayedRemote = object : com.slu.campus.online.QzxyRemote by qzxy {
            override suspend fun queryDownRateResult(session: QzxySession, snCode: String): QzxyDownRateResult? = gate.await()
        }
        val vm = CampusViewModel(
            app,
            delayedRemote,
            xqe,
            OnlineStore(app),
            autoSync = false,
            bleClient = FakeBleClientForTests(),
        )
        vm.submitQzxyLogin("13800001111", "secret")
        qzxy.deviceByMac["AABBCCDDEE04"] = sampleHairdryerDevice()
        vm.submitDeviceCode("AABBCCDDEE04")

        // Mirrors HairdryerScreen's entry effect.
        vm.refreshHairdryer()
        vm.loadHairdryerModes()
        assertEquals("refresh", vm.uiState.value.qzxy.hairdryer.busy)
        assertTrue(vm.uiState.value.qzxy.hairdryer.modes.isEmpty())

        gate.complete(null)
        val hairdryer = vm.uiState.value.qzxy.hairdryer
        assertNull(hairdryer.busy)
        assertEquals(2, hairdryer.modes.size)
        assertTrue(hairdryer.modesDeviceKey.orEmpty().startsWith("SN-HAIR-001|"))
    }

    @Test
    fun `life status refresh updates all bound cloud device categories for idle badges`() {
        loginQzxy()
        listOf(
            sampleShowerDevice(),
            sampleDrinkingDevice(),
            sampleWasherDevice(),
            sampleHairdryerDevice(),
        ).forEach { device ->
            qzxy.deviceByMac[device.macAddress] = device
            viewModel.submitDeviceCode(device.macAddress)
        }
        qzxy.washerStatusQueue.add(WasherStatus(isOwner = true))
        qzxy.downResultQueue.add(null)
        repeat(3) { qzxy.usingQueue.add(null) }

        viewModel.refreshBoundDeviceStatuses()
        val qzxy = viewModel.uiState.value.qzxy
        assertEquals(LifeUsageState.Idle, qzxy.usage[LifeCategory.SHOWER])
        assertEquals(LifeUsageState.Idle, qzxy.usage[LifeCategory.DRINKING])
        assertNotNull(qzxy.washer.refreshedAtMs)
        assertNotNull(qzxy.hairdryer.refreshedAtMs)
        assertNull(qzxy.hairdryer.occupiedMessage)
    }

    @Test
    fun `project switch is blocked during an active order and keeps old project on failure`() {
        val projectA = QzxyProject("905", "测试大学洗浴")
        val projectB = QzxyProject("906", "测试大学洗衣饮水吹风")
        qzxy.projectsValue = listOf(projectA, projectB)
        qzxy.deviceByMac["AABBCCDDEE01"] = sampleShowerDevice().copy(projectId = "905")
        loginQzxy()
        val callsBeforeBlocked = qzxy.switchProjectCalls
        viewModel.submitDeviceCode("AABBCCDDEE01")
        viewModel.closeDetail()

        qzxy.usingQueue.add(null)
        viewModel.refreshLifeUsage(LifeCategory.SHOWER)
        qzxy.usingQueue.add(null)
        qzxy.downResultQueue.add(
            QzxyDownRateResult(
                orderNo = "ORDER-ACTIVE",
                state = 1,
                result = 0,
                preDeductMoneyRaw = 0.0,
                autoDisConSeconds = 600,
                deviceSnCode = "SN-SHOWER-001",
            ),
        )
        viewModel.startLifeWater(LifeCategory.SHOWER)
        assertTrue(viewModel.uiState.value.qzxy.usage[LifeCategory.SHOWER] is LifeUsageState.Mine)

        viewModel.switchQzxyProject(projectB)
        assertEquals(callsBeforeBlocked, qzxy.switchProjectCalls)
        assertEquals("905", viewModel.uiState.value.qzxy.session?.projectId)
        assertTrue(viewModel.uiState.value.qzxy.usage[LifeCategory.SHOWER] is LifeUsageState.Mine)

        qzxy.usingQueue.add(null)
        qzxy.consumeQueue.add(QzxyConsumeResult(0.05, "2026-12-19 22:20:00", "ORDER-ACTIVE"))
        viewModel.stopLifeWater(LifeCategory.SHOWER)
        assertEquals(LifeUsageState.Idle, viewModel.uiState.value.qzxy.usage[LifeCategory.SHOWER])

        qzxy.switchProjectFailure = OnlineException("目标项目暂不可用")
        viewModel.switchQzxyProject(projectB)
        val failed = viewModel.uiState.value.qzxy
        assertEquals(callsBeforeBlocked + 1, qzxy.switchProjectCalls)
        assertEquals("905", failed.session?.projectId)
        assertTrue(failed.projectError!!.contains("目标项目暂不可用"))
        assertTrue(failed.loading.isEmpty())
    }

    @Test
    fun `focus current week jumps back from another week and another term`() {
        viewModel.loadXqeSchools()
        viewModel.updateXqeSchoolQuery("测试")
        viewModel.selectXqeSchool(viewModel.uiState.value.xqe.filteredSchools().first())
        viewModel.submitXqeLogin("2024001", "xqe-secret")
        assertEquals(5, viewModel.uiState.value.xqe.selectedWeek)
        assertEquals(5, viewModel.uiState.value.xqe.week?.week)

        viewModel.selectXqeWeek(3)
        assertEquals(3, viewModel.uiState.value.xqe.selectedWeek)
        viewModel.focusXqeCurrentWeek()
        assertEquals(5, viewModel.uiState.value.xqe.selectedWeek)
        assertEquals(5, viewModel.uiState.value.xqe.week?.week)
        assertEquals("20260", viewModel.uiState.value.xqe.selectedTerm?.code)

        viewModel.selectXqeTerm(XqeTerm("20261", "2026-2027学年第二学期", isCurrent = false))
        assertEquals("20261", viewModel.uiState.value.xqe.selectedTerm?.code)
        assertEquals(1, viewModel.uiState.value.xqe.selectedWeek)
        viewModel.focusXqeCurrentWeek()
        assertEquals("20260", viewModel.uiState.value.xqe.selectedTerm?.code)
        assertEquals(5, viewModel.uiState.value.xqe.selectedWeek)
        assertEquals(5, viewModel.uiState.value.xqe.week?.week)
    }

    @Test
    fun `fresh app session loads current week instead of week one`() {
        viewModel.loadXqeSchools()
        viewModel.updateXqeSchoolQuery("测试")
        viewModel.selectXqeSchool(viewModel.uiState.value.xqe.filteredSchools().first())
        viewModel.submitXqeLogin("2024001", "xqe-secret")

        // With offline cache present, cold start immediately shows cached week 5 before online refresh.
        val cachedFresh = newViewModel().uiState.value.xqe
        assertTrue(cachedFresh.isBound)
        assertTrue(cachedFresh.timetableFromCache)
        assertEquals(5, cachedFresh.selectedWeek)
        assertEquals(5, cachedFresh.week?.week)

        // With offline cache cleared, focusXqeCurrentWeek still locates current week 5 instead of week 1.
        app.getSharedPreferences("slu_offline_cache", 0).edit().clear().commit()
        val fresh = newViewModel()
        val initial = fresh.uiState.value.xqe
        assertTrue(initial.isBound)
        assertTrue(initial.terms.isEmpty())
        assertEquals(1, initial.selectedWeek)
        assertNull(initial.week)

        fresh.focusXqeCurrentWeek()
        val located = fresh.uiState.value.xqe
        assertEquals("20260", located.selectedTerm?.code)
        assertEquals(5, located.currentWeek)
        assertEquals(5, located.selectedWeek)
        assertEquals(5, located.week?.week)
        assertFalse(located.timetableFromCache)
        assertTrue(located.loading.isEmpty())
    }

    @Test
    fun `recharge project opens targeted recharge page without switching active wallet project`() {
        val projectA = QzxyProject("905", "安徽三联学院洗浴")
        val projectB = QzxyProject("906", "安徽三联学院洗衣饮水吹风", "洗衣饮水吹风")
        qzxy.projectsValue = listOf(projectA, projectB)
        qzxy.walletByProject["905"] = QzxyWallet(12.40, 12.40, 0.0)
        qzxy.walletByProject["906"] = QzxyWallet(26.32, 26.32, 0.0)
        loginQzxy()
        val callsBefore = qzxy.switchProjectCalls

        viewModel.rechargeProject(projectB)
        val opened = viewModel.uiState.value
        assertEquals("905", opened.qzxy.session?.projectId)
        assertEquals(DetailRoute.CampusCard, opened.detail)
        assertEquals("906", opened.qzxy.recharge.targetProjectId)
        assertEquals(callsBefore, qzxy.switchProjectCalls)
        assertEquals(12.40, opened.qzxy.wallet?.balance ?: 0.0, 0.001)
        assertEquals(26.32, opened.qzxy.projectWallets["906"]?.wallet?.balance ?: 0.0, 0.001)

        viewModel.closeDetail()
        val callsBeforeSame = qzxy.switchProjectCalls
        viewModel.rechargeProject(projectB)
        assertEquals(callsBeforeSame, qzxy.switchProjectCalls)
        assertEquals(DetailRoute.CampusCard, viewModel.uiState.value.detail)
    }

    @Test
    fun `recharging another project uses its own session without switching active project`() {
        val projectA = QzxyProject("905", "安徽三联学院洗浴")
        val projectB = QzxyProject("906", "安徽三联学院洗衣饮水吹风", "洗衣饮水吹风")
        qzxy.projectsValue = listOf(projectA, projectB)
        qzxy.walletByProject["905"] = QzxyWallet(12.40, 12.40, 0.0)
        qzxy.walletByProject["906"] = QzxyWallet(26.32, 26.32, 0.0)
        loginQzxy()
        val callsBefore = qzxy.switchProjectCalls

        viewModel.rechargeProject(projectB)
        assertEquals("905", viewModel.uiState.value.qzxy.session?.projectId)
        assertEquals(DetailRoute.CampusCard, viewModel.uiState.value.detail)
        assertEquals(callsBefore, qzxy.switchProjectCalls)

        viewModel.loadRechargeOptions()
        assertEquals("906", qzxy.lastRechargeOptionsProjectId)
        assertEquals("906", qzxy.lastRechargePackagesProjectId)
        assertEquals("905", viewModel.uiState.value.qzxy.session?.projectId)

        viewModel.submitRecharge()
        assertEquals(1, qzxy.rechargeOrderCalls)
        assertEquals("906", qzxy.lastRechargeOrderProjectId)
        assertEquals("905", viewModel.uiState.value.qzxy.session?.projectId)
    }

    @Test
    fun `hairdryer binds loads modes starts refreshes and stops with confirmed settlement`() {
        loginQzxy()
        qzxy.deviceByMac["AABBCCDDEE04"] = sampleHairdryerDevice()
        viewModel.submitDeviceCode("AABBCCDDEE04")
        assertEquals(DetailRoute.HairDryer, viewModel.uiState.value.detail)
        assertEquals(
            LifeCategory.HAIR_DRYER,
            viewModel.uiState.value.qzxy.selectedDevice(LifeCategory.HAIR_DRYER)?.category,
        )

        viewModel.loadHairdryerModes()
        val modes = viewModel.uiState.value.qzxy.hairdryer.modes
        assertEquals(2, modes.size)
        assertEquals(29, modes[0].modeId)
        assertEquals(0.10, modes[0].priceYuan, 0.001)
        assertEquals(60, modes[0].durationSeconds)

        viewModel.refreshHairdryer()
        qzxy.downResultQueue.add(null) // Recheck at confirmation.
        qzxy.downResultQueue.add(
            QzxyDownRateResult(
                orderNo = "HAIR-ORDER-1",
                state = 1,
                result = 0,
                preDeductMoneyRaw = 0.10,
                deviceSnCode = "SN-HAIR-001",
                modeName = "电吹风模式一",
            ),
        )
        viewModel.startHairdryer(modes[0])
        var hairdryer = viewModel.uiState.value.qzxy.hairdryer
        assertEquals(1, qzxy.startWasherCalls)
        assertEquals(29, qzxy.lastWasherModeId)
        assertEquals("HAIR-ORDER-1", hairdryer.order?.orderNo)
        assertEquals("电吹风模式一", hairdryer.order?.modeName)
        assertTrue(hairdryer.order!!.isActive)
        assertTrue(hairdryer.order!!.confirmed)
        assertNull(hairdryer.busy)

        val callsBeforeBlocked = qzxy.switchProjectCalls
        viewModel.switchQzxyProject(QzxyProject("906", "另一个项目"))
        assertEquals(callsBeforeBlocked, qzxy.switchProjectCalls)
        assertEquals("905", viewModel.uiState.value.qzxy.session?.projectId)

        qzxy.downResultQueue.add(
            QzxyDownRateResult(orderNo = "HAIR-ORDER-1", state = 1, result = 0, modeName = "电吹风模式一"),
        )
        qzxy.consumeQueue.add(null)
        viewModel.refreshHairdryer()
        hairdryer = viewModel.uiState.value.qzxy.hairdryer
        assertEquals("HAIR-ORDER-1", hairdryer.order?.orderNo)
        assertNull(hairdryer.busy)

        qzxy.consumeQueue.add(QzxyConsumeResult(0.10, "2026-12-19 22:30:00", "HAIR-ORDER-1"))
        viewModel.stopHairdryer()
        hairdryer = viewModel.uiState.value.qzxy.hairdryer
        assertNull(hairdryer.order)
        assertNull(hairdryer.busy)
        assertEquals(1, qzxy.closeOrderCalls)
    }

    @Test
    fun `binding a device from another accessible project keeps active wallet and adds device`() {
        val projectA = QzxyProject("905", "安徽三联学院洗浴", "洗浴")
        val projectB = QzxyProject("906", "安徽三联学院洗衣饮水吹风", "洗衣饮水吹风")
        qzxy.projectsValue = listOf(projectA, projectB)
        qzxy.walletByProject["905"] = QzxyWallet(12.40, 10.40, 2.00)
        qzxy.walletByProject["906"] = QzxyWallet(26.32, 26.32, 0.0)
        qzxy.deviceByMac["AABBCCDDEE03"] = sampleWasherDevice().copy(projectId = "906")
        loginQzxy()
        assertEquals("905", viewModel.uiState.value.qzxy.session?.projectId)
        assertEquals(12.40, viewModel.uiState.value.qzxy.wallet!!.balance, 0.001)

        viewModel.submitDeviceCode("AABBCCDDEE03")
        val state = viewModel.uiState.value
        assertEquals("905", state.qzxy.session?.projectId)
        assertEquals(DetailRoute.Washer, state.detail)
        assertEquals(1, state.qzxy.devices.size)
        assertEquals(LifeCategory.WASHER, state.qzxy.selectedDevice(LifeCategory.WASHER)?.category)
        assertEquals("906", state.qzxy.selectedDevice(LifeCategory.WASHER)?.projectId)
        assertEquals(12.40, state.qzxy.wallet!!.balance, 0.001)
        assertEquals(12.40, state.qzxy.projectWallets["905"]?.wallet?.balance ?: 0.0, 0.001)
        assertEquals(26.32, state.qzxy.projectWallets["906"]?.wallet?.balance ?: 0.0, 0.001)
        assertTrue(state.qzxy.loading.isEmpty())
    }

    @Test
    fun `focus current week lands on computed current week even without current term flag`() {
        xqe.termsList = listOf(
            XqeTerm("20261", "2026-2027学年第二学期", isCurrent = false),
            XqeTerm("20260", "2026-2027学年第一学期", isCurrent = false),
        )
        viewModel.loadXqeSchools()
        viewModel.updateXqeSchoolQuery("测试")
        viewModel.selectXqeSchool(viewModel.uiState.value.xqe.filteredSchools().first())
        viewModel.submitXqeLogin("2024001", "xqe-secret")
        val afterLogin = viewModel.uiState.value.xqe
        assertFalse(afterLogin.currentWeek == 1 && afterLogin.maxWeek > 1)

        viewModel.focusXqeCurrentWeek()
        val located = viewModel.uiState.value.xqe
        assertEquals(located.currentWeek, located.selectedWeek)
        assertEquals(located.currentWeek, located.week?.week)
        assertTrue(located.currentWeek > 1)
    }

    @Test
    fun `binding washer without project id assigns laundry project without switching active wallet`() {
        val projectA = QzxyProject("905", "安徽三联学院洗浴", "洗浴")
        val projectB = QzxyProject("906", "安徽三联学院洗衣饮水吹风", "洗衣饮水吹风")
        qzxy.projectsValue = listOf(projectA, projectB)
        qzxy.walletByProject["905"] = QzxyWallet(12.40, 10.40, 2.00)
        qzxy.walletByProject["906"] = QzxyWallet(26.32, 26.32, 0.0)
        qzxy.deviceByMac["AABBCCDDEE03"] = sampleWasherDevice().copy(projectId = null)
        loginQzxy()
        assertEquals("905", viewModel.uiState.value.qzxy.session?.projectId)

        viewModel.submitDeviceCode("AABBCCDDEE03")
        val state = viewModel.uiState.value
        assertEquals("905", state.qzxy.session?.projectId)
        assertEquals(DetailRoute.Washer, state.detail)
        assertEquals(1, state.qzxy.devices.size)
        assertEquals("SN-WASH-001", state.qzxy.selectedDevice(LifeCategory.WASHER)?.snCode)
        assertEquals("906", state.qzxy.selectedDevice(LifeCategory.WASHER)?.projectId)
        assertEquals(12.40, state.qzxy.wallet!!.balance, 0.001)
        assertEquals(26.32, state.qzxy.projectWallets["906"]?.wallet?.balance ?: 0.0, 0.001)
        assertTrue(state.qzxy.loading.isEmpty())
    }

    @Test
    fun `bills are aggregated across projects and survive project switch`() {
        val month = YearMonth.now().format(DateTimeFormatter.ofPattern("yyyy-MM"))
        val projectA = QzxyProject("905", "安徽三联学院洗浴", "洗浴")
        val projectB = QzxyProject("906", "安徽三联学院洗衣饮水吹风", "洗衣饮水吹风")
        qzxy.projectsValue = listOf(projectA, projectB)
        qzxy.walletByProject["905"] = QzxyWallet(12.40, 10.40, 2.00)
        qzxy.walletByProject["906"] = QzxyWallet(26.32, 26.32, 0.0)
        qzxy.billsByProject["905"] = listOf(
            QzxyBill("B-S1", "O-S1", "$month-19 12:20:00", 0.08, "热水器:东区 3 号楼"),
        )
        qzxy.billsByProject["906"] = listOf(
            QzxyBill("B-D1", "O-D1", "$month-19 08:10:00", 0.03, "直饮水机:教学楼 1 楼"),
            QzxyBill("B-W1", "O-W1", "$month-18 20:15:00", 4.00, "洗衣机:洗衣房 2 号机"),
        )
        loginQzxy()
        val initial = viewModel.uiState.value.qzxy
        assertEquals("905", initial.session?.projectId)
        assertEquals(1, initial.bills.size)
        assertEquals(3, initial.projectBills.size)
        assertEquals(setOf("905", "906"), initial.projectBillProjectsLoaded)
        assertTrue(initial.projectBills.any { it.projectName.contains("洗浴") && it.bill.orderId == "B-S1" })
        assertTrue(initial.projectBills.any { it.projectName.contains("洗衣饮水吹风") && it.bill.orderId == "B-W1" })

        viewModel.switchQzxyProject(projectB)
        val after = viewModel.uiState.value.qzxy
        assertEquals("906", after.session?.projectId)
        assertEquals(2, after.bills.size)
        assertEquals(3, after.projectBills.size)
        assertTrue(after.projectBills.any { it.bill.orderId == "B-S1" })
        assertTrue(after.projectBills.any { it.bill.orderId == "B-W1" })
        assertTrue(after.projectBills.any { it.bill.orderId == "B-D1" })
        assertTrue(after.loading.isEmpty())

        val entry = after.projectBills.first { it.bill.orderId == "B-S1" }
        viewModel.openDetail(DetailRoute.BillDetail(entry.bill, entry.projectName))
        val detail = viewModel.uiState.value.detail
        assertTrue(detail is DetailRoute.BillDetail)
        assertEquals("B-S1", (detail as DetailRoute.BillDetail).bill.orderId)
        assertTrue(detail.projectName.contains("洗浴"))
    }

    @Test
    fun `ykt login loads real balance and server channels without storing password`() {
        viewModel.openDetail(DetailRoute.Ykt)
        viewModel.submitYktLogin("2023123456", "onecard-secret")
        val y = viewModel.uiState.value.ykt
        assertTrue(y.isLoggedIn)
        assertEquals("ykt-token-1", y.session?.token)
        assertEquals("2023123456", y.lastAccount)
        assertEquals("林知夏", y.session?.userName)
        assertEquals(1, ykt.loginCalls)
        assertEquals("2023123456", ykt.lastAccount)
        assertEquals("onecard-secret", ykt.lastPassword)
        assertEquals(5000L, y.balance?.wallet0Cents)
        assertEquals(0L, y.balance?.wallet1Cents)
        assertEquals(0L, y.balance?.wallet2Cents)
        assertTrue(y.balanceLoaded)
        assertNull(y.balanceError)
        assertTrue(y.channelsLoaded)
        assertEquals(2, y.channels.size)
        assertEquals("BOC_GATEWAY_PAY", y.selectedChannel?.channelName)
        assertEquals("统一支付微信支付", y.selectedChannel?.label)
        assertEquals("10", y.amountInput)
        assertNull(y.error)
        assertTrue(y.loading.isEmpty())

        // Only the token/session is persisted; the one-card password never enters the store.
        val persisted = OnlineStore(app).loadOnlineState()
        assertEquals("ykt-token-1", persisted.yktSession?.token)
        assertEquals("2023123456", persisted.yktSession?.workNo)
        assertEquals("2023123456", persisted.yktLastAccount)
        assertFalse(persisted.toString().contains("onecard-secret"))

        val reloaded = newViewModel().uiState.value.ykt
        assertTrue(reloaded.isLoggedIn)
        assertEquals("2023123456", reloaded.lastAccount)
        assertEquals("ykt-token-1", reloaded.session?.token)
        assertEquals(5000L, reloaded.balance?.wallet0Cents)
        assertTrue(reloaded.balanceFromCache)
        assertFalse(reloaded.balanceLoaded)
    }

    @Test
    fun `ykt login validation and server failure stay on login form`() {
        viewModel.submitYktLogin("", "pw")
        assertEquals("请输入学号 / 工号", viewModel.uiState.value.ykt.authError)
        viewModel.submitYktLogin("2023123456", " ")
        assertEquals("请输入一卡通登录密码", viewModel.uiState.value.ykt.authError)
        assertEquals(0, ykt.loginCalls)

        ykt.loginFailure = OnlineException("密码错误")
        viewModel.submitYktLogin("2023123456", "wrong")
        val failed = viewModel.uiState.value.ykt
        assertFalse(failed.isLoggedIn)
        assertEquals("密码错误", failed.authError)
        assertFalse("auth" in failed.loading)
    }

    @Test
    fun `ykt recharge uses cents creates official url and confirms only when balance rises`() {
        viewModel.openDetail(DetailRoute.Ykt)
        viewModel.submitYktLogin("2023123456", "onecard-secret")
        viewModel.selectYktAmount("20")
        assertEquals(2000L, viewModel.uiState.value.ykt.amountCents)
        viewModel.selectYktChannel(ykt.channelsValue[1])
        assertEquals("BOC_GATEWAY_ALI_PAY", viewModel.uiState.value.ykt.selectedChannel?.channelName)
        viewModel.submitYktRecharge()

        var y = viewModel.uiState.value.ykt
        assertEquals(1, ykt.rechargeCalls)
        assertEquals(2000L, ykt.lastAmountCents)
        assertEquals("BOC_GATEWAY_ALI_PAY", ykt.lastChannel?.channelName)
        assertEquals("https://epay.slu.edu.cn:1228/zhifu/payAccept.aspx?prePayId=test-prepay", y.paymentUrl)
        assertEquals("BOC_GATEWAY_ALI_PAY", y.paymentChannelName)
        assertFalse(y.awaitingPayment)
        assertFalse(y.placing)
        assertTrue(y.canSubmit.not())

        // Leaving the payment page waits for confirmation; it must not silently create another order.
        viewModel.closeDetail()
        assertEquals(DetailRoute.Ykt, viewModel.uiState.value.detail)
        y = viewModel.uiState.value.ykt
        assertNull(y.paymentUrl)
        assertTrue(y.awaitingPayment)
        viewModel.submitYktRecharge()
        assertEquals(1, ykt.rechargeCalls)

        // Refresh with an unchanged balance keeps waiting.
        viewModel.refreshYktAfterPayment()
        y = viewModel.uiState.value.ykt
        assertTrue(y.awaitingPayment)
        assertEquals(5000L, y.balance?.wallet0Cents)
        assertTrue(y.notice!!.contains("已重新查询余额"))

        // Server reports the ¥20 arrival matching the requested ¥20 recharge.
        ykt.balanceValue = YktBalance(
            wallet0Cents = 7000,
            wallet1Cents = 0,
            wallet2Cents = 0,
            amountCents = 0,
            cardStatus = 0,
            cardType = 1,
        )
        viewModel.onYktAppResumed()
        y = viewModel.uiState.value.ykt
        assertEquals(7000L, y.balance?.wallet0Cents)
        assertFalse(y.awaitingPayment)
        assertNull(y.paymentUrl)
        assertNull(y.paymentChannelName)
        assertTrue(y.notice!!.contains("充值已到账"))
        assertEquals(3, ykt.balanceCalls)
    }

    @Test
    fun `ykt invalid amount blocks order and reopen payment flag does not duplicate`() {
        viewModel.submitYktLogin("2023123456", "onecard-secret")
        viewModel.selectYktAmount("0.00")
        assertNull(viewModel.uiState.value.ykt.amountCents)
        assertFalse(viewModel.uiState.value.ykt.canSubmit)
        viewModel.submitYktRecharge()
        assertEquals(0, ykt.rechargeCalls)
        assertEquals("请输入正确的充值金额，最多两位小数", viewModel.uiState.value.ykt.error)

        viewModel.selectYktAmount("12.345")
        assertEquals("12.34", viewModel.uiState.value.ykt.amountInput)
        assertEquals(1234L, viewModel.uiState.value.ykt.amountCents)

        viewModel.submitYktRecharge()
        assertNotNull(viewModel.uiState.value.ykt.paymentUrl)
        viewModel.dismissYktPayment()
        viewModel.dismissYktAwaitingPayment()
        assertNull(viewModel.uiState.value.ykt.paymentUrl)
        assertFalse(viewModel.uiState.value.ykt.awaitingPayment)
        viewModel.submitYktRecharge()
        assertEquals(2, ykt.rechargeCalls)
    }

    @Test
    fun `ykt expired session clears token and logout leaves qzxy intact`() {
        loginQzxy()
        viewModel.submitYktLogin("2023123456", "onecard-secret")
        ykt.balanceFailure = OnlineException("登录失效", code = 300, sessionExpired = true)
        viewModel.refreshYktBalance(announce = true)
        var y = viewModel.uiState.value.ykt
        assertFalse(y.isLoggedIn)
        assertTrue(y.sessionExpired)
        assertEquals("2023123456", y.lastAccount)
        assertNull(y.balance)
        assertNull(y.balance?.wallet0Cents)
        assertNull(OnlineStore(app).loadOnlineState().yktSession)
        assertTrue(viewModel.uiState.value.qzxy.isLoggedIn)

        ykt.balanceFailure = null
        viewModel.submitYktLogin("2023123456", "onecard-secret")
        assertTrue(viewModel.uiState.value.ykt.isLoggedIn)
        viewModel.logoutYkt()
        y = viewModel.uiState.value.ykt
        assertFalse(y.isLoggedIn)
        assertFalse(y.sessionExpired)
        assertEquals("2023123456", y.lastAccount)
        assertNull(y.balance)
        assertNull(OnlineStore(app).loadOnlineState().yktSession)
        assertTrue(viewModel.uiState.value.qzxy.isLoggedIn)
    }

    @Test
    fun `ykt recharge failure surfaces message and keeps session`() {
        viewModel.submitYktLogin("2023123456", "onecard-secret")
        ykt.rechargeFailure = OnlineException("金额超出学校限制")
        viewModel.selectYktAmount("500")
        viewModel.submitYktRecharge()
        val y = viewModel.uiState.value.ykt
        assertTrue(y.isLoggedIn)
        assertNull(y.paymentUrl)
        assertFalse(y.placing)
        assertEquals("金额超出学校限制", y.error)
    }

    @Test
    fun `ykt alipay handoff stops in-app webview and resume confirms server arrival`() {
        viewModel.openDetail(DetailRoute.Ykt)
        viewModel.submitYktLogin("2023123456", "onecard-secret")
        viewModel.selectYktChannel(ykt.channelsValue[1])
        viewModel.submitYktRecharge()
        assertNotNull(viewModel.uiState.value.ykt.paymentUrl)

        // The Alipay channel is handed to the official Alipay app; our WebView should not stay on screen.
        viewModel.markYktPaymentHandedOff("已打开支付宝，完成支付后返回本应用")
        val handedOff = viewModel.uiState.value.ykt
        assertNull(handedOff.paymentUrl)
        assertTrue(handedOff.awaitingPayment)
        assertEquals("已打开支付宝，完成支付后返回本应用", handedOff.notice)
        assertEquals(1, ykt.rechargeCalls)

        // No order is recreated when the user switches to Alipay and comes back.
        viewModel.onYktAppResumed()
        assertEquals(1, ykt.rechargeCalls)
        assertTrue(viewModel.uiState.value.ykt.awaitingPayment)

        ykt.balanceValue = YktBalance(
            wallet0Cents = 7000,
            wallet1Cents = 0,
            wallet2Cents = 0,
            amountCents = 0,
            cardStatus = 0,
            cardType = 1,
        )
        viewModel.onYktAppResumed()
        val arrived = viewModel.uiState.value.ykt
        assertEquals(7000L, arrived.balance?.wallet0Cents)
        assertFalse(arrived.awaitingPayment)
        assertNull(arrived.paymentUrl)
        assertTrue(arrived.notice!!.contains("充值已到账"))
        assertEquals(1, ykt.rechargeCalls)
    }

    @Test
    fun `ykt bills load recent window switch periods and refresh on arrival`() {
        viewModel.submitYktLogin("2023123456", "onecard-secret")
        var y = viewModel.uiState.value.ykt
        assertTrue(y.tradesLoaded)
        assertEquals(30, y.tradesDays)
        assertEquals(3, y.trades.size)
        assertEquals(3, y.tradesTotal)
        assertEquals(30, ykt.lastTradeDays)
        val stats = com.slu.campus.online.YktProtocol.summarizeTrades(y.trades)
        assertEquals(1450L, stats.expenseCents)
        assertEquals(10000L, stats.incomeCents)
        assertEquals("扫码", com.slu.campus.online.YktProtocol.tradeMethodLabel(y.trades[0].isRecharge, y.trades[0].payWay))

        viewModel.selectYktTradeDays(90)
        y = viewModel.uiState.value.ykt
        assertEquals(90, y.tradesDays)
        assertEquals(90, ykt.lastTradeDays)
        assertTrue(y.tradesLoaded)

        // Unsupported window falls back to 30 days; selecting the same loaded window does not reload.
        val callsBefore = ykt.tradeCalls
        viewModel.selectYktTradeDays(90)
        assertEquals(callsBefore, ykt.tradeCalls)
        viewModel.selectYktTradeDays(15)
        assertEquals(30, viewModel.uiState.value.ykt.tradesDays)
        assertEquals(30, ykt.lastTradeDays)

        // When a recharge increases the wallet balance, bills are reloaded to show the new arrival record.
        val callsBeforeArrival = ykt.tradeCalls
        ykt.balanceValue = YktBalance(wallet0Cents = 10000, wallet1Cents = 0, wallet2Cents = 0)
        viewModel.refreshYktBalance()
        assertEquals(callsBeforeArrival + 1, ykt.tradeCalls)
    }

    @Test
    fun `reminder settings persist normalize thresholds and trigger low balance check`() {
        assertEquals(ReminderSettings(), OnlineStore(app).loadReminderSettings())
        viewModel.submitYktLogin("2023123456", "onecard-secret")
        viewModel.updateReminderSettings(
            ReminderSettings(
                classReminderEnabled = true,
                classLeadMinutes = 7,
                deviceReminderEnabled = true,
                lowBalanceReminderEnabled = true,
                lowBalanceThresholdYuan = 99,
            ),
        )
        val normalized = viewModel.uiState.value.reminders
        assertEquals(7, normalized.classLeadMinutes)
        assertEquals(20, normalized.lowBalanceThresholdYuan)
        assertTrue(normalized.classReminderEnabled)
        assertTrue(normalized.lowBalanceReminderEnabled)
        assertEquals(normalized, OnlineStore(app).loadReminderSettings())

        org.robolectric.Shadows.shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        ykt.balanceValue = YktBalance(wallet0Cents = 1500, wallet1Cents = 0, wallet2Cents = 0)
        viewModel.refreshYktBalance()
        val prefs = app.getSharedPreferences("slu_reminder_prefs", 0)
        assertEquals(java.time.LocalDate.now().toString(), prefs.getString("low_balance_last_day", null))
        // Selecting supported values persists them as-is.
        viewModel.updateReminderSettings(normalized.copy(classLeadMinutes = 30, lowBalanceThresholdYuan = 50))
        assertEquals(30, OnlineStore(app).loadReminderSettings().classLeadMinutes)
        assertEquals(50, OnlineStore(app).loadReminderSettings().lowBalanceThresholdYuan)

        viewModel.updateReminderSettings(
            normalized.copy(
                classReminderMode = ClassReminderMode.MULTIPLE,
                classReminderOffsetsMinutes = listOf(47, 5, 47, 180),
            ),
        )
        val multiPersisted = OnlineStore(app).loadReminderSettings()
        assertEquals(ClassReminderMode.MULTIPLE, multiPersisted.classReminderMode)
        assertEquals(listOf(5, 47, 180), multiPersisted.classLeadOffsetsMinutes)
        assertEquals(multiPersisted, viewModel.uiState.value.reminders)
    }

    @Test
    fun `detail back stack preserves nested routes and replaces AddDevice on bind`() {
        loginQzxy()
        val bill = QzxyBill("B-100", "O-100", "2026-12-19 20:00:00", 1.20, "热水器:宿舍")
        viewModel.openDetail(DetailRoute.Bills)
        viewModel.openDetail(DetailRoute.BillDetail(bill, "洗浴"))
        assertEquals(2, viewModel.uiState.value.detailDepth)
        assertTrue(viewModel.uiState.value.detail is DetailRoute.BillDetail)

        viewModel.closeDetail()
        assertEquals(DetailRoute.Bills, viewModel.uiState.value.detail)
        assertEquals(1, viewModel.uiState.value.detailDepth)

        viewModel.closeDetail()
        assertNull(viewModel.uiState.value.detail)
        assertEquals(0, viewModel.uiState.value.detailDepth)

        qzxy.deviceByMac["AABBCCDDEE03"] = sampleWasherDevice()
        viewModel.openDetail(DetailRoute.LifeDevice(LifeCategory.SHOWER))
        viewModel.openDetail(DetailRoute.AddDevice)
        viewModel.submitDeviceCode("AABBCCDDEE03")
        assertEquals(DetailRoute.Washer, viewModel.uiState.value.detail)
        viewModel.closeDetail()
        assertEquals(DetailRoute.LifeDevice(LifeCategory.SHOWER), viewModel.uiState.value.detail)
    }

    @Test
    fun `notification deep link targets jump to the right tab or detail`() {
        viewModel.handleNotificationTarget(com.slu.campus.widget.ReminderNotifications.NAV_TIMETABLE)
        assertEquals(MainTab.TIMETABLE, viewModel.uiState.value.tab)
        assertNull(viewModel.uiState.value.detail)

        // Without bound washer/hairdryer, safely falls back to the Life tab.
        viewModel.handleNotificationTarget(com.slu.campus.widget.ReminderNotifications.NAV_WASHER)
        assertEquals(MainTab.LIFE, viewModel.uiState.value.tab)
        assertNull(viewModel.uiState.value.detail)

        // After binding devices, routes directly to the matching device control screen.
        loginQzxy()
        qzxy.deviceByMac["AABBCCDDEE03"] = sampleWasherDevice()
        qzxy.deviceByMac["AABBCCDDEE04"] = sampleHairdryerDevice()
        viewModel.submitDeviceCode("AABBCCDDEE03")
        viewModel.submitDeviceCode("AABBCCDDEE04")
        viewModel.selectTab(MainTab.HOME)

        viewModel.handleNotificationTarget(com.slu.campus.widget.ReminderNotifications.NAV_WASHER)
        assertEquals(MainTab.LIFE, viewModel.uiState.value.tab)
        assertEquals(DetailRoute.Washer, viewModel.uiState.value.detail)

        viewModel.handleNotificationTarget(com.slu.campus.widget.ReminderNotifications.NAV_HAIRDRYER)
        assertEquals(MainTab.LIFE, viewModel.uiState.value.tab)
        assertEquals(DetailRoute.HairDryer, viewModel.uiState.value.detail)

        viewModel.handleNotificationTarget(com.slu.campus.widget.ReminderNotifications.NAV_YKT)
        assertEquals(DetailRoute.Ykt, viewModel.uiState.value.detail)
    }

    @Test
    fun `cannot switch or unbind active drinking or washer devices`() {
        val drinkA = sampleDrinkingDevice()
        val drinkB = drinkA.copy(macAddress = "AABBCCDDEE99", snCode = "SN-DRINK-002", deviceName = "直饮水机 2 号")
        qzxy.deviceByMac[drinkA.macAddress] = drinkA
        qzxy.deviceByMac[drinkB.macAddress] = drinkB
        val washer = sampleWasherDevice()
        qzxy.deviceByMac[washer.macAddress] = washer
        loginQzxy()
        viewModel.submitDeviceCode(drinkA.macAddress)
        viewModel.submitDeviceCode(drinkB.macAddress)
        viewModel.selectDevice(LifeCategory.DRINKING, drinkA.macAddress)

        qzxy.usingQueue.add(
            QzxyUsingOrder(
                orderNo = "DRINK-ACTIVE-1",
                isOwner = true,
                snCode = drinkA.snCode,
            ),
        )
        viewModel.refreshLifeUsage(LifeCategory.DRINKING)
        assertTrue(viewModel.uiState.value.qzxy.usage[LifeCategory.DRINKING] is LifeUsageState.Mine)

        viewModel.selectDevice(LifeCategory.DRINKING, drinkB.macAddress)
        assertEquals(drinkA.macAddress, viewModel.uiState.value.qzxy.selectedDevice(LifeCategory.DRINKING)?.macAddress)
        viewModel.unbindDevice(drinkA)
        assertTrue(viewModel.uiState.value.qzxy.devices.any { it.macAddress == drinkA.macAddress })

        qzxy.usingQueue.add(null)
        viewModel.refreshLifeUsage(LifeCategory.DRINKING)
        viewModel.submitDeviceCode(washer.macAddress)
        qzxy.washerStatusQueue.add(
            WasherStatus(
                isOwner = true,
                modeName = "标准洗",
                orderKey = "WASH-RUN-1",
                modeTimeSeconds = 1800,
                remainingSeconds = 1200,
                liquidOrderStatus = 0,
                statusDisplay = "运行中",
            ),
        )
        viewModel.refreshWasher()
        viewModel.unbindDevice(washer)
        assertTrue(viewModel.uiState.value.qzxy.devices.any { it.macAddress == washer.macAddress })
    }

    @Test
    fun `device aliases rename restore and pin order persist across reloads and logout`() {
        val store = OnlineStore(app)
        qzxy.deviceByMac["AABBCCDDEE03"] = sampleWasherDevice()
        qzxy.deviceByMac["AABBCCDDEE05"] = sampleWasherDevice("AABBCCDDEE05").copy(
            snCode = "SN-WASH-002",
            deviceName = "洗衣机-洗衣房-5号机",
        )
        loginQzxy()
        viewModel.submitDeviceCode("AABBCCDDEE03")
        viewModel.closeDetail()
        viewModel.submitDeviceCode("AABBCCDDEE05")
        viewModel.closeDetail()

        val initial = viewModel.uiState.value.qzxy
        val washers = initial.devicesFor(LifeCategory.WASHER)
        assertEquals(2, washers.size)
        val first = washers.first { it.macAddress == "AABBCCDDEE03" }
        val second = washers.first { it.macAddress == "AABBCCDDEE05" }
        val firstMac = QzxyDeviceInfo.normalizeMac(first.macAddress)
        val secondMac = QzxyDeviceInfo.normalizeMac(second.macAddress)
        assertEquals(first.displayName, initial.deviceLabel(first))

        viewModel.renameDevice(first, "  楼下快洗 2 号  ")
        val renamed = viewModel.uiState.value.qzxy
        assertEquals("楼下快洗 2 号", renamed.deviceLabel(first))
        assertTrue(firstMac in renamed.deviceAliases)
        assertEquals("楼下快洗 2 号", store.loadDeviceAliases()[firstMac])

        viewModel.renameDevice(first, "备".repeat(30))
        assertEquals("备".repeat(18), viewModel.uiState.value.qzxy.deviceLabel(first))

        viewModel.renameDevice(first, "   ")
        assertFalse(firstMac in viewModel.uiState.value.qzxy.deviceAliases)
        assertEquals(first.displayName, viewModel.uiState.value.qzxy.deviceLabel(first))

        viewModel.togglePinDevice(second)
        assertEquals(secondMac, viewModel.uiState.value.qzxy.orderedDevicesFor(LifeCategory.WASHER).first().macAddress)
        assertTrue(secondMac in viewModel.uiState.value.qzxy.pinnedDeviceMacs)
        assertTrue(secondMac in store.loadPinnedDeviceMacs())

        viewModel.renameDevice(first, "我的热水器")
        val reloaded = newViewModel().uiState.value.qzxy
        assertEquals("我的热水器", reloaded.deviceAliases[firstMac])
        assertEquals(setOf(secondMac), reloaded.pinnedDeviceMacs)
        assertEquals(secondMac, reloaded.orderedDevicesFor(LifeCategory.WASHER).first().macAddress)

        viewModel.logoutQzxy()
        val afterLogout = viewModel.uiState.value.qzxy
        assertFalse(afterLogout.isLoggedIn)
        assertEquals("我的热水器", afterLogout.deviceAliases[firstMac])
        assertTrue(secondMac in afterLogout.pinnedDeviceMacs)
        assertEquals("我的热水器", newViewModel().uiState.value.qzxy.deviceAliases[firstMac])

        viewModel = newViewModel()
        viewModel.togglePinDevice(second)
        assertFalse(secondMac in viewModel.uiState.value.qzxy.pinnedDeviceMacs)
        assertTrue(store.loadPinnedDeviceMacs().isEmpty())
    }

    @Test
    fun `appearance updates normalize and persist while reset restores defaults`() {
        val store = OnlineStore(app)
        viewModel.updateAppearance(
            AppearanceConfig(
                palette = ThemePalette.ROSE,
                glassStyle = GlassStyle.LIQUID_GLASS,
                globalBgImagePath = "/files/backgrounds/global_1.jpg",
                globalScrimAlpha = 9f,
                cardOpacity = 0.01f,
                cardCornerRadiusDp = 99,
                timetable = TimetableAppearance(
                    gridCellHeightDp = 999,
                    showWeekend = false,
                ),
            ),
        )
        val updated = viewModel.uiState.value.appearance
        assertEquals(ThemePalette.ROSE, updated.palette)
        assertEquals(GlassStyle.LIQUID_GLASS, updated.glassStyle)
        assertEquals("/files/backgrounds/global_1.jpg", updated.globalBgImagePath)
        assertEquals(0.85f, updated.globalScrimAlpha, 0.0001f)
        assertEquals(0.35f, updated.cardOpacity, 0.0001f)
        assertEquals(28, updated.cardCornerRadiusDp)
        assertEquals(72, updated.timetable.gridCellHeightDp)
        assertFalse(updated.timetable.showWeekend)
        assertEquals(updated, store.loadAppearance())
        assertEquals(updated, newViewModel().uiState.value.appearance)

        viewModel.setGlobalBackground(null)
        assertNull(viewModel.uiState.value.appearance.globalBgImagePath)
        assertNull(store.loadAppearance().globalBgImagePath)
        viewModel.setTimetableBackground("/files/backgrounds/timetable_2.jpg")
        assertEquals("/files/backgrounds/timetable_2.jpg", store.loadAppearance().timetable.customBgImagePath)

        viewModel.setThemeMode(ThemeMode.DARK)
        viewModel.resetAppearance()
        assertEquals(AppearanceConfig(), viewModel.uiState.value.appearance)
        assertEquals(ThemeMode.SYSTEM, viewModel.uiState.value.themeMode)
        assertEquals(AppearanceConfig(), store.loadAppearance())
        assertEquals(AppearanceConfig(), newViewModel().uiState.value.appearance)
    }

    private fun loginLibrary(account: String = "20240001") {
        viewModel.submitLibraryLogin(account, "vpn-pass", "opac-pass")
        assertTrue(viewModel.uiState.value.library.sessionValid)
    }

    @Test
    fun `library native login stores encrypted credentials and syncs current loans`() {
        viewModel.submitLibraryLogin("20240001", "vpn-pass", "opac-pass")

        val state = viewModel.uiState.value.library
        assertTrue(state.sessionValid)
        assertTrue(state.sessionChecked)
        assertTrue(state.hasStoredCredentials)
        assertTrue(state.loansLoaded)
        assertEquals("20240001", state.account)
        assertEquals(2, state.loans.size)
        assertEquals(1, library.loginCalls)
        assertEquals("20240001", library.lastLoginAccount)
        assertEquals("vpn-pass", library.lastLoginWebVpnPassword)
        assertEquals("opac-pass", library.lastLoginOpacPassword)
        assertEquals(1, library.loansCalls)
        assertEquals(2, LibraryReminderScheduler.loadCachedLoans(app).size)

        val persisted = OnlineStore(app).loadOnlineState()
        assertEquals("20240001", persisted.libraryAccount)
        assertEquals("vpn-pass", persisted.libraryWebVpnPassword)
        assertEquals("opac-pass", persisted.libraryOpacPassword)
    }

    @Test
    fun `library opac password defaults to student number when left blank`() {
        viewModel.submitLibraryLogin("20240002", "vpn-pass", "   ")

        assertEquals("20240002", library.lastLoginOpacPassword)
        assertTrue(viewModel.uiState.value.library.sessionValid)
        assertEquals("20240002", OnlineStore(app).loadOnlineState().libraryAccount)
    }

    @Test
    fun `library login rejection stays on form with readable error and saves nothing`() {
        library.loginFailure = LibraryLoginException("用户名或密码错误")

        viewModel.submitLibraryLogin("20240003", "wrong-pass", "opac-pass")

        val state = viewModel.uiState.value.library
        assertFalse(state.loggingIn)
        assertFalse(state.sessionValid)
        assertFalse(state.hasStoredCredentials)
        assertEquals("用户名或密码错误", state.loginError)
        assertEquals(1, library.loginCalls)
        assertNull(OnlineStore(app).loadOnlineState().libraryAccount)
        assertNull(OnlineStore(app).loadOnlineState().libraryWebVpnPassword)
        assertEquals(0, library.loansCalls)
    }

    @Test
    fun `library login error detects first login or default password restriction`() {
        library.loginFailure = LibraryLoginException("密码已过期，请修改密码")

        viewModel.submitLibraryLogin("20240003", "vpn-pass", "opac-pass")

        val error = viewModel.uiState.value.library.loginError.orEmpty()
        assertTrue(error.contains("检测到可能需要先完成首次登录或修改默认密码"))
        assertTrue(error.contains("服务器提示：密码已过期，请修改密码"))
    }

    private fun enterLibraryFirstLogin() {
        library.loginFailure = LibraryFirstLoginRequiredException(
            LibraryFirstLoginChallenge(
                enToken = "enclient-1234567890-1234567890abcdef",
                aesKey = "1234567890abcdef",
                passwordLength = 8,
                strengthLevel = 3,
                message = "首次登录，请修改密码",
            ),
        )
        viewModel.submitLibraryLogin("20240005", "AHslxy@12345", "opac-pass")
    }

    @Test
    fun `library first login challenge switches to password change and saves nothing yet`() {
        enterLibraryFirstLogin()

        val state = viewModel.uiState.value.library
        assertTrue(state.firstLoginPasswordChangeRequired)
        assertEquals(8, state.firstLoginPasswordLength)
        assertFalse(state.loggingIn)
        assertNull(state.loginError)
        assertFalse(state.sessionValid)
        assertFalse(state.hasStoredCredentials)
        assertTrue(state.loans.isEmpty())
        assertEquals(1, library.loginCalls)
        assertEquals(0, library.changePasswordCalls)
        assertNull(OnlineStore(app).loadOnlineState().libraryAccount)
    }

    @Test
    fun `library first login change validates confirmation before network`() {
        enterLibraryFirstLogin()

        viewModel.submitLibraryPasswordChange("AHslxy@12345", "NewPass@2026", "NewPass@2027")
        assertEquals("两次输入的新密码不一致", viewModel.uiState.value.library.loginError)

        viewModel.submitLibraryPasswordChange("AHslxy@12345", "short", "short")
        assertTrue(viewModel.uiState.value.library.loginError.orEmpty().contains("至少为 8 位"))

        viewModel.submitLibraryPasswordChange("AHslxy@12345", "AHslxy@12345", "AHslxy@12345")
        assertEquals("新密码不能与原密码相同", viewModel.uiState.value.library.loginError)

        assertEquals(0, library.changePasswordCalls)
        assertEquals(1, library.loginCalls)
    }

    @Test
    fun `library first login change encrypts request re-logins with new password and saves it`() {
        enterLibraryFirstLogin()
        library.loginFailure = null
        library.changePasswordValue = "修改成功，请重新登录"

        viewModel.submitLibraryPasswordChange("AHslxy@12345", "NewPass@2026", "NewPass@2026")

        assertEquals(1, library.changePasswordCalls)
        assertEquals("enclient-1234567890-1234567890abcdef", library.lastPasswordChallenge?.enToken)
        assertEquals("1234567890abcdef", library.lastPasswordChallenge?.aesKey)
        assertEquals("AHslxy@12345", library.lastOldPassword)
        assertEquals("NewPass@2026", library.lastNewPassword)
        assertEquals(2, library.loginCalls)
        assertEquals("NewPass@2026", library.lastLoginWebVpnPassword)
        assertEquals("opac-pass", library.lastLoginOpacPassword)

        val state = viewModel.uiState.value.library
        assertFalse(state.firstLoginPasswordChangeRequired)
        assertTrue(state.sessionValid)
        assertTrue(state.hasStoredCredentials)
        assertTrue(state.loansLoaded)
        assertEquals("20240005", state.account)
        assertNull(state.loginError)
        val persisted = OnlineStore(app).loadOnlineState()
        assertEquals("20240005", persisted.libraryAccount)
        assertEquals("NewPass@2026", persisted.libraryWebVpnPassword)
        assertEquals("opac-pass", persisted.libraryOpacPassword)
        assertTrue(LibraryReminderScheduler.loadCachedLoans(app).isNotEmpty())
    }

    @Test
    fun `library first login server rejection stays on change form`() {
        enterLibraryFirstLogin()
        library.changePasswordFailure = LibraryLoginException("新密码不满足学校规范")

        viewModel.submitLibraryPasswordChange("AHslxy@12345", "NewPass@2026", "NewPass@2026")

        val state = viewModel.uiState.value.library
        assertEquals(1, library.changePasswordCalls)
        assertEquals(1, library.loginCalls)
        assertTrue(state.firstLoginPasswordChangeRequired)
        assertFalse(state.loggingIn)
        assertFalse(state.sessionValid)
        assertFalse(state.hasStoredCredentials)
        assertTrue(state.loginError.orEmpty().contains("新密码不满足学校规范"))
        assertNull(OnlineStore(app).loadOnlineState().libraryWebVpnPassword)
    }

    @Test
    fun `library changed password is saved even when following library login fails`() {
        enterLibraryFirstLogin()
        library.changePasswordValue = "修改成功，请重新登录"
        library.loginFailure = LibraryLoginException("图书馆登录失败，请检查学号和图书馆密码")

        viewModel.submitLibraryPasswordChange("AHslxy@12345", "NewPass@2026", "NewPass@2026")

        assertEquals(1, library.changePasswordCalls)
        val state = viewModel.uiState.value.library
        assertTrue(state.hasStoredCredentials)
        assertEquals("20240005", state.account)
        assertFalse(state.firstLoginPasswordChangeRequired)
        assertFalse(state.sessionValid)
        assertTrue(state.loginError.orEmpty().contains("WebVPN 新密码已修改并保存"))
        val persisted = OnlineStore(app).loadOnlineState()
        assertEquals("20240005", persisted.libraryAccount)
        assertEquals("NewPass@2026", persisted.libraryWebVpnPassword)
        assertEquals("opac-pass", persisted.libraryOpacPassword)
    }

    @Test
    fun `library first login can be cancelled back to normal login form`() {
        enterLibraryFirstLogin()
        viewModel.cancelFirstLoginPasswordChange()

        val state = viewModel.uiState.value.library
        assertFalse(state.firstLoginPasswordChangeRequired)
        assertNull(state.loginError)
        assertFalse(state.sessionValid)
    }

    @Test
    fun `library saved credentials auto login after process restart`() {
        loginLibrary()
        library.loginCalls = 0
        library.loansCalls = 0

        val restarted = newViewModel()
        assertTrue(restarted.uiState.value.library.hasSavedSession)
        assertFalse(restarted.uiState.value.library.sessionValid)
        restarted.loadLibraryLoans(force = true, announce = false)

        val state = restarted.uiState.value.library
        assertTrue(state.sessionValid)
        assertTrue(state.loansLoaded)
        assertEquals(2, state.loans.size)
        assertEquals(1, library.loginCalls)
        assertEquals(1, library.loansCalls)
    }

    @Test
    fun `library rejected session opens login state instead of keeping stale loans`() {
        library.loansFailure = LibraryAuthRequiredException()
        viewModel.submitLibraryLogin("20240001", "vpn-pass", "opac-pass")

        val state = viewModel.uiState.value.library
        assertFalse(state.sessionValid)
        assertTrue(state.sessionChecked)
        assertFalse(state.loansLoaded)
        assertTrue(state.loans.isEmpty())
        assertEquals(1, library.loansCalls)
    }

    @Test
    fun `library renewal confirms on server and refreshes updated due date`() {
        loginLibrary()
        val original = library.loansValue
        val target = original.first()
        library.renewResult = "续借成功！"
        library.loansValue = listOf(
            target.copy(dueDate = "2027-02-13", renewCount = 1),
            original[1],
        )

        viewModel.renewLibraryLoan(target)

        assertEquals(1, library.renewCalls)
        assertEquals(target.key, library.lastRenewLoan?.key)
        val updated = viewModel.uiState.value.library
        assertNull(updated.renewingLoanKey)
        assertEquals("2027-02-13", updated.loans.first { it.key == target.key }.dueDate)
        assertEquals(1, updated.loans.first { it.key == target.key }.renewCount)
        assertEquals(2, library.loansCalls)
    }

    @Test
    fun `library renewal refuses non renewable loan without network call`() {
        loginLibrary()
        val nonRenewable = viewModel.uiState.value.library.loans.first { !it.renewable }

        viewModel.renewLibraryLoan(nonRenewable)

        assertEquals(0, library.renewCalls)
        assertNull(viewModel.uiState.value.library.renewingLoanKey)
    }

    @Test
    fun `library renewal auth failure drops back to login state`() {
        loginLibrary()
        val target = viewModel.uiState.value.library.loans.first()
        library.renewFailure = LibraryAuthRequiredException()

        viewModel.renewLibraryLoan(target)

        val state = viewModel.uiState.value.library
        assertEquals(1, library.renewCalls)
        assertFalse(state.sessionValid)
        assertTrue(state.sessionChecked)
        assertNull(state.renewingLoanKey)
        assertTrue(state.loans.isEmpty())
    }

    @Test
    fun `library history search and book detail populate independently`() {
        loginLibrary()

        viewModel.loadLibraryHistory()
        viewModel.searchLibraryBooks("  高等数学  ")
        viewModel.loadLibraryBook("0121593034")

        val state = viewModel.uiState.value.library
        assertTrue(state.historyLoaded)
        assertEquals("历史图书", state.history.single().title)
        assertEquals(1, library.historyCalls)
        assertEquals("高等数学", library.lastSearchQuery)
        assertTrue(state.searchPerformed)
        assertEquals("检索结果图书", state.searchResults.single().title)
        assertEquals("0121593034", library.lastBookId)
        assertEquals("0121593034", state.selectedBook?.id)
        assertEquals("第三书库", state.selectedBook?.holdings?.single()?.location)
        assertEquals(1, state.selectedBook?.availableCount)
    }

    @Test
    fun `library history normalizes renewal time of currently borrowed book`() {
        loginLibrary()
        library.historyValue = listOf(
            LibraryHistoryItem(
                title = "测试图书甲",
                callNumber = "O13 679",
                borrowDate = "2026-12-14 10:12:03",
                returnDate = "2026-12-20 23:11:59",
            ),
            LibraryHistoryItem(
                title = "已归还图书",
                callNumber = "H1",
                borrowDate = "2025-09-01",
                returnDate = "2025-10-01",
            ),
        )

        viewModel.loadLibraryHistory()

        val history = viewModel.uiState.value.library.history
        assertTrue(history[0].currentlyBorrowed)
        assertEquals("2026-12-20 23:11:59", history[0].renewDate)
        assertEquals("", history[0].returnDate)
        assertFalse(history[1].currentlyBorrowed)
        assertEquals("2025-10-01", history[1].returnDate)
    }

    @Test
    fun `library blank search validates locally`() {
        loginLibrary()

        viewModel.searchLibraryBooks("   ")

        assertEquals(0, library.searchCalls)
        val state = viewModel.uiState.value.library
        assertFalse(state.searchPerformed)
        assertTrue(state.searchError.orEmpty().contains("请输入"))
    }

    @Test
    fun `library search auth failure returns to login state`() {
        loginLibrary()
        library.searchFailure = LibraryAuthRequiredException()

        viewModel.searchLibraryBooks("高等数学")

        val state = viewModel.uiState.value.library
        assertFalse(state.sessionValid)
        assertTrue(state.sessionChecked)
        assertTrue(state.searchResults.isEmpty())
    }

    @Test
    fun `library logout clears state encrypted credentials session and reminder cache`() {
        loginLibrary()
        assertTrue(LibraryReminderScheduler.loadCachedLoans(app).isNotEmpty())

        viewModel.logoutLibrary()

        val state = viewModel.uiState.value.library
        assertFalse(state.hasSavedSession)
        assertFalse(state.sessionValid)
        assertTrue(state.loans.isEmpty())
        val persisted = OnlineStore(app).loadOnlineState()
        assertNull(persisted.libraryAccount)
        assertNull(persisted.libraryWebVpnPassword)
        assertNull(persisted.libraryOpacPassword)
        assertTrue(LibraryReminderScheduler.loadCachedLoans(app).isEmpty())
        assertEquals(1, library.clearSessionCalls)
    }

    @Test
    fun `offline cache restores qzxy ykt xqe and library across restart and clears on logout`() {
        // 1. Login all four services and sync online data
        viewModel.submitQzxyLogin("13800138000", "secret123")
        viewModel.submitYktLogin("2023123456", "onecard-secret")
        viewModel.loadXqeSchools()
        viewModel.selectXqeSchool(xqe.schoolsList.first())
        viewModel.submitXqeLogin("20230001", "xqe-pass")
        viewModel.selectXqeWeek(2)
        loginLibrary()

        // 2. Cold restart restores read-only offline caches immediately before network sync
        val restarted = newViewModel()
        val s = restarted.uiState.value
        assertEquals(268.50, s.qzxy.wallet?.balance ?: 0.0, 0.001)
        assertTrue(s.qzxy.walletFromCache)
        assertEquals(5000L, s.ykt.balance?.wallet0Cents)
        assertTrue(s.ykt.balanceFromCache)
        assertNotNull(s.xqe.week)
        assertTrue(s.xqe.timetableFromCache)
        assertEquals(2, s.library.loans.size)
        assertTrue(s.library.loansFromCache)
        assertFalse(s.library.sessionValid)
        // Offline library loans must never be renewable
        assertTrue(s.library.loans.none { it.renewable || it.checkboxName != null })

        // 3. Online balance refresh after cached cold start must NOT misreport a recharge arrival
        ykt.balanceValue = ykt.balanceValue!!.copy(wallet0Cents = 8000L)
        restarted.refreshYktBalance(announce = false)
        assertFalse(restarted.uiState.value.ykt.balanceFromCache)
        assertEquals(8000L, restarted.uiState.value.ykt.balance?.wallet0Cents)
        assertNull(restarted.uiState.value.ykt.notice)

        // 4. Logout clears all offline caches
        restarted.logoutQzxy()
        restarted.logoutYkt()
        restarted.logoutXqe()
        restarted.logoutLibrary()
        val afterLogout = newViewModel().uiState.value
        assertNull(afterLogout.qzxy.wallet)
        assertNull(afterLogout.ykt.balance)
        assertNull(afterLogout.xqe.week)
        assertTrue(afterLogout.library.loans.isEmpty())
    }

    @Test
    fun `library search pagination navigates pages and keeps current page on page error`() {
        loginLibrary()
        library.searchPagesValue = mapOf(
            1 to listOf(
                LibraryBookResult("b1", "Python 编程第1页", "TP311 1", "作者甲", "出版社", "2024"),
            ),
            2 to listOf(
                LibraryBookResult("b2", "Python 编程第2页", "TP311 2", "作者乙", "出版社", "2025"),
            ),
            3 to listOf(
                LibraryBookResult("b3", "Python 编程第3页", "TP311 3", "作者丙", "出版社", "2026"),
            ),
        )

        viewModel.searchLibraryBooks("Python")
        var state = viewModel.uiState.value.library
        assertEquals(1, state.searchPage)
        assertEquals(3, state.searchTotalPages)
        assertEquals("Python 编程第1页", state.searchResults.single().title)

        viewModel.loadLibrarySearchPage(2)
        state = viewModel.uiState.value.library
        assertEquals(2, state.searchPage)
        assertEquals(3, state.searchTotalPages)
        assertEquals("Python 编程第2页", state.searchResults.single().title)

        // Page load failure keeps currently visible page results instead of blanking the screen
        library.searchFailure = IllegalStateException("timeout")
        viewModel.loadLibrarySearchPage(3)
        state = viewModel.uiState.value.library
        assertEquals(2, state.searchPage)
        assertEquals("Python 编程第2页", state.searchResults.single().title)
        assertNotNull(state.searchError)
    }

    @Test
    fun `notification targets route to shower life add device and alerts`() {
        viewModel.handleNotificationTarget(com.slu.campus.widget.ReminderNotifications.NAV_LIFE)
        assertEquals(MainTab.LIFE, viewModel.uiState.value.tab)

        viewModel.handleNotificationTarget(com.slu.campus.widget.ReminderNotifications.NAV_ADD_DEVICE)
        assertEquals(DetailRoute.BindQzxy, viewModel.uiState.value.detail)

        viewModel.handleNotificationTarget(com.slu.campus.widget.ReminderNotifications.NAV_ALERTS)
        assertEquals(DetailRoute.Alerts, viewModel.uiState.value.detail)
    }

    @Test
    fun `course custom room updates building schedule and persists across restart`() {
        viewModel.loadXqeSchools()
        viewModel.selectXqeSchool(xqe.schoolsList.first())
        viewModel.submitXqeLogin("20230001", "xqe-pass")

        val mondayFirst = viewModel.uiState.value.xqe.week!!.coursesFor(1).first()
        // Sample course is in "博学楼 B203" -> normalized to "B203" (BCFGQ -> 08:15-09:50)
        assertEquals("B203", mondayFirst.room)
        assertEquals("08:15", mondayFirst.startTime)
        assertEquals("09:50", mondayFirst.endTime)

        // Override to DEHK building + verify custom start/end time override
        viewModel.setCourseCustomRoom(mondayFirst, "明德楼 d-02室")
        val updated = viewModel.uiState.value.xqe.week!!.coursesFor(1).first()
        assertEquals("D02", updated.room)
        assertEquals("08:10", updated.startTime)
        assertEquals("09:45", updated.endTime)

        assertTrue(viewModel.setCourseCustomSchedule(updated, "A楼000", "08:30", "10:00"))
        val customTimed = viewModel.uiState.value.xqe.week!!.coursesFor(1).first()
        assertEquals("A000", customTimed.room)
        assertEquals("08:30", customTimed.startTime)
        assertEquals("10:00", customTimed.endTime)

        // Restart preserves custom room and custom start/end time
        val restarted = newViewModel()
        val afterRestart = restarted.uiState.value.xqe.week!!.coursesFor(1).first()
        assertEquals("A000", afterRestart.room)
        assertEquals("08:30", afterRestart.startTime)
        assertEquals("10:00", afterRestart.endTime)

        // Clearing custom schedule restores original normalized room and schedule
        assertTrue(viewModel.setCourseCustomSchedule(customTimed, "", "", ""))
        val restored = viewModel.uiState.value.xqe.week!!.coursesFor(1).first()
        assertEquals("B203", restored.room)
        assertEquals("08:15", restored.startTime)
        assertEquals("09:50", restored.endTime)
    }

    @Test
    fun `library monthly goal search history availability check and offline bills cache work`() {
        loginLibrary()
        viewModel.setLibraryMonthlyGoal(15)
        assertEquals(15, viewModel.uiState.value.library.monthlyBorrowGoal)
        assertTrue(viewModel.uiState.value.library.goalIncludeUnreturned)
        viewModel.setLibraryGoalIncludeUnreturned(false)
        assertFalse(viewModel.uiState.value.library.goalIncludeUnreturned)
        val afterGoalRestart = newViewModel().uiState.value.library
        assertEquals(15, afterGoalRestart.monthlyBorrowGoal)
        assertFalse(afterGoalRestart.goalIncludeUnreturned)
        viewModel.setLibraryGoalIncludeUnreturned(true)

        viewModel.searchLibraryBooks("Python")
        viewModel.searchLibraryBooks("算法")
        assertEquals(listOf("算法", "Python"), viewModel.uiState.value.library.searchHistory)

        viewModel.checkLibraryPageAvailability()
        assertEquals(1 to 1, viewModel.uiState.value.library.bookAvailability["0121593034"])

        viewModel.removeLibrarySearchHistory("Python")
        assertEquals(listOf("算法"), viewModel.uiState.value.library.searchHistory)
        viewModel.clearLibrarySearchHistory()
        assertTrue(viewModel.uiState.value.library.searchHistory.isEmpty())

        // Offline bill & library history snapshots restore on restart so monthly m/n never drops to active-only count
        viewModel.loadLibraryHistory(force = true)
        viewModel.submitQzxyLogin("13800138000", "secret123")
        viewModel.submitYktLogin("2023123456", "onecard-secret")
        val restarted = newViewModel().uiState.value
        assertTrue(restarted.library.history.isNotEmpty())
        assertTrue(restarted.qzxy.projectBills.isNotEmpty())
        assertTrue(restarted.qzxy.billsFromCache)
        assertTrue(restarted.ykt.trades.isNotEmpty())
        assertTrue(restarted.ykt.tradesFromCache)
    }
}
