package com.slu.campus.data

import com.slu.campus.online.XqeCourse
import com.slu.campus.online.XqePeriodTime
import com.slu.campus.online.XqeWeek
import com.slu.campus.online.dateForXqeWeekday
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/** Local reminder preferences. Stored in plain SharedPreferences (no credentials involved). */
data class ReminderSettings(
    val classReminderEnabled: Boolean = false,
    val classLeadMinutes: Int = 10,
    val deviceReminderEnabled: Boolean = true,
    val lowBalanceReminderEnabled: Boolean = false,
    val lowBalanceThresholdYuan: Int = 20,
    val libraryReminderEnabled: Boolean = true,
    val libraryLeadDays: Int = 3,
)

data class ClassReminderPlan(
    val requestCode: Int,
    val triggerAtMs: Long,
    val courseName: String,
    val room: String,
    val startTime: String,
    val endTime: String,
    val leadMinutes: Int,
    val dateLabel: String,
)

/** Pure timetable reminder formatting logic, unit-testable on the JVM. */
object ReminderPlanner {
    val CLASS_LEAD_OPTIONS = listOf(10, 15, 30)
    val LOW_BALANCE_THRESHOLDS = listOf(10, 20, 50)
    val LIBRARY_LEAD_OPTIONS = listOf(1, 3, 5)

    private val clockPattern = Regex("""\d{1,2}:\d{2}""")
    private val clockFormatter = DateTimeFormatter.ofPattern("H:mm")
    private const val DAY_MS = 24L * 60 * 60 * 1000

    fun normalize(settings: ReminderSettings): ReminderSettings = settings.copy(
        classLeadMinutes = settings.classLeadMinutes.takeIf { it in CLASS_LEAD_OPTIONS } ?: 10,
        lowBalanceThresholdYuan = settings.lowBalanceThresholdYuan.takeIf { it in LOW_BALANCE_THRESHOLDS } ?: 20,
        libraryLeadDays = settings.libraryLeadDays.takeIf { it in LIBRARY_LEAD_OPTIONS } ?: 3,
    )

    fun courseStart(course: XqeCourse, periods: Map<Int, XqePeriodTime>): String? =
        normalizedClock(course.startTime)
            ?: normalizedClock(periods[course.startSection]?.start)
            ?: normalizedClock(periods[course.endSection]?.start)

    fun courseEnd(course: XqeCourse, periods: Map<Int, XqePeriodTime>): String =
        normalizedClock(course.endTime)
            ?: normalizedClock(periods[course.endSection]?.end)
            ?: normalizedClock(periods[course.startSection]?.end)
            ?: ""

    private fun normalizedClock(raw: String?): String? {
        val text = raw?.trim().orEmpty()
        if (!clockPattern.matches(text)) return null
        val time = runCatching { LocalTime.parse(text, clockFormatter) }.getOrNull() ?: return null
        return time.format(DateTimeFormatter.ofPattern("HH:mm"))
    }

    /**
     * One-shot alarms for courses of the currently loaded week only (never invents a next week).
     * Already-started / far-future classes are skipped; a course reminder fires leadMinutes before its start.
     */
    fun planClassReminders(
        week: XqeWeek?,
        periods: Map<Int, XqePeriodTime>,
        leadMinutes: Int,
        now: ZonedDateTime,
    ): List<ClassReminderPlan> {
        if (week == null) return emptyList()
        val lead = leadMinutes.coerceIn(1, 120)
        val nowMs = now.toInstant().toEpochMilli()
        val out = mutableListOf<ClassReminderPlan>()
        week.days.toSortedMap().forEach { (weekday, courses) ->
            val date = dateForXqeWeekday(week.firstMonday, week.week, weekday) ?: return@forEach
            courses.forEach { course ->
                val startText = courseStart(course, periods) ?: return@forEach
                val start = runCatching { LocalTime.parse(startText) }.getOrNull() ?: return@forEach
                val startAtMs = date.atTime(start).atZone(now.zone).toInstant().toEpochMilli()
                if (startAtMs <= nowMs) return@forEach
                val triggerAtMs = startAtMs - lead * 60_000L
                if (triggerAtMs <= nowMs || triggerAtMs > nowMs + 7 * DAY_MS) return@forEach
                val code = ((date.toEpochDay() * 397L + course.id.hashCode().toLong() + course.startSection * 31L) and 0x7fffffff).toInt()
                out += ClassReminderPlan(
                    requestCode = code,
                    triggerAtMs = triggerAtMs,
                    courseName = course.name,
                    room = course.room,
                    startTime = startText,
                    endTime = courseEnd(course, periods),
                    leadMinutes = lead,
                    dateLabel = "${date.monthValue}月${date.dayOfMonth}日",
                )
            }
        }
        return out.sortedBy { it.triggerAtMs }.take(64)
    }

}
