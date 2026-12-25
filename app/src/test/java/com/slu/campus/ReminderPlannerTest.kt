package com.slu.campus

import com.slu.campus.data.ReminderPlanner
import com.slu.campus.data.ReminderSettings
import com.slu.campus.data.ClassReminderMode
import com.slu.campus.online.XqeCourse
import com.slu.campus.online.XqePeriodTime
import com.slu.campus.online.XqeWeek
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

class ReminderPlannerTest {
    private val zone = ZoneId.of("Asia/Shanghai")
    private val periods = mapOf(
        1 to XqePeriodTime(1, "08:00", "08:45"),
        2 to XqePeriodTime(2, "08:50", "09:35"),
        3 to XqePeriodTime(3, "10:00", "10:45"),
    )
    private val monday = LocalDate.of(2026, 12, 21)
    private val week = XqeWeek(
        termCode = "2026-1",
        week = 1,
        firstMonday = monday,
        maxWeek = 20,
        days = mapOf(
            1 to listOf(
                XqeCourse(
                    id = "c1",
                    weekday = 1,
                    name = "高等数学",
                    teacher = "张老师",
                    room = "A101",
                    sectionsText = "1-2",
                    startSection = 1,
                    endSection = 2,
                    startTime = "08:00",
                    endTime = "09:35",
                    weeksText = "1-16",
                    teachingClass = "数学1班",
                    courseCode = "MATH101",
                ),
                XqeCourse(
                    id = "c2",
                    weekday = 1,
                    name = "大学英语",
                    teacher = "李老师",
                    room = "B202",
                    sectionsText = "3",
                    startSection = 3,
                    endSection = 3,
                    startTime = "",
                    endTime = "",
                    weeksText = "1-16",
                    teachingClass = "英语2班",
                    courseCode = "ENG101",
                ),
            ),
            2 to listOf(
                XqeCourse(
                    id = "c3",
                    weekday = 2,
                    name = "体育",
                    teacher = "王老师",
                    room = "操场",
                    sectionsText = "1-2",
                    startSection = 1,
                    endSection = 2,
                    startTime = "",
                    endTime = "",
                    weeksText = "1-16",
                    teachingClass = "体育1班",
                    courseCode = "PE101",
                ),
            ),
        ),
    )

    @Test
    fun `class reminders are scheduled only for upcoming current week courses`() {
        val now = ZonedDateTime.of(monday, LocalTime.of(7, 30), zone)
        val plans = ReminderPlanner.planClassReminders(week, periods, leadMinutes = 15, now = now)
        assertEquals(3, plans.size)
        assertEquals(listOf("高等数学", "大学英语", "体育"), plans.map { it.courseName })
        val first = plans.first()
        assertEquals(ZonedDateTime.of(monday, LocalTime.of(7, 45), zone).toInstant().toEpochMilli(), first.triggerAtMs)
        assertEquals("A101", first.room)
        assertEquals("08:00", first.startTime)
        assertEquals("09:35", first.endTime)
        assertEquals("12月21日", first.dateLabel)
        assertEquals(15, first.leadMinutes)
        assertEquals(3, plans.map { it.requestCode }.distinct().size)
        assertTrue(plans.zipWithNext().all { (a, b) -> a.triggerAtMs <= b.triggerAtMs })

        val later = ZonedDateTime.of(monday, LocalTime.of(7, 50), zone)
        val remaining = ReminderPlanner.planClassReminders(week, periods, leadMinutes = 15, now = later)
        // Monday 08:00 and 10:00 are within 15 minutes? 08:00 trigger 07:45 is past; 10:00 trigger 09:45 stays.
        assertEquals(listOf("大学英语", "体育"), remaining.map { it.courseName })
        assertEquals("10:00", remaining.first().startTime)

        assertTrue(ReminderPlanner.planClassReminders(null, periods, 10, now).isEmpty())
    }

