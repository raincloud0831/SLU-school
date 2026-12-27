package com.slu.campus

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.slu.campus.online.*
import com.slu.campus.ui.*
import com.slu.campus.ui.screens.lifeDeviceActivityLabel
import com.slu.campus.widget.DeviceKind
import com.slu.campus.widget.DeviceLiveStatusService
import com.slu.campus.widget.ReminderScheduler
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CampusLifeStatusTest {
    private lateinit var app: Application
    private val q = FakeQzxyRemoteForTests()
    private val category = LifeCategory.DRINKING

    @Before
    fun setup() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        app = ApplicationProvider.getApplicationContext()
        listOf("slu_online_prefs", "slu_secure_store", "slu_campus_prefs", "slu_offline_cache", "slu_reminder_prefs")
            .forEach { app.getSharedPreferences(it, 0).edit().clear().commit() }
    }

    @After
    fun teardown() {
        DeviceLiveStatusService.stop(app)
        Dispatchers.resetMain()
    }

    private fun login(remote: QzxyRemote = q) = CampusViewModel(
        app, qzxyRemote = remote, autoSync = false, bleClient = FakeBleClientForTests(),
    ).also {
        it.submitQzxyLogin("13800001111", "sample")
        check(it.uiState.value.qzxy.isLoggedIn)
    }

    private fun CampusViewModel.bind(device: QzxyDeviceInfo) {
        q.deviceByMac[device.macAddress] = device
        submitDeviceCode(device.macAddress)
        check(uiState.value.qzxy.selectedDevice(device.category!!)?.snCode == device.snCode)
        closeDetail()
    }

    @Test
    fun `home refresh follows offline idle occupied and recovery`() {
        val vm = login()
        val device = sampleDrinkingDevice()
        vm.bind(device)
        fun badge() = lifeDeviceActivityLabel(vm.uiState.value.qzxy, category)
        vm.refreshHome()
        assertEquals("空闲", badge())
        q.deviceByMac[device.macAddress] = device.copy(onlineStatusId = 0)
        vm.refreshHome()
        assertEquals("离线", badge())
        q.deviceByMac[device.macAddress] = device
        q.usingQueue.add(QzxyUsingOrder("other", snCode = device.snCode, isOwner = false))
        vm.refreshHome()
        assertEquals("他人使用中", badge())
        vm.refreshBoundDeviceStatuses()
        assertEquals("空闲", badge())
    }

    @Test
    fun `all four offline cards avoid stale idle labels`() {
        val state = QzxyUiState(
            devices = listOf(sampleDrinkingDevice(), sampleShowerDevice(), sampleWasherDevice(), sampleHairdryerDevice())
                .map { it.copy(onlineStatusId = 0) },
            usage = mapOf(category to LifeUsageState.Idle, LifeCategory.SHOWER to LifeUsageState.Idle),
            washer = WasherUiState(refreshedAtMs = 1),
            hairdryer = HairdryerUiState(refreshedAtMs = 1),
        )
        LifeCategory.entries.forEach { assertEquals(it.name, "离线", lifeDeviceActivityLabel(state, it)) }
    }

    @Test
    fun `network error does not mean device is idle or offline`() {
        val failed = object : QzxyRemote by q {
            override suspend fun queryUsing(session: QzxySession, snCode: String): QzxyUsingOrder? =
                throw OnlineException("network error")
        }
        val vm = login(failed)
        vm.bind(sampleDrinkingDevice())
        vm.refreshHome()
        assertEquals("待刷新", lifeDeviceActivityLabel(vm.uiState.value.qzxy, category))
    }

    @Test
    fun `late idle response cannot erase a new water order`() {
        val gate = CompletableDeferred<Unit>()
        val remote = object : QzxyRemote by q {
            var calls = 0
            override suspend fun queryUsing(session: QzxySession, snCode: String): QzxyUsingOrder? {
                if (++calls == 1) gate.await()
                return null
            }
        }
        val vm = login(remote)
        val device = sampleDrinkingDevice()
        vm.bind(device)
        vm.refreshLifeUsage(category)
        q.downResultQueue.add(QzxyDownRateResult("water-order", deviceSnCode = device.snCode, autoDisConSeconds = 120))
        vm.startLifeWater(category)
        gate.complete(Unit)
        assertEquals("使用中", lifeDeviceActivityLabel(vm.uiState.value.qzxy, category))
        assertNotNull(ReminderScheduler.loadScheduleSnapshot(app).activeDeviceSummary)
    }

    @Test
    fun `bound devices of the same type retain individual status`() {
        val other = sampleDrinkingDevice().copy(snCode = "other-device", macAddress = "AABBCCDDEE22")
        val vm = login(object : QzxyRemote by q {
            override suspend fun queryUsing(session: QzxySession, snCode: String) =
                if (snCode == other.snCode) QzxyUsingOrder("other-order", snCode = snCode, isOwner = false) else null
        })
        vm.bind(other)
        vm.bind(sampleDrinkingDevice())
        vm.refreshBoundDeviceStatuses()
        val state = vm.uiState.value.qzxy
        assertEquals("他人使用中", lifeDeviceActivityLabel(state, other))
        assertEquals("空闲", lifeDeviceActivityLabel(state, category))
        assertTrue(state.refreshingDevices.isEmpty())
        assertNull(ReminderScheduler.loadScheduleSnapshot(app).activeDeviceSummary)
    }

    @Test
    fun `opening a cold app preserves a matching automatic water deadline`() {
        val vm = login()
        val device = sampleDrinkingDevice()
        vm.bind(device)
        q.downResultQueue.add(QzxyDownRateResult("mine", deviceSnCode = device.snCode, autoDisConSeconds = 180))
        vm.startLifeWater(category)
        val user = vm.uiState.value.qzxy.session!!.userId
        fun countdown(order: String) = ReminderScheduler.savedCountdown(
            app, DeviceKind.DRINKING, user, device.snCode, order, device.projectId!!,
        )
        val original = countdown("mine")!!
        assertEquals(180, original.durationSeconds)
        val cold = CampusViewModel(app, qzxyRemote = q, autoSync = false, bleClient = FakeBleClientForTests())
        cold.syncPeriodicFeatures()
        assertEquals(original, countdown("mine"))
        q.usingQueue.add(QzxyUsingOrder("mine", snCode = device.snCode, isOwner = true))
        cold.refreshLifeUsage(category)
        assertEquals(original, countdown("mine"))
        assertNull(countdown("different"))
        cold.refreshLifeUsage(category)
        assertNull(countdown("mine"))
    }

    @Test
    fun `a delayed order on a different device cannot be closed here`() {
        val vm = login()
        vm.bind(sampleDrinkingDevice())
        q.usingQueue.add(QzxyUsingOrder("order", snCode = "unrelated", isOwner = true))
        vm.refreshLifeUsage(category)
        assertFalse(vm.uiState.value.qzxy.usage[category] is LifeUsageState.Mine)
        assertNull(ReminderScheduler.loadScheduleSnapshot(app).activeDeviceSummary)
    }

    @Test
    fun `a washer poll owned by someone else cannot schedule my countdown`() {
        val vm = login()
        vm.bind(sampleWasherDevice())
        q.washerStatusQueue.add(
            WasherStatus(isOwner = false, accountId = "other", orderKey = "foreign", remainingSeconds = 180),
        )
        vm.startWasher(q.modes.first())
        assertEquals("他人使用中", lifeDeviceActivityLabel(vm.uiState.value.qzxy, LifeCategory.WASHER))
        assertNull(ReminderScheduler.loadScheduleSnapshot(app).activeDeviceSummary)
    }

    @Test
    fun `dryer settlement ignores unrelated amounts and unconfirmed zero`() = runBlocking {
        val session = login().uiState.value.qzxy.session!!
        q.consumeQueue.add(QzxyConsumeResult(8.0, orderNo = "different"))
        q.consumeQueue.add(QzxyConsumeResult(0.0, orderNo = "current", amountConfirmed = false))
        q.consumeQueue.add(QzxyConsumeResult(0.50, orderNo = "current"))
        val result = QzxyController.stopHairdryerAndConfirm(q, session, sampleHairdryerDevice(), "current", 3, 0L)
        assertTrue(result.closedConfirmed)
        assertEquals(0.50, result.consume!!.amountYuan, 0.001)
    }

    @Test
    fun `mismatched project on recharge never places an order`() {
        val project = QzxyProject("906", "other project")
        q.projectsValue = q.projectsValue + project
        val vm = login(object : QzxyRemote by q {
            override suspend fun switchProject(session: QzxySession, projectId: String) =
                QzxyProjectSwitchResult(session = session, projectName = "original")
        })
        vm.rechargeProject(project)
        vm.loadRechargeOptions()
        vm.submitRecharge()
        assertEquals(0, q.rechargeOrderCalls)
        assertFalse(vm.uiState.value.qzxy.recharge.placing)
    }

    @Test
    fun `unavailable status endpoints do not leave stale idle badges`() {
        var unavailable = false
        val vm = login(object : QzxyRemote by q {
            override suspend fun washerStatus(session: QzxySession, device: QzxyDeviceInfo): WasherStatus =
                if (unavailable) throw OnlineException("offline") else q.washerStatus(session, device)

            override suspend fun queryUsing(session: QzxySession, snCode: String): QzxyUsingOrder? =
                if (unavailable) throw OnlineException("offline") else null

            override suspend fun queryDownRateResult(session: QzxySession, snCode: String): QzxyDownRateResult? =
                if (unavailable) throw OnlineException("offline") else null
        })
        vm.bind(sampleWasherDevice())
        vm.bind(sampleHairdryerDevice())
        fun labels() = listOf(LifeCategory.WASHER, LifeCategory.HAIR_DRYER)
            .map { lifeDeviceActivityLabel(vm.uiState.value.qzxy, it) }
        vm.refreshHome()
        assertEquals(listOf("空闲", "空闲"), labels())
        unavailable = true
        vm.refreshHome()
        assertEquals(listOf("待刷新", "待刷新"), labels())
    }
}
