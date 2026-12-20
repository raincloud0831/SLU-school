package com.slu.campus

import com.slu.campus.domain.buildTomorrowPreview
import com.slu.campus.online.XqeCourse
import com.slu.campus.online.XqeWeek
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class TimetablePreviewTest {

    private val firstMonday = LocalDate.of(2026, 8, 31)
    private val thursday = LocalDate.of(2026, 12, 17)
    private val sunday = LocalDate.of(2026, 12, 20)

    private fun course(
        name: String,
        weekday: Int,
        startSection: Int,
        startTime: String,
        endTime: String,
        room: String = "博学楼 B203",
    ) = XqeCourse(
        id = "$weekday-$name",
        weekday = weekday,
        name = name,
        teacher = "教师",
        room = room,
        sectionsText = "$startSection-${startSection + 1}",
        startSection = startSection,
        endSection = startSection + 1,
        startTime = startTime,
        endTime = endTime,
        weeksText = "1-16周",
        teachingClass = "",
        courseCode = "C-$name",
    )

    private fun week(week: Int, termCode: String = "T1", days: Map<Int, List<XqeCourse>>) =
        XqeWeek(
            termCode = termCode,
            week = week,
            firstMonday = firstMonday,
            maxWeek = 18,
            days = days,
        )

    private fun preview(
        today: LocalDate,
        now: LocalTime,
        week: XqeWeek?,
        currentWeek: Int = 16,
        maxWeek: Int = 18,
        cache: XqeWeek? = null,
        isBound: Boolean = true,
        loaded: Boolean = true,
    ) = buildTomorrowPreview(
        today = today,
        now = now,
        isBound = isBound,
        currentWeek = currentWeek,
        maxWeek = maxWeek,
        currentTermCode = "T1",
        currentWeekLoaded = loaded,
        currentWeekData = week,
        nextWeekCache = cache,
    )

    @Test
    fun `today still has classes so no tomorrow preview`() {
        val current = week(
            16,
            days = mapOf(4 to listOf(course("高等数学", 4, 3, "10:40", "11:30"))),
        )
        assertNull(preview(thursday, LocalTime.of(10, 0), current))
        // Still in progress, even after the start time.
        assertNull(preview(thursday, LocalTime.of(11, 0), current))
    }

    @Test
    fun `all classes ended shows tomorrow earliest course sorted by section and time`() {
        val current = week(
            16,
            days = mapOf(
                4 to listOf(course("大学英语", 4, 1, "08:00", "08:45")),
                5 to listOf(
                    course("操作系统", 5, 3, "10:40", "11:30", room = "信息楼 A210"),
                    course("高等数学 A2", 5, 1, "08:00", "08:45"),
                ),
            ),
        )
        val result = preview(thursday, LocalTime.of(9, 0), current)
        assertNotNull(result)
        assertEquals(thursday.plusDays(1), result!!.date)
        assertEquals(5, result.weekday)
        assertEquals(16, result.targetWeek)
        assertEquals(listOf("高等数学 A2", "操作系统"), result.courses.map { it.name })
        assertEquals("高等数学 A2", result.earliestCourse?.name)
        assertEquals("08:00", result.earliestCourse?.startTime)
        assertFalse(result.isNextWeekNotLoaded)
    }

    @Test
    fun `empty day only previews after noon`() {
        val current = week(
            16,
            days = mapOf(5 to listOf(course("高等数学 A2", 5, 1, "08:00", "08:45"))),
        )
        assertNull(preview(thursday, LocalTime.of(11, 59), current))
        val result = preview(thursday, LocalTime.of(12, 0), current)
        assertNotNull(result)
        assertEquals("高等数学 A2", result?.earliestCourse?.name)
    }

    @Test
    fun `sunday reads cached next week and marks missing cache`() {
        val current = week(16, days = emptyMap())
        val next = week(
            17,
            days = mapOf(1 to listOf(course("计算机网络", 1, 1, "08:00", "08:45"))),
        )
        val loaded = preview(sunday, LocalTime.of(18, 0), current, cache = next)
        assertNotNull(loaded)
        assertEquals(sunday.plusDays(1), loaded!!.date)
        assertEquals(1, loaded.weekday)
        assertEquals(17, loaded.targetWeek)
        assertEquals(listOf("计算机网络"), loaded.courses.map { it.name })
        assertFalse(loaded.isNextWeekNotLoaded)

        val missing = preview(sunday, LocalTime.of(18, 0), current, cache = null)
        assertNotNull(missing)
        assertTrue(missing!!.isNextWeekNotLoaded)
        assertNull(missing.earliestCourse)
        assertTrue(missing.courses.isEmpty())
        assertEquals(17, missing.targetWeek)
    }

    @Test
    fun `last week never crosses maxWeek boundary`() {
        val current = week(18, days = emptyMap())
        val next = week(
            19,
            days = mapOf(1 to listOf(course("不存在的课", 1, 1, "08:00", "08:45"))),
        )
        assertNull(
            preview(
                today = sunday,
                now = LocalTime.of(18, 0),
                week = current,
                currentWeek = 18,
                maxWeek = 18,
                cache = next,
            ),
        )
    }

    @Test
    fun `unbound or unloaded week never previews`() {
        val current = week(16, days = emptyMap())
        assertNull(preview(thursday, LocalTime.of(18, 0), current, loaded = false))
        assertNull(preview(thursday, LocalTime.of(18, 0), null))
        assertNull(preview(thursday, LocalTime.of(18, 0), current, isBound = false))
    }
}