    @Test
    fun `reminder settings normalize unsupported values`() {
        val normalized = ReminderPlanner.normalize(
            ReminderSettings(
                classReminderEnabled = true,
                classLeadMinutes = 7,
                deviceReminderEnabled = false,
                lowBalanceReminderEnabled = true,
                lowBalanceThresholdYuan = 99,
                libraryReminderEnabled = false,
                libraryLeadDays = 99,
            ),
        )
        assertEquals(7, normalized.classLeadMinutes)
        assertEquals(20, normalized.lowBalanceThresholdYuan)
        assertEquals(3, normalized.libraryLeadDays)
        assertTrue(normalized.classReminderEnabled)
        assertTrue(normalized.lowBalanceReminderEnabled)
        assertEquals(false, normalized.deviceReminderEnabled)
        assertEquals(false, normalized.libraryReminderEnabled)
        val valid = ReminderPlanner.normalize(
            normalized.copy(classLeadMinutes = 30, lowBalanceThresholdYuan = 50, libraryLeadDays = 5),
        )
        assertEquals(30, valid.classLeadMinutes)
        assertEquals(50, valid.lowBalanceThresholdYuan)
        assertEquals(5, valid.libraryLeadDays)
        assertTrue(ReminderSettings().backgroundKeepAliveEnabled)
        assertTrue(valid.copy(backgroundKeepAliveEnabled = false).let(ReminderPlanner::normalize).let { !it.backgroundKeepAliveEnabled })
    }

    @Test
    fun `single class reminder accepts any minute in one day and keeps legacy value`() {
        val custom = ReminderPlanner.normalize(
            ReminderSettings(
                classReminderEnabled = true,
                classLeadMinutes = 47,
                classReminderMode = ClassReminderMode.SINGLE,
            ),
        )
        assertEquals(47, custom.classLeadMinutes)
        assertEquals(listOf(47), custom.classLeadOffsetsMinutes)

        val tooLarge = ReminderPlanner.normalize(custom.copy(classLeadMinutes = 1441))
        assertEquals(10, tooLarge.classLeadMinutes)
        val zero = ReminderPlanner.normalize(custom.copy(classLeadMinutes = 0))
        assertEquals(10, zero.classLeadMinutes)
    }

    @Test
    fun `multiple class reminders normalize arbitrary offsets and deduplicate`() {
        val normalized = ReminderPlanner.normalize(
            ReminderSettings(
                classReminderEnabled = true,
                classReminderMode = ClassReminderMode.MULTIPLE,
                classReminderOffsetsMinutes = listOf(60, 5, 60, 0, 1441, 15, 1440),
            ),
        )
        assertEquals(ClassReminderMode.MULTIPLE, normalized.classReminderMode)
        assertEquals(listOf(5, 15, 60, 1440), normalized.classLeadOffsetsMinutes)
        assertEquals(5, normalized.classLeadMinutes)

        val emptyFallsBackToCurrent = ReminderPlanner.normalize(
            ReminderSettings(
                classReminderMode = ClassReminderMode.MULTIPLE,
                classLeadMinutes = 25,
                classReminderOffsetsMinutes = emptyList(),
            ),
        )
        assertEquals(listOf(25), emptyFallsBackToCurrent.classLeadOffsetsMinutes)
    }

    @Test
    fun `multiple class reminders plan every offset with unique request codes`() {
        val now = ZonedDateTime.of(monday, LocalTime.of(7, 0), zone)
        val plans = ReminderPlanner.planClassReminders(
            week = week,
            periods = periods,
            leadMinutes = listOf(5, 30, 90),
            now = now,
        )
        val firstCourse = plans.filter { it.courseName == "高等数学" }
        assertEquals(listOf(30, 5), firstCourse.map { it.leadMinutes })
        assertEquals(
            ZonedDateTime.of(monday, LocalTime.of(7, 30), zone).toInstant().toEpochMilli(),
            firstCourse.first().triggerAtMs,
        )
        assertEquals(
            ZonedDateTime.of(monday, LocalTime.of(7, 55), zone).toInstant().toEpochMilli(),
            firstCourse.last().triggerAtMs,
        )
        assertEquals(8, plans.size)
        assertEquals(plans.size, plans.map { it.requestCode }.distinct().size)
        assertTrue(plans.zipWithNext().all { (a, b) -> a.triggerAtMs <= b.triggerAtMs })
    }

