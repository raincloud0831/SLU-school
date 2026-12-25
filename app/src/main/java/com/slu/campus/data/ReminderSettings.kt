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
enum class ClassReminderMode(val label: String) {
    SINGLE("单次提醒"),
    MULTIPLE("多次提醒"),
}

data class ReminderSettings(
    val classReminderEnabled: Boolean = false,
    val classLeadMinutes: Int = 10,
    /** Single = one custom lead time; multiple = every offset in [classReminderOffsetsMinutes]. */
    val classReminderMode: ClassReminderMode = ClassReminderMode.SINGLE,
    val classReminderOffsetsMinutes: List<Int> = emptyList(),
    val deviceReminderEnabled: Boolean = true,
    val lowBalanceReminderEnabled: Boolean = false,
    val lowBalanceThresholdYuan: Int = 20,
    val libraryReminderEnabled: Boolean = true,
    val libraryLeadDays: Int = 3,
    /** Foreground keep-alive service for reliable local reminders after swiping the task away. */
    val backgroundKeepAliveEnabled: Boolean = true,
) {
    val classLeadOffsetsMinutes: List<Int>
        get() = when (classReminderMode) {
            ClassReminderMode.SINGLE -> listOf(classLeadMinutes)
            ClassReminderMode.MULTIPLE -> classReminderOffsetsMinutes.ifEmpty { listOf(classLeadMinutes) }
        }
}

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
    val CLASS_SINGLE_PRESETS = listOf(5, 10, 15, 30, 60, 120)
    val CLASS_MULTI_PRESETS = listOf(1, 5, 10, 15, 30, 60, 90, 120)
    val LOW_BALANCE_THRESHOLDS = listOf(10, 20, 50)
    val LIBRARY_LEAD_OPTIONS = listOf(1, 3, 5)
    const val MIN_CLASS_LEAD_MINUTES = 1
    const val MAX_CLASS_LEAD_MINUTES = 1440
    const val MAX_CLASS_REMINDER_SLOTS = 8

    fun isValidClassLead(minutes: Int): Boolean = minutes in MIN_CLASS_LEAD_MINUTES..MAX_CLASS_LEAD_MINUTES

    fun normalizeClassLeadOffsets(raw: Iterable<Int>, fallback: Int? = null): List<Int> {
        val cleaned = raw.asSequence()
            .filter(::isValidClassLead)
            .distinct()
            .sorted()
            .take(MAX_CLASS_REMINDER_SLOTS)
            .toList()
        if (cleaned.isNotEmpty()) return cleaned
        return fallback?.takeIf(::isValidClassLead)?.let(::listOf).orEmpty()
    }

    private val clockPattern = Regex("""\d{1,2}:\d{2}""")
    private val clockFormatter = DateTimeFormatter.ofPattern("H:mm")
    private const val DAY_MS = 24L * 60 * 60 * 1000

    fun normalize(settings: ReminderSettings): ReminderSettings {
        val single = settings.classLeadMinutes.takeIf(::isValidClassLead) ?: 10
        val multiple = normalizeClassLeadOffsets(settings.classReminderOffsetsMinutes, fallback = single)
        val mode = settings.classReminderMode
        return settings.copy(
            classLeadMinutes = if (mode == ClassReminderMode.SINGLE) single else multiple.first(),
            classReminderMode = mode,
            classReminderOffsetsMinutes = if (mode == ClassReminderMode.MULTIPLE) multiple else emptyList(),
            lowBalanceThresholdYuan = settings.lowBalanceThresholdYuan.takeIf { it in LOW_BALANCE_THRESHOLDS } ?: 20,
            libraryLeadDays = settings.libraryLeadDays.takeIf { it in LIBRARY_LEAD_OPTIONS } ?: 3,
        )
    }

    fun formatClassLead(minutes: Int): String {
        val safe = minutes.coerceIn(MIN_CLASS_LEAD_MINUTES, MAX_CLASS_LEAD_MINUTES)
        val hours = safe / 60
        val rest = safe % 60
        return when {
            hours <= 0 -> "$rest 分钟"
            rest == 0 -> "$hours 小时"
            else -> "$hours 小时 $rest 分钟"
        }
    }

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

    /** Compatibility overload for callers that still use one fixed lead time. */
    fun planClassReminders(
        week: XqeWeek?,
        periods: Map<Int, XqePeriodTime>,
        leadMinutes: Int,
        now: ZonedDateTime,
        nextWeek: XqeWeek? = null,
    ): List<ClassReminderPlan> = planClassReminders(week, periods, listOf(leadMinutes), now, nextWeek)

    /**
     * Plans every configured offset for each upcoming course in the loaded current week.
     * [nextWeek] (when its cached timetable is available) lets cross-midnight offsets up to
     * 24 hours reach Monday classes from a Sunday sync. Request codes are collision-probed so
     * every planned reminder owns a unique PendingIntent and none is silently overwritten.
     */
    fun planClassReminders(
        week: XqeWeek?,
        periods: Map<Int, XqePeriodTime>,
        leadMinutes: List<Int>,
        now: ZonedDateTime,
        nextWeek: XqeWeek? = null,
    ): List<ClassReminderPlan> {
        if (week == null) return emptyList()
        val leads = normalizeClassLeadOffsets(leadMinutes)
        if (leads.isEmpty()) return emptyList()
        val nowMs = now.toInstant().toEpochMilli()
        val out = mutableListOf<ClassReminderPlan>()
        val usedCodes = mutableSetOf<Int>()
        val weeks = listOfNotNull(week, nextWeek).distinctBy { it.termCode to it.week }
        weeks.forEach { sourceWeek ->
            sourceWeek.days.toSortedMap().forEach { (weekday, courses) ->
                val date = dateForXqeWeekday(sourceWeek.firstMonday, sourceWeek.week, weekday) ?: return@forEach
                courses.forEach { course ->
                    val startText = courseStart(course, periods) ?: return@forEach
                    val start = runCatching { LocalTime.parse(startText) }.getOrNull() ?: return@forEach
                    val startAtMs = date.atTime(start).atZone(now.zone).toInstant().toEpochMilli()
                    if (startAtMs <= nowMs) return@forEach
                    leads.forEach { lead ->
                        val triggerAtMs = startAtMs - lead * 60_000L
                        if (triggerAtMs <= nowMs || triggerAtMs > nowMs + 7 * DAY_MS) return@forEach
                        var code = preferredRequestCode(date, course, lead)
                        while (!usedCodes.add(code)) {
                            code = (code + 1) and 0x7fffffff
                        }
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
            }
        }
        return out.sortedWith(compareBy<ClassReminderPlan> { it.triggerAtMs }.thenBy { it.requestCode })
    }

    private fun stableTextHash(text: String): Long {
        var hash = 1_125_899_906_842_597L
        for (char in text) hash = 31L * hash + char.code
        return hash
    }

    private fun preferredRequestCode(date: LocalDate, course: XqeCourse, lead: Int): Int {
        var hash = stableTextHash("${course.id}|${course.name}|${course.room}|${course.startSection}")
        hash = hash * 31L + date.toEpochDay()
        hash = hash * 31L + lead
        return ((hash xor (hash ushr 32)) and 0x7fffffffL).toInt()
    }

}
