package com.slu.campus

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.slu.campus.data.ReminderSettings
import com.slu.campus.data.ClassReminderMode
import com.slu.campus.online.CachedXqeTimetable
import com.slu.campus.online.LibraryLoan
import com.slu.campus.online.OfflineCacheStore
import com.slu.campus.online.OnlineStore
import com.slu.campus.online.QzxyWallet
import com.slu.campus.online.XqeCourse
import com.slu.campus.online.XqePeriodTime
import com.slu.campus.online.XqeTerm
import com.slu.campus.online.XqeWeek
import com.slu.campus.online.YktBalance
import com.slu.campus.ui.ProjectWalletSummary
import com.slu.campus.widget.CampusWidgetFormatter
import com.slu.campus.widget.DeviceKind
import com.slu.campus.widget.LibraryReminderScheduler
import com.slu.campus.widget.ReminderScheduler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime

@RunWith(RobolectricTestRunner::class)
class OfflineCacheAndWidgetTest {
    private lateinit var app: Application
    private lateinit var cache: OfflineCacheStore

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        app.getSharedPreferences(OfflineCacheStore.PREFS_NAME, Context.MODE_PRIVATE).edit().clear().commit()
        app.getSharedPreferences("slu_reminder_prefs", Context.MODE_PRIVATE).edit().clear().commit()
        app.getSharedPreferences("slu_library_reminder_prefs", Context.MODE_PRIVATE).edit().clear().commit()
        app.getSharedPreferences("slu_online_prefs", Context.MODE_PRIVATE).edit().clear().commit()
        cache = OfflineCacheStore(app)
    }

    @Test
    fun `offline cache scopes by account and disables renew on library loans`() {
        val wallet = QzxyWallet(balance = 42.5, basicMoney = 40.0, givenMoney = 2.5)
        cache.saveQzxyWallets(
            userId = "u1",
            activeProjectId = "p1",
            wallet = wallet,
            projectWallets = mapOf("p1" to ProjectWalletSummary("p1", "洗浴", wallet)),
            updatedAtMs = 1_700_000_000_000L,
        )
        assertNotNull(cache.loadQzxyWallets("u1"))
        assertNull(cache.loadQzxyWallets("u2"))

        cache.saveYktBalance("2024001", YktBalance(wallet0Cents = 8800, wallet1Cents = 500, wallet2Cents = 0), 1_700_000_000_000L)
        assertEquals(8800L, cache.loadYktBalance("2024001")?.balance?.wallet0Cents)
        assertNull(cache.loadYktBalance("2024002"))

        cache.saveLibraryLoans(
            account = "2024001",
            loans = listOf(
                LibraryLoan(
                    key = "k1",
                    title = "数据结构",
                    callNumber = "TP311",
                    location = "第二书库",
                    renewCount = 1,
                    borrowDate = "2026-12-01",
                    dueDate = "2026-12-30",
                    renewable = true,
                    checkboxName = "cb1",
                ),
            ),
        )
        val loadedLoans = cache.loadLibraryLoans("2024001")
        assertNotNull(loadedLoans)
        assertEquals(1, loadedLoans!!.loans.size)
        assertFalse(loadedLoans.loans.single().renewable)
        assertNull(loadedLoans.loans.single().checkboxName)
        assertNull(cache.loadLibraryLoans("other"))
    }

    @Test
    fun `widget formatter handles empty ongoing upcoming and tomorrow preview`() {
        val monday = LocalDate.of(2026, 12, 21)
        val emptyModel = CampusWidgetFormatter.buildTimetableModel(null, today = monday, now = LocalTime.of(9, 0))
        assertEquals("离线课表", emptyModel.badge)
        assertTrue(emptyModel.primaryName.contains("同步课表"))

        val week1 = XqeWeek(
            termCode = "20260",
            week = 1,
            firstMonday = monday,
            maxWeek = 18,
            days = mapOf(
                1 to listOf(
                    XqeCourse(
                        id = "c1",
                        weekday = 1,
                        name = "高等数学",
                        teacher = "王老师",
                        room = "博学楼 B203",
                        sectionsText = "1-2节",
                        startSection = 1,
                        endSection = 2,
                        startTime = "08:00",
                        endTime = "09:35",
                        weeksText = "1-16周",
                        teachingClass = "",
                        courseCode = "",
                    ),
                    XqeCourse(
                        id = "c2",
                        weekday = 1,
                        name = "数据结构",
                        teacher = "李老师",
                        room = "信息楼 A305",
                        sectionsText = "3-4节",
                        startSection = 3,
                        endSection = 4,
                        startTime = "10:00",
                        endTime = "11:35",
                        weeksText = "1-16周",
                        teachingClass = "",
                        courseCode = "",
                    ),
                ),
                2 to listOf(
                    XqeCourse(
                        id = "c3",
                        weekday = 2,
                        name = "大学英语",
                        teacher = "陈老师",
                        room = "明德楼 C108",
                        sectionsText = "1-2节",
                        startSection = 1,
                        endSection = 2,
                        startTime = "08:00",
                        endTime = "09:35",
                        weeksText = "1-16周",
                        teachingClass = "",
                        courseCode = "",
                    ),
                ),
            ),
        )
        val cached = CachedXqeTimetable(
            userId = "u1",
            terms = listOf(XqeTerm("20260", "2026第一学期", isCurrent = true)),
            selectedTermCode = "20260",
            periodTimes = mapOf(1 to XqePeriodTime(1, "08:00", "08:45")),
            weeks = mapOf("20260:1" to week1),
            maxWeek = 18,
            updatedAtMs = 1_700_000_000_000L,
        )

        val ongoing = CampusWidgetFormatter.buildTimetableModel(cached, today = monday, now = LocalTime.of(8, 30))
        assertTrue(ongoing.badge.startsWith("正在上课"))
        assertEquals("高等数学", ongoing.primaryName)
        assertEquals(1, ongoing.extraLines.size)

        val upcoming = CampusWidgetFormatter.buildTimetableModel(cached, today = monday, now = LocalTime.of(9, 45))
        assertTrue(upcoming.badge.startsWith("下一节课"))
        assertEquals("数据结构", upcoming.primaryName)

        val tomorrow = CampusWidgetFormatter.buildTimetableModel(cached, today = monday, now = LocalTime.of(18, 0))
        assertTrue(tomorrow.badge.startsWith("明日早课预告"))
        assertEquals("大学英语", tomorrow.primaryName)
    }

    @Test
    fun `device reminder plan persists in snapshot and clears after fire`() {
        val now = System.currentTimeMillis()
        val settings = ReminderSettings(deviceReminderEnabled = true)
        ReminderScheduler.scheduleDeviceReminder(app, settings, DeviceKind.WASHER, now + 600_000L, "标准洗")
        val snapshot = ReminderScheduler.loadScheduleSnapshot(app, nowMs = now)
        assertTrue(snapshot.activeDeviceSummary.orEmpty().contains("洗衣机"))

        ReminderScheduler.restoreDeviceAlarms(app)
        assertTrue(ReminderScheduler.loadScheduleSnapshot(app, nowMs = now).activeDeviceSummary.orEmpty().contains("洗衣机"))

        ReminderScheduler.clearFiredDevicePlan(app, DeviceKind.WASHER.key)
        assertNull(ReminderScheduler.loadScheduleSnapshot(app, nowMs = now).activeDeviceSummary)
    }

    @Test
    fun `multi-slot class reminders persist every offset instead of overwriting one alarm`() {
        val tomorrow = LocalDate.now().plusDays(1)
        val firstMonday = tomorrow.minusDays((tomorrow.dayOfWeek.value - 1).toLong())
        val week = XqeWeek(
            termCode = "2026-1",
            week = 1,
            firstMonday = firstMonday,
            maxWeek = 20,
            days = mapOf(
                tomorrow.dayOfWeek.value to listOf(
                    XqeCourse(
                        id = "multi-1",
                        weekday = tomorrow.dayOfWeek.value,
                        name = "多次提醒测试课",
                        teacher = "老师",
                        room = "A101",
                        sectionsText = "1-2",
                        startSection = 1,
                        endSection = 2,
                        startTime = "23:59",
                        endTime = "23:59",
                        weeksText = "1-16",
                        teachingClass = "测试班",
                        courseCode = "TEST-1",
                    ),
                ),
            ),
        )
        val settings = ReminderSettings(
            classReminderEnabled = true,
            classReminderMode = ClassReminderMode.MULTIPLE,
            classReminderOffsetsMinutes = listOf(60, 10),
        )
        ReminderScheduler.applyClassReminders(app, settings, week, emptyMap())
        val snapshot = ReminderScheduler.loadScheduleSnapshot(app)
        assertEquals(2, snapshot.upcomingClassCount)
    }

    @Test
    fun `online store persists library reminder settings and scheduler honors toggle`() {
        val store = OnlineStore(app)
        store.saveReminderSettings(
            ReminderSettings(
                classReminderEnabled = true,
                classLeadMinutes = 15,
                deviceReminderEnabled = true,
                lowBalanceReminderEnabled = true,
                lowBalanceThresholdYuan = 20,
                libraryReminderEnabled = false,
                libraryLeadDays = 5,
            ),
        )
        val loaded = store.loadReminderSettings()
        assertFalse(loaded.libraryReminderEnabled)
        assertEquals(5, loaded.libraryLeadDays)

        LibraryReminderScheduler.saveCachedLoans(
            app,
            listOf(LibraryLoan("k1", "高等数学", "O13", "一楼", 0, "2026-12-01", "2026-12-23")),
        )
        assertEquals(1, LibraryReminderScheduler.loadCachedLoans(app).size)
        // Should not throw when disabled or enabled
        LibraryReminderScheduler.handleDueCheck(app, today = LocalDate.of(2026, 12, 21))
    }
}
