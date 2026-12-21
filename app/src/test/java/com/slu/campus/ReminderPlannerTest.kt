package com.slu.campus

import com.slu.campus.data.ReminderPlanner
import com.slu.campus.data.ReminderSettings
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
        assertEquals(10, normalized.classLeadMinutes)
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
    }
}
