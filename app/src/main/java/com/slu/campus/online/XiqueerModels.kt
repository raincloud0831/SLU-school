package com.slu.campus.online

import org.json.JSONArray
import org.json.JSONObject
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

data class XqeSchool(
    val code: String,
    val name: String,
    val pinyin: String = "",
    val serviceUrl: String = "",
)

data class XqeSession(
    val schoolCode: String,
    val schoolName: String,
    val account: String,
    val userId: String,
    val userType: String,
    val uuid: String,
    val token: String,
    val name: String,
    val cacheMd5: String = "",
    val serviceUrl: String = "",
    val className: String = "",
)

private val TERM_YEAR_REGEX = Regex("""(\d{4})\D+(\d{4})""")
private val CLOCK_PREFIX_REGEX = Regex("""^\s*(\d{1,2})\s*:\s*(\d{1,2})""")
private val DIGITS_REGEX = Regex("""\d+""")
private val COMPACT_SECTIONS_REGEX = Regex("""^\d{4,}$""")
private val DATE_SEPARATED_REGEX = Regex("""(\d{4})[-/.](\d{1,2})[-/.](\d{1,2})""")
private val DATE_COMPACT_REGEX = Regex("""^(\d{4})(\d{2})(\d{2})""")
private val HH_MM_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
private val WEEKDAY_LABELS = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")

data class XqeTerm(
    val code: String,
    val name: String,
    val isCurrent: Boolean = false,
) {
    val shortLabel: String
        get() {
            val yearMatch = TERM_YEAR_REGEX.find(name)
            val years = yearMatch?.let { "${it.groupValues[1].takeLast(2)}-${it.groupValues[2].takeLast(2)}" }
            val termPart = when {
                name.contains("第一学期") -> "第一学期"
                name.contains("第二学期") -> "第二学期"
                name.contains("第三学期") -> "第三学期"
                else -> name
            }
            return if (years != null) "$years $termPart" else name.ifBlank { code }
        }
}

data class XqePeriodTime(
    val section: Int,
    val start: String,
    val end: String,
) {
    val rangeLabel: String get() = "$start–$end"
}

data class XqeCourse(
    val id: String,
    val weekday: Int,
    val name: String,
    val teacher: String,
    val room: String,
    val sectionsText: String,
    val startSection: Int,
    val endSection: Int,
    val startTime: String,
    val endTime: String,
    val weeksText: String,
    val teachingClass: String,
    val courseCode: String,
    val teacherCode: String = "",
    val studentCount: String = "",
) {
    val timeRange: String get() = if (startTime.isNotBlank() && endTime.isNotBlank()) "$startTime–$endTime" else "时间以学校作息为准"
    val sectionLabel: String get() = if (sectionsText.isBlank()) "—" else "${sectionsText}节"
}

data class XqeWeek(
    val termCode: String,
    val week: Int,
    val firstMonday: LocalDate?,
    val maxWeek: Int,
    val days: Map<Int, List<XqeCourse>>,
) {
    fun coursesFor(day: Int): List<XqeCourse> = days[day].orEmpty()
    val allCourses: List<XqeCourse> get() = days.toSortedMap().values.flatten()
}

fun parseXqeSchools(body: String): List<XqeSchool> {
    val array = runCatching { JSONArray(body) }.getOrNull() ?: return emptyList()
    return array.objects().mapNotNull { item ->
        val code = item.stringOrNull("xxdm") ?: return@mapNotNull null
        val name = item.stringOrNull("xxmc") ?: return@mapNotNull null
        XqeSchool(
            code = code,
            name = name,
            pinyin = item.stringOrNull("pinyin").orEmpty(),
            serviceUrl = item.stringOrNull("serviceUrl").orEmpty(),
        )
    }
}

fun parseXqeTerms(json: JSONObject): List<XqeTerm> {
    val array = json.optJSONArray("xnxq")
        ?: json.optJSONObject("data")?.optJSONArray("xnxq")
        ?: return emptyList()
    return array.objects().mapNotNull { item ->
        val code = item.stringOrNull("dm") ?: item.stringOrNull("id") ?: return@mapNotNull null
        val name = item.stringOrNull("mc") ?: item.stringOrNull("name") ?: code
        XqeTerm(
            code = code,
            name = name,
            // The gateway has returned dqxq as string ("1"), number (1) and boolean (true).
            isCurrent = item.boolOrNull("dqxq") ?: item.boolOrNull("isCurrent") ?: false,
        )
    }
}

private val defaultPeriodStarts = listOf(
    "08:00", "08:50", "09:50", "10:40", "11:30", "14:00",
    "14:50", "15:50", "16:40", "19:00", "19:50", "20:40",
)

