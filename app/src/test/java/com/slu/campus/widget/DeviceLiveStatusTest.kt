package com.slu.campus.widget

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.slu.campus.FakeBleClientForTests
import com.slu.campus.FakeQzxyRemoteForTests
import com.slu.campus.online.LifeCategory
import com.slu.campus.online.QzxyDownRateResult
import com.slu.campus.sampleDrinkingDevice
import com.slu.campus.ui.CampusViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import com.slu.campus.online.WasherStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DeviceLiveStatusTest {
    private lateinit var app: Application

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        Shadows.shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val manager = app.getSystemService(NotificationManager::class.java)
        Shadows.shadowOf(manager).setNotificationsEnabled(true)
    }

    @Test
    fun `remaining seconds round up and clamp at zero`() {
        assertEquals(13, remainingSecondsUntil(12_500L, 0L))
        assertEquals(12, remainingSecondsUntil(12_000L, 0L))
        assertEquals(1, remainingSecondsUntil(1L, 0L))
        assertEquals(0, remainingSecondsUntil(0L, 0L))
        assertEquals(0, remainingSecondsUntil(-5_000L, 0L))
    }

    @Test
    fun `only own active washer with positive remaining time produces live deadline`() {
        val own = WasherStatus(isOwner = true, remainingSeconds = 30, orderKey = "MY", liquidOrderStatus = 0)
        assertEquals(31_000L, washerLiveEndAtMs(own, 1_000L))
        assertNull(washerLiveEndAtMs(own.copy(isOwner = false), 1_000L))
        assertNull(washerLiveEndAtMs(own.copy(liquidOrderStatus = 1), 1_000L))
        assertNull(washerLiveEndAtMs(own.copy(remainingSeconds = 0), 1_000L))
        assertNull(washerLiveEndAtMs(own, null))
    }

    @Test
    fun `next tick wakes on the next whole second boundary`() {
        val now = 10_000L
        assertEquals(365L, nextLiveStatusTickDelayMs(listOf(now + 12_345L), now))
        assertEquals(1020L, nextLiveStatusTickDelayMs(listOf(now + 1_000L), now))
        assertNull(nextLiveStatusTickDelayMs(listOf(now - 1L), now))
    }

    @Test
    fun `ongoing notification progress advances as remaining time decreases`() {
        val anchor = 2_000_000L
        val first = ReminderNotifications.buildOngoingDeviceStatus(
            app,
            LiveDeviceNotificationSpec(
                kind = DeviceKind.WASHER,
                title = "洗衣机运行中 · 标准洗",
                subtitle = "3号楼 5层",
                anchorTimeMs = anchor,
                countDown = true,
                totalSeconds = 2400,
                remainingSeconds = 1200,
                navTarget = ReminderNotifications.NAV_WASHER,
            ),
        )
        assertNotNull(first)
        assertEquals(1200, first!!.extras.getInt(Notification.EXTRA_PROGRESS))
        assertEquals(2400, first.extras.getInt(Notification.EXTRA_PROGRESS_MAX))
        assertTrue(first.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER))
        assertTrue(first.extras.getBoolean(Notification.EXTRA_CHRONOMETER_COUNT_DOWN))
        assertEquals(anchor, first.`when`)

        val later = ReminderNotifications.buildOngoingDeviceStatus(
            app,
            LiveDeviceNotificationSpec(
                kind = DeviceKind.WASHER,
                title = "洗衣机运行中 · 标准洗",
                subtitle = "3号楼 5层",
                anchorTimeMs = anchor,
                countDown = true,
                totalSeconds = 2400,
                remainingSeconds = 600,
                navTarget = ReminderNotifications.NAV_WASHER,
            ),
        )!!
        assertEquals(1800, later.extras.getInt(Notification.EXTRA_PROGRESS))
        assertEquals(2400, later.extras.getInt(Notification.EXTRA_PROGRESS_MAX))
    }

    @Test
    fun `expired countdown becomes static pending notification without negative chronometer`() {
        val notification = ReminderNotifications.buildOngoingDeviceStatus(
            app,
            LiveDeviceNotificationSpec(
                kind = DeviceKind.WASHER,
                title = "洗衣机运行中 · 标准洗",
                subtitle = "3号楼 5层",
                anchorTimeMs = 1_000L,
                countDown = true,
                totalSeconds = 2400,
                remainingSeconds = 0,
                navTarget = ReminderNotifications.NAV_WASHER,
            ),
        )
        assertNotNull(notification)
        assertFalse(notification!!.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER))
        assertFalse(notification.extras.getBoolean(Notification.EXTRA_CHRONOMETER_COUNT_DOWN))
        assertEquals(2400, notification.extras.getInt(Notification.EXTRA_PROGRESS))
        assertEquals(2400, notification.extras.getInt(Notification.EXTRA_PROGRESS_MAX))
        assertEquals("预计已结束，请打开应用刷新状态", notification.extras.getCharSequence(Notification.EXTRA_TEXT).toString())
    }

    @Test
    fun `live service only exists while a device status notification is supplied`() {
        DeviceLiveStatusService.sync(app, null)
        assertNull(Shadows.shadowOf(app).nextStartedService)

        val spec = LiveDeviceNotificationSpec(
            kind = DeviceKind.WASHER,
            title = "洗衣机运行中 · 标准洗",
            subtitle = "3号楼 5层",
            anchorTimeMs = System.currentTimeMillis() + 60_000L,
            countDown = true,
            totalSeconds = 2400,
            remainingSeconds = 60,
            navTarget = ReminderNotifications.NAV_WASHER,
        )
        DeviceLiveStatusService.sync(app, spec)
        val started: Intent? = Shadows.shadowOf(app).nextStartedService
        assertNotNull(started)
        assertEquals(DeviceLiveStatusService::class.java.name, started!!.component?.className)

        val service = Robolectric.buildService(DeviceLiveStatusService::class.java).create().get()
        val result = service.onStartCommand(started, 0, 1)
        assertEquals(android.app.Service.START_NOT_STICKY, result)
        val shadow = Shadows.shadowOf(service)
        assertTrue(shadow.isLastForegroundNotificationAttached)
        assertEquals(DeviceKind.WASHER.ongoingId, shadow.lastForegroundNotificationId)
        val notification = shadow.lastForegroundNotification
        assertNotNull(notification)
        assertEquals(ReminderNotifications.CHANNEL_DEVICE_LIVE, notification.channelId)

        DeviceLiveStatusService.sync(app, null)
        assertNotNull(Shadows.shadowOf(app).nextStoppedService)
    }

    @Test
    fun `legacy keepalive channel and notification are removed`() {
        ReminderNotifications.ensureChannels(app)
        val manager = app.getSystemService(NotificationManager::class.java)
        assertNull(manager.getNotificationChannel(ReminderNotifications.LEGACY_KEEP_ALIVE_CHANNEL))
        ReminderNotifications.removeLegacyKeepAliveNotification(app)
        assertNull(manager.getNotificationChannel(ReminderNotifications.LEGACY_KEEP_ALIVE_CHANNEL))
    }

    @Test
    fun `two settlements coexist and a repeated order updates in place`() {
        val category = com.slu.campus.online.LifeCategory.DRINKING
        for (order in listOf("first", "second", "second")) {
            assertTrue(ReminderNotifications.showWaterFinished(app, category, "test", 0.8, order))
        }
        val manager = app.getSystemService(NotificationManager::class.java)
        assertEquals(2, manager.activeNotifications.count { it.id == 7351 })
    }

    @Test
    fun `live countdown has a system timeout even if the process is gone`() {
        val spec = LiveDeviceNotificationSpec(
            DeviceKind.SHOWER, "Shower", "test", System.currentTimeMillis() + 60_000L,
            true, 120, 60, ReminderNotifications.NAV_SHOWER,
        )
        val notification = ReminderNotifications.buildOngoingDeviceStatus(app, spec)!!
        assertTrue(notification.timeoutAfter in 1..60_000L)
        assertTrue(notification.flags and Notification.FLAG_ONGOING_EVENT != 0)
    }

    @Test
    fun `service survives task removal only for active countdowns`() {
        val component = android.content.ComponentName(app, DeviceLiveStatusService::class.java)
        val info = app.packageManager.getServiceInfo(component, 0)
        assertEquals(0, info.flags and android.content.pm.ServiceInfo.FLAG_STOP_WITH_TASK)
        val spec = LiveDeviceNotificationSpec(
            DeviceKind.WASHER, "washer", "test", System.currentTimeMillis() + 60_000L,
            false, 0, 0, ReminderNotifications.NAV_WASHER,
        )
        DeviceLiveStatusService.sync(app, spec)
        assertNull(Shadows.shadowOf(app).nextStartedService)
    }

    @Test
    @OptIn(ExperimentalCoroutinesApi::class)
    fun `reopening before status arrives keeps the active service until confirmed idle`() {
        val controller = Robolectric.buildService(DeviceLiveStatusService::class.java).create()
        Dispatchers.setMain(UnconfinedTestDispatcher())
        try {
            val remote = FakeQzxyRemoteForTests()
            val device = sampleDrinkingDevice()
            remote.deviceByMac[device.macAddress] = device
            fun model() = CampusViewModel(app, qzxyRemote = remote, autoSync = false, bleClient = FakeBleClientForTests())
            val vm = model()
            vm.submitQzxyLogin("13800001111", "sample")
            vm.submitDeviceCode(device.macAddress)
            vm.refreshLifeUsage(LifeCategory.DRINKING)
            remote.downResultQueue.add(QzxyDownRateResult("mine", deviceSnCode = device.snCode, autoDisConSeconds = 120))
            vm.startLifeWater(LifeCategory.DRINKING)
            val shadow = Shadows.shadowOf(app)
            val start = generateSequence { shadow.nextStartedService }.last()
            controller.get().onStartCommand(start, 0, 1)
            val cold = model()
            generateSequence { shadow.nextStoppedService }.toList()
            cold.syncPeriodicFeatures()
            assertNull(shadow.nextStoppedService)
            cold.refreshLifeUsage(LifeCategory.DRINKING)
            assertNotNull(shadow.nextStoppedService)
        } finally {
            controller.destroy()
            DeviceLiveStatusService.stop(app)
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `multiple countdowns share one service and deadline corrections are forwarded`() {
        val now = System.currentTimeMillis()
        val short = LiveDeviceNotificationSpec(
            DeviceKind.WASHER, "washer", "test", now + 5_000L, true, 10, 5, ReminderNotifications.NAV_WASHER,
        )
        val long = LiveDeviceNotificationSpec(
            DeviceKind.DRINKING, "water", "test", now + 60_000L, true, 180, 60, ReminderNotifications.NAV_DRINKING,
        )
        val shadow = Shadows.shadowOf(app)
        val controller = Robolectric.buildService(DeviceLiveStatusService::class.java).create()
        try {
            DeviceLiveStatusService.syncActive(app, listOf(short, long))
            val first = shadow.nextStartedService!!
            assertEquals(DeviceKind.DRINKING.key, first.getStringExtra("kind"))
            controller.get().onStartCommand(first, 0, 1)
            DeviceLiveStatusService.syncActive(app, listOf(long.copy(remainingSeconds = 59), short))
            assertNull(shadow.nextStartedService)
            DeviceLiveStatusService.syncActive(app, listOf(short, long.copy(anchorTimeMs = now + 90_000L)))
            assertEquals(now + 90_000L, shadow.nextStartedService!!.getLongExtra("anchor", 0L))
        } finally {
            controller.destroy()
            DeviceLiveStatusService.stop(app)
        }
    }
}