    @Test
    fun `lead duration formatter produces readable hour minute combinations`() {
        assertEquals("5 分钟", ReminderPlanner.formatClassLead(5))
        assertEquals("1 小时", ReminderPlanner.formatClassLead(60))
        assertEquals("1 小时 30 分钟", ReminderPlanner.formatClassLead(90))
        assertEquals("24 小时", ReminderPlanner.formatClassLead(1440))
    }

    @Test
    fun `24 hour lead on Sunday plans Monday next week when next week cache is provided`() {
        val sundayMorning = ZonedDateTime.of(LocalDate.of(2026, 12, 27), LocalTime.of(6, 0), zone)
        val nextWeek = week.copy(week = 2)
        val plans = ReminderPlanner.planClassReminders(
            week = week,
            periods = periods,
            leadMinutes = listOf(1440),
            now = sundayMorning,
            nextWeek = nextWeek,
        )
        val nextMonday = plans.single { it.dateLabel == "12月28日" && it.courseName == "高等数学" }
        assertEquals(1440, nextMonday.leadMinutes)
        assertEquals(
            ZonedDateTime.of(LocalDate.of(2026, 12, 27), LocalTime.of(8, 0), zone).toInstant().toEpochMilli(),
            nextMonday.triggerAtMs,
        )
    }

    @Test
    fun `collision-prone course ids still receive distinct request codes`() {
        val collisionWeek = week.copy(
            days = mapOf(
                1 to listOf(
                    XqeCourse(
                        id = "1-9-100583-5-18",
                        weekday = 1,
                        name = "碰撞课程甲",
                        teacher = "张老师",
                        room = "A101",
                        sectionsText = "5-6",
                        startSection = 5,
                        endSection = 6,
                        startTime = "08:00",
                        endTime = "09:35",
                        weeksText = "1-16",
                        teachingClass = "甲班",
                        courseCode = "C-A",
                    ),
                    XqeCourse(
                        id = "1-6-100881-10-20",
                        weekday = 1,
                        name = "碰撞课程乙",
                        teacher = "李老师",
                        room = "B202",
                        sectionsText = "10-11",
                        startSection = 10,
                        endSection = 11,
                        startTime = "08:01",
                        endTime = "09:36",
                        weeksText = "1-16",
                        teachingClass = "乙班",
                        courseCode = "C-B",
                    ),
                ),
            ),
        )
        val now = ZonedDateTime.of(monday, LocalTime.of(6, 0), zone)
        val plans = ReminderPlanner.planClassReminders(collisionWeek, periods, listOf(5), now)
        assertEquals(2, plans.size)
        assertEquals(2, plans.map { it.requestCode }.distinct().size)
    }

    @Test
    fun `large multi-slot timetable is never silently truncated below all requested reminders`() {
        val courses = (1..17).map { index ->
            XqeCourse(
                id = "bulk-$index",
                weekday = 2,
                name = "课程$index",
                teacher = "老师",
                room = "A${100 + index}",
                sectionsText = "5-6",
                startSection = 5,
                endSection = 6,
                startTime = "23:00",
                endTime = "23:45",
                weeksText = "1-16",
                teachingClass = "测试班",
                courseCode = "BULK-$index",
            )
        }
        val bulkWeek = week.copy(days = mapOf(2 to courses))
        val now = ZonedDateTime.of(monday, LocalTime.of(0, 0), zone)
        val plans = ReminderPlanner.planClassReminders(
            week = bulkWeek,
            periods = periods,
            leadMinutes = listOf(1, 5, 10, 15, 30, 60, 90, 120),
            now = now,
        )
        assertEquals(136, plans.size)
        assertEquals(136, plans.map { it.requestCode }.distinct().size)
    }
}