val DEFAULT_XQE_PERIODS: Map<Int, XqePeriodTime> = defaultPeriodStarts.mapIndexed { index, start ->
    val begin = LocalTime.parse(start, HH_MM_FORMATTER)
    val end = begin.plusMinutes(45)
    (index + 1) to XqePeriodTime(
        section = index + 1,
        start = start,
        end = end.format(HH_MM_FORMATTER),
    )
}.toMap()

private fun normalizeClock(raw: String): String? {
    val match = CLOCK_PREFIX_REGEX.find(raw) ?: return null
    val hour = match.groupValues[1].toIntOrNull() ?: return null
    val minute = match.groupValues[2].toIntOrNull() ?: return null
    if (hour !in 0..23 || minute !in 0..59) return null
    return "%02d:%02d".format(Locale.US, hour, minute)
}

/** Parses the `sksj` JSON embedded in the jwsj/sksj responses. */
fun parseXqePeriods(raw: Any?): Map<Int, XqePeriodTime> {
    val text = when (raw) {
        is String -> raw.trim()
        is JSONArray -> raw.toString()
        else -> return emptyMap()
    }
    if (text.isBlank()) return emptyMap()
    val array = runCatching { JSONArray(text) }.getOrNull() ?: return emptyMap()
    val result = sortedMapOf<Int, XqePeriodTime>()
    array.objects().forEach { item ->
        val jieci = item.stringOrNull("jieci") ?: return@forEach
        val section = DIGITS_REGEX.find(jieci)?.value?.toIntOrNull() ?: return@forEach
        val start = normalizeClock(item.stringOrNull("time") ?: return@forEach) ?: return@forEach
        val duration = item.intOrNull("shichang") ?: 0
        if (duration <= 0) return@forEach
        val startTime = LocalTime.parse(start, HH_MM_FORMATTER)
        val end = startTime.plusMinutes(duration.toLong()).format(HH_MM_FORMATTER)
        result[section] = XqePeriodTime(section = section, start = start, end = end)
    }
    return result
}

fun parseFirstDate(raw: String?): LocalDate? {
    val text = raw?.trim().orEmpty()
    if (text.isEmpty()) return null
    val match = DATE_SEPARATED_REGEX.find(text)
    if (match != null) {
        val parsed = runCatching {
            LocalDate.of(
                match.groupValues[1].toInt(),
                match.groupValues[2].toInt(),
                match.groupValues[3].toInt(),
            )
        }.getOrNull()
        if (parsed != null) return parsed
    }
    val compact = DATE_COMPACT_REGEX.find(text)
    if (compact != null) {
        return runCatching {
            LocalDate.of(
                compact.groupValues[1].toInt(),
                compact.groupValues[2].toInt(),
                compact.groupValues[3].toInt(),
            )
        }.getOrNull()
    }
    return null
}

private fun extractNumbers(text: String): List<Int> =
    DIGITS_REGEX.findAll(text).mapNotNull { it.value.toIntOrNull() }.toList()

/**
 * Extracts the starting and ending period from strings such as `3-4节`,
 * `[03-04节]`, `第3,4节` or Qingguo's compact `0304` section code.
 */
fun parseSections(sectionsText: String?, sectionCode: String?): Pair<Int, Int>? {
    for (candidate in listOf(sectionsText, sectionCode)) {
        val text = candidate?.trim().orEmpty()
        if (text.isEmpty()) continue
        if (text.matches(COMPACT_SECTIONS_REGEX) && text.length % 2 == 0) {
            val pairs = text.chunked(2).mapNotNull { it.toIntOrNull() }
            if (pairs.isNotEmpty()) return pairs.min() to pairs.max()
        }
        val numbers = extractNumbers(text)
        if (numbers.isNotEmpty()) {
            return numbers.min() to numbers.max()
        }
    }
    return null
}

private fun resolvePeriod(periods: Map<Int, XqePeriodTime>, section: Int): XqePeriodTime =
    periods[section] ?: DEFAULT_XQE_PERIODS[section] ?: XqePeriodTime(section, "", "")

