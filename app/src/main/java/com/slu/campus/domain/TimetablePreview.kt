package com.slu.campus.domain

import com.slu.campus.online.XqeCourse
import com.slu.campus.online.XqeWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

data class TomorrowPreview(
    val date: LocalDate,
    val weekday: Int,
    val targetWeek: Int,
    val courses: List<XqeCourse>,
    val earliestCourse: XqeCourse?,
    val isNextWeekNotLoaded: Boolean,
)

private val PREVIEW_CLOCK_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("H:mm")

/**
 * Pure timetable preview used by the home hero and the "今日课表" section.
 *
 * Rules:
 * - only when bound and the current week is actually loaded;
 * - today has no courses and it is already noon, or every course today has ended;
 * - weekdays read the same loaded week; Sunday reads a cached next week
 *   (or reports [TomorrowPreview.isNextWeekNotLoaded] without inventing data);
 * - the last week of a term never crosses the maxWeek boundary.
 */
fun buildTomorrowPreview(
    today: LocalDate,
    now: LocalTime,
    isBound: Boolean,
    currentWeek: Int,
    maxWeek: Int,
    currentTermCode: String?,
    currentWeekLoaded: Boolean,
    currentWeekData: XqeWeek?,
    nextWeekCache: XqeWeek? = null,
): TomorrowPreview? {
    if (!isBound || !currentWeekLoaded || currentWeekData == null) return null
    if (currentWeek <= 0 || currentWeekData.week != currentWeek) return null

    val todayWeekday = today.dayOfWeek.value
    val todayCourses = currentWeekData.coursesFor(todayWeekday)
    val showPreview = if (todayCourses.isEmpty()) {
        !now.isBefore(LocalTime.NOON)
    } else {
        todayCourses.all { courseHasEnded(it, now) }
    }
    if (!showPreview) return null

    val tomorrow = today.plusDays(1)
    val tomorrowWeekday = tomorrow.dayOfWeek.value
    val isSunday = todayWeekday == 7
    val targetWeek = if (isSunday) currentWeek + 1 else currentWeek
    if (isSunday && targetWeek > maxWeek.coerceAtLeast(currentWeek)) return null

    val rawCourses: List<XqeCourse>
    val notLoaded: Boolean
    if (isSunday) {
        val cache = nextWeekCache?.takeIf { week ->
            week.week == targetWeek &&
                (currentTermCode == null || week.termCode == currentTermCode)
        }
        if (cache == null) {
            rawCourses = emptyList()
            notLoaded = true
        } else {
            rawCourses = cache.coursesFor(1)
            notLoaded = false
        }
    } else {
        rawCourses = currentWeekData.coursesFor(tomorrowWeekday)
        notLoaded = false
    }

    val ordered = rawCourses.sortedWith(
        compareBy<XqeCourse>({ it.startSection }, { it.startTime }, { it.name }),
    )
    if (!notLoaded && ordered.isEmpty()) return null

    return TomorrowPreview(
        date = tomorrow,
        weekday = tomorrowWeekday,
        targetWeek = targetWeek,
        courses = ordered,
        earliestCourse = ordered.firstOrNull(),
        isNextWeekNotLoaded = notLoaded,
    )
}

private fun courseHasEnded(course: XqeCourse, now: LocalTime): Boolean {
    val end = runCatching { LocalTime.parse(course.endTime.trim(), PREVIEW_CLOCK_FORMATTER) }.getOrNull()
        ?: return false
    return !now.isBefore(end)
}
