package com.slu.campus.widget

import com.slu.campus.data.ReminderSettings
import com.slu.campus.online.CachedDormLeaveSnapshot
import com.slu.campus.online.CachedLibraryHistorySnapshot
import com.slu.campus.online.CachedLibraryLoansSnapshot
import com.slu.campus.online.CachedQzxyWallets
import com.slu.campus.online.CachedXqeExams
import com.slu.campus.online.CachedXqeTimetable
import com.slu.campus.online.CachedYktBalance
import com.slu.campus.online.DormLeaveRecord
import com.slu.campus.online.LibraryHistoryItem
import com.slu.campus.online.LibraryLoan
import com.slu.campus.online.QzxyWallet
import com.slu.campus.online.XqeCourse
import com.slu.campus.online.XqeExamItem
import com.slu.campus.online.XqeExamRound
import com.slu.campus.online.XqeTerm
import com.slu.campus.online.XqeWeek
import com.slu.campus.online.YktBalance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class CampusWidgetFormatterTest {

    @Test
    fun timetableModelShowsCountdownForUpcomingAndRemainingForOngoing() {
        val course1 = XqeCourse(
            id = "c1",
            name = "数据结构",
            teacher = "王老师",
            room = "A204",
            weekday = 1,
            startSection = 1,
            endSection = 2,
            sectionsText = "1-2",
            weeksText = "1-16周",
            teachingClass = "计科1班",
            courseCode = "CS101",
            startTime = "08:15",
            endTime = "09:50",
        )
        val course2 = XqeCourse(
            id = "c2",
            name = "操作系统",
            teacher = "李老师",
            room = "D302",
            weekday = 1,
            startSection = 3,
            endSection = 4,
            sectionsText = "3-4",
            weeksText = "1-16周",
            teachingClass = "计科1班",
            courseCode = "CS102",
            startTime = "10:00",
            endTime = "11:35",
        )
        val week = XqeWeek(
            termCode = "2026-1",
            week = 1,
            firstMonday = LocalDate.of(2026, 9, 7),
            maxWeek = 20,
            days = mapOf(1 to listOf(course1, course2)),
        )
        val cache = CachedXqeTimetable(
            userId = "u1",
            terms = listOf(XqeTerm("2026-1", "26-27第一学期", isCurrent = true)),
            selectedTermCode = "2026-1",
            periodTimes = emptyMap(),
            weeks = mapOf("2026-1:1" to week),
            maxWeek = 20,
            updatedAtMs = 1_700_000_000_000L,
        )

        val beforeFirst = CampusWidgetFormatter.buildTimetableModel(
            cache = cache,
            today = LocalDate.of(2026, 9, 7),
            now = LocalTime.of(7, 55),
        )
        assertTrue(beforeFirst.badge.startsWith("下一节课"))
        assertTrue(beforeFirst.badge.contains("20 分钟后"))
        assertEquals("20分后", beforeFirst.compactCountdown)
        assertEquals("数据结构", beforeFirst.primaryName)

        val duringFirst = CampusWidgetFormatter.buildTimetableModel(
            cache = cache,
            today = LocalDate.of(2026, 9, 7),
            now = LocalTime.of(9, 10),
        )
        assertTrue(duringFirst.badge.contains("正在上课"))
        assertTrue(duringFirst.badge.contains("40 分钟"))
        assertEquals("余40分", duringFirst.compactCountdown)
    }

    @Test
    fun quickModelDisplaysTwoQuzhiWalletsAndLowBalanceFlag() {
        val ykt = CachedYktBalance(
            workNo = "20260001",
            balance = YktBalance(wallet0Cents = 1250L),
            updatedAtMs = 1_700_000_000_000L,
        )
        val qzxy = CachedQzxyWallets(
            userId = "u1",
            activeProjectId = "p1",
            wallet = QzxyWallet(balance = 18.5),
            projectWallets = linkedMapOf(
                "p1" to QzxyWallet(balance = 18.5),
                "p2" to QzxyWallet(balance = 6.2),
            ),
            updatedAtMs = 1_700_000_000_000L,
            projectNames = mapOf("p1" to "三联学院洗浴热水", "p2" to "宿舍直饮水"),
        )
        val model = CampusWidgetFormatter.buildQuickModel(
            yktCache = ykt,
            qzxyCache = qzxy,
            reminders = ReminderSettings(lowBalanceReminderEnabled = true, lowBalanceThresholdYuan = 20),
        )
        assertTrue(model.yktLowBalance)
        assertEquals("洗浴钱包", model.primaryQzxy.label)
        assertNotNull(model.secondaryQzxy)
        assertEquals("饮水钱包", model.secondaryQzxy?.label)

        val singleWallet = CampusWidgetFormatter.buildQuickModel(
            yktCache = ykt,
            qzxyCache = qzxy.copy(projectWallets = mapOf("p1" to QzxyWallet(balance = 18.5))),
            reminders = ReminderSettings(lowBalanceReminderEnabled = false, lowBalanceThresholdYuan = 20),
        )
        assertFalse(singleWallet.yktLowBalance)
        assertNull(singleWallet.secondaryQzxy)
    }

    @Test
    fun digestModelAggregatesExamCountdownLibraryGoalAndDormStatus() {
        val today = LocalDate.of(2026, 12, 22)
        val round = XqeExamRound("2026-1", "26-27第一学期", "r1", "期末考试")
        val examsCache = CachedXqeExams(
            userId = "u1",
            rounds = listOf(round),
            examsByRound = mapOf(
                "2026-1|r1" to listOf(
                    XqeExamItem("已考科目", "2026-12-20 09:00-11:00", "A101", "12", "闭卷"),
                    XqeExamItem("高等数学", "2026-12-25 14:00-16:00", "B203", "28", "闭卷"),
                    XqeExamItem("大学英语", "2026-12-29 09:00-11:00", "C105", "05", "闭卷"),
                ),
            ),
            updatedAtMs = 1_700_000_000_000L,
        )
        val loans = CachedLibraryLoansSnapshot(
            account = "u1",
            loans = listOf(
                LibraryLoan(
                    key = "k1",
                    title = "编译原理",
                    callNumber = "TP314",
                    borrowDate = "2026-12-10",
                    dueDate = "2027-01-10",
                ),
            ),
            updatedAtMs = 1_700_000_000_000L,
        )
        val history = CachedLibraryHistorySnapshot(
            account = "u1",
            history = listOf(
                LibraryHistoryItem("计算机网络", "TP393", "2026-12-03", "2026-12-12"),
                LibraryHistoryItem("数据库系统", "TP311", "2026-12-05", "2026-12-15"),
            ),
            updatedAtMs = 1_700_000_000_000L,
        )
        val dorm = CachedDormLeaveSnapshot(
            account = "u1",
            leaveTypes = emptyList(),
            campuses = emptyList(),
            latestRecord = DormLeaveRecord(
                id = "d1",
                typeName = "事假",
                beginTime = "2026-12-22 16:10:00",
                finishTime = "2026-12-22 20:30:00",
                flowState = 0,
            ),
            records = emptyList(),
            totalCount = 1,
            updatedAtMs = 1_700_000_000_000L,
        )

        val model = CampusWidgetFormatter.buildDigestModel(
            examsCache = examsCache,
            loansCache = loans,
            historyCache = history,
            dormCache = dorm,
            monthlyLibraryGoal = 12,
            includeUnreturned = true,
            today = today,
            now = LocalTime.of(10, 0),
        )
        assertEquals("距开考 3 天", model.examBadge)
        assertEquals("高等数学", model.examTitle)
        assertTrue(model.examDetail.contains("B203"))
        assertTrue(model.examUrgent)
        assertEquals("12月借阅 · 差 9 本", model.libraryLabel)
        assertEquals("3 / 12 本", model.libraryValue)
        assertFalse(model.libraryCompleted)
        assertEquals("报备 · 事假", model.dormLabel)
        assertTrue(model.dormValue.startsWith("审批中"))
        assertTrue(model.dormActive)
    }
}