private fun parseXqeCourse(
    item: JSONObject,
    weekday: Int,
    index: Int,
    periods: Map<Int, XqePeriodTime>,
): XqeCourse {
    val name = item.stringOrNull("kcmc") ?: item.stringOrNull("title") ?: "未命名课程"
    val teacher = item.stringOrNull("rkjs") ?: item.stringOrNull("jsxm").orEmpty()
    val room = item.stringOrNull("skdd") ?: item.stringOrNull("jsmc") ?: item.stringOrNull("cdmc").orEmpty()
    val rawSections = item.stringOrNull("jcxx") ?: item.stringOrNull("jc").orEmpty()
    val sectionCode = item.stringOrNull("jcdm").orEmpty()
    val sectionText = rawSections
        .replace("[", "")
        .replace("]", "")
        .replace("节", "")
        .trim()
        .ifBlank {
            parseSections(null, sectionCode)?.let { (start, end) ->
                if (start == end) start.toString() else "$start-$end"
            }.orEmpty()
        }
    val parsedSections = parseSections(sectionText, sectionCode) ?: (1 to 1)
    val startPeriod = resolvePeriod(periods, parsedSections.first)
    val endPeriod = resolvePeriod(periods, parsedSections.second)
    val weeks = item.stringOrNull("skzs") ?: item.stringOrNull("zc").orEmpty()
    val parityRaw = item.stringOrNull("dsz").orEmpty()
    val parity = when (parityRaw) {
        "单", "1" -> "单周"
        "双", "2" -> "双周"
        else -> ""
    }
    val weeksText = listOf(weeks, parity).filter { it.isNotBlank() }.distinct().joinToString(" · ")
    val teachingClass = item.stringOrNull("skbjmc") ?: item.stringOrNull("skbj").orEmpty()
    val courseCode = item.stringOrNull("kcdm").orEmpty()
    val teacherCode = item.stringOrNull("jsdm").orEmpty()
    val studentCount = item.stringOrNull("rs").orEmpty()
    return XqeCourse(
        id = "$weekday-$index-$courseCode-${startPeriod.section}-${item.stringOrNull("skbj").orEmpty()}",
        weekday = weekday,
        name = name,
        teacher = teacher,
        room = room,
        sectionsText = sectionText,
        startSection = parsedSections.first,
        endSection = parsedSections.second,
        startTime = startPeriod.start,
        endTime = endPeriod.end,
        weeksText = weeksText,
        teachingClass = teachingClass,
        courseCode = courseCode,
        teacherCode = teacherCode,
        studentCount = studentCount,
    )
}

/** Parses the `getKb` response: top-level `qssj`/`maxzc` and day buckets `week1`..`week7`. */
fun parseXqeWeek(
    json: JSONObject,
    termCode: String,
    week: Int,
    periods: Map<Int, XqePeriodTime> = emptyMap(),
): XqeWeek {
    // The gateway returns qssj as the Monday of the REQUESTED week (verified on device:
    // week=1 -> 2026-08-31, week=16 -> 2026-12-14), not always the semester's first Monday.
    // Normalize back to the semester's first Monday so current-week calculation and the grid
    // dates stay correct for every requested week.
    val firstMonday = parseFirstDate(json.stringOrNull("qssj"))
        ?.minusWeeks((week - 1).coerceAtLeast(0).toLong())
    val maxWeek = json.intOrNull("maxzc")?.takeIf { it > 0 } ?: 20
    val days = sortedMapOf<Int, List<XqeCourse>>()
    for (day in 1..7) {
        val bucket = json.optJSONArray("week$day") ?: JSONArray()
        val courses = bucket.objects().mapIndexed { index, item ->
            parseXqeCourse(item, day, index, periods)
        }.sortedWith(compareBy({ it.startSection }, { it.name }))
        days[day] = courses
    }
    return XqeWeek(
        termCode = termCode,
        week = week,
        firstMonday = firstMonday,
        maxWeek = maxWeek,
        days = days,
    )
}

/**
 * Unclamped 1-based teaching week relative to [firstMonday] (<= 0 before semester starts,
 * > maxWeek after semester ends). Returns null when [firstMonday] is unknown.
 */
fun rawWeekOfTerm(firstMonday: LocalDate?, today: LocalDate): Int? {
    if (firstMonday == null) return null
    val days = java.time.temporal.ChronoUnit.DAYS.between(firstMonday, today)
    return Math.floorDiv(days, 7L).toInt() + 1
}

fun weekOfTerm(firstMonday: LocalDate?, today: LocalDate, maxWeek: Int): Int {
    if (firstMonday == null || maxWeek <= 0) return 1
    val raw = rawWeekOfTerm(firstMonday, today) ?: return 1
    return raw.coerceIn(1, maxWeek)
}

fun dateForXqeWeekday(
    firstMonday: LocalDate?,
    week: Int,
    weekday: Int,
): LocalDate? = firstMonday?.plusWeeks((week - 1).toLong())?.plusDays((weekday - 1).toLong())

fun formatXqeDate(date: LocalDate): String = "${date.monthValue}月${date.dayOfMonth}日"

fun weekdayLabel(dayOfWeek: Int): String =
    WEEKDAY_LABELS[(dayOfWeek - 1).coerceIn(0, 6)]
