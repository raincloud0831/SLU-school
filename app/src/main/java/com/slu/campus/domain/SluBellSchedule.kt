package com.slu.campus.domain

import com.slu.campus.online.DEFAULT_XQE_PERIODS
import com.slu.campus.online.XqeCourse
import com.slu.campus.online.XqePeriodTime
import com.slu.campus.online.XqeWeek
import java.time.LocalTime
import java.time.format.DateTimeFormatter

enum class BuildingScheduleGroup(
    val label: String,
    val shortLabel: String,
) {
    BUILDING_A("A楼", "A楼"),
    BUILDING_DEHK("DEHK楼", "DEHK楼"),
    BUILDING_BCFGQ("BCFGQ楼", "BCFGQ楼"),
    BUILDING_KANGYANG_LAB("康养1/2号楼·实验实训楼", "康养/实训楼"),
}

data class CourseTimeOverride(
    val startTime: String,
    val endTime: String,
)

data class ResolvedCourseSchedule(
    val course: XqeCourse,
    val buildingGroup: BuildingScheduleGroup?,
    val isCustomRoom: Boolean,
    val needsRoomInput: Boolean,
    val isCustomTime: Boolean = false,
)

/**
 * 安徽三联学院分教学楼作息时间表与地点自动识别。
 *
 * 规则：
 * - A楼 / DEHK楼 / BCFGQ楼 / 康养1号2号楼与实验实训楼 各自遵循对应 1–8 节作息；
 * - 晚上 9–12 节全校统一（18:00–21:15）；
 * - 课程缺少地点且用户未手动填写，或地点无法识别楼栋时，沿用教务默认作息时间。
 */
object SluBellSchedule {

    private val EVENING_PERIODS: Map<Int, XqePeriodTime> = mapOf(
        9 to XqePeriodTime(9, "18:00", "18:45"),
        10 to XqePeriodTime(10, "18:50", "19:35"),
        11 to XqePeriodTime(11, "19:40", "20:25"),
        12 to XqePeriodTime(12, "20:30", "21:15"),
    )

    private val SCHEDULE_A: Map<Int, XqePeriodTime> = mapOf(
        1 to XqePeriodTime(1, "08:15", "09:00"),
        2 to XqePeriodTime(2, "09:05", "09:50"),
        3 to XqePeriodTime(3, "10:05", "10:50"),
        4 to XqePeriodTime(4, "10:55", "11:40"),
        5 to XqePeriodTime(5, "13:35", "14:20"),
        6 to XqePeriodTime(6, "14:25", "15:10"),
        7 to XqePeriodTime(7, "15:20", "16:05"),
        8 to XqePeriodTime(8, "16:10", "16:55"),
    ) + EVENING_PERIODS

    private val SCHEDULE_DEHK: Map<Int, XqePeriodTime> = mapOf(
        1 to XqePeriodTime(1, "08:10", "08:55"),
        2 to XqePeriodTime(2, "09:00", "09:45"),
        3 to XqePeriodTime(3, "10:00", "10:45"),
        4 to XqePeriodTime(4, "10:50", "11:35"),
        5 to XqePeriodTime(5, "13:30", "14:15"),
        6 to XqePeriodTime(6, "14:20", "15:05"),
        7 to XqePeriodTime(7, "15:15", "16:00"),
        8 to XqePeriodTime(8, "16:05", "16:50"),
    ) + EVENING_PERIODS

    private val SCHEDULE_BCFGQ: Map<Int, XqePeriodTime> = mapOf(
        1 to XqePeriodTime(1, "08:15", "09:00"),
        2 to XqePeriodTime(2, "09:05", "09:50"),
        3 to XqePeriodTime(3, "10:05", "10:50"),
        4 to XqePeriodTime(4, "11:00", "11:45"),
        5 to XqePeriodTime(5, "13:40", "14:25"),
        6 to XqePeriodTime(6, "14:30", "15:15"),
        7 to XqePeriodTime(7, "15:25", "16:10"),
        8 to XqePeriodTime(8, "16:15", "17:00"),
    ) + EVENING_PERIODS

    private val SCHEDULE_KANGYANG_LAB: Map<Int, XqePeriodTime> = mapOf(
        1 to XqePeriodTime(1, "08:10", "08:55"),
        2 to XqePeriodTime(2, "09:00", "09:45"),
        3 to XqePeriodTime(3, "10:00", "10:45"),
        4 to XqePeriodTime(4, "10:50", "11:35"),
        5 to XqePeriodTime(5, "13:30", "14:15"),
        6 to XqePeriodTime(6, "14:20", "15:05"),
        7 to XqePeriodTime(7, "15:20", "16:05"),
        8 to XqePeriodTime(8, "16:10", "16:55"),
    ) + EVENING_PERIODS

    private val BUILDING_LETTER_REGEX = Regex("""(?<![A-Za-z])([A-Za-z])(?=\s*(?:楼|座|区|栋|号|教|-|—|\d|$))""")
    private val ROOM_CODE_REGEX = Regex(
        """(?<![A-Za-z0-9])([A-Za-z])\s*(?:教学楼|教|楼|座|区|栋|号楼|号)?\s*[-—_#]?\s*(\d{1,4})(?:\s*(?:室|教室))?(?![A-Za-z0-9])""",
    )
    private val CLOCK_REGEX = Regex("""^(\d{1,2}):(\d{2})$""")

    val QUICK_BUILDING_PRESETS: List<Pair<String, String>> = listOf(
        "A楼" to "A楼",
        "DEHK楼" to "D楼",
        "BCFGQ楼" to "B楼",
        "康养/实验实训楼" to "实验实训楼",
    )

    fun periodsFor(group: BuildingScheduleGroup): Map<Int, XqePeriodTime> = when (group) {
        BuildingScheduleGroup.BUILDING_A -> SCHEDULE_A
        BuildingScheduleGroup.BUILDING_DEHK -> SCHEDULE_DEHK
        BuildingScheduleGroup.BUILDING_BCFGQ -> SCHEDULE_BCFGQ
        BuildingScheduleGroup.BUILDING_KANGYANG_LAB -> SCHEDULE_KANGYANG_LAB
    }

    /**
     * 根据教室/地点文本自动识别所属教学楼群。
     * 支持全角字母及「博学楼 B203」「A楼301」「H204」「康养1号楼201」「实验实训楼305」等格式。
     */
    fun detectBuildingGroup(rawRoom: String): BuildingScheduleGroup? {
        val room = normalizeRoomText(rawRoom)
        if (room.isBlank()) return null
        if (room.contains("康养") || room.contains("实验") || room.contains("实训")) {
            return BuildingScheduleGroup.BUILDING_KANGYANG_LAB
        }
        val matches = BUILDING_LETTER_REGEX.findAll(room).map { it.groupValues[1].uppercase() }.toList()
        for (letter in matches) {
            when (letter) {
                "A" -> return BuildingScheduleGroup.BUILDING_A
                "D", "E", "H", "K" -> return BuildingScheduleGroup.BUILDING_DEHK
                "B", "C", "F", "G", "Q" -> return BuildingScheduleGroup.BUILDING_BCFGQ
            }
        }
        return null
    }

    /**
     * 将楼栋与上课教室统一规范为紧凑形式（如 `A000`、`D02`、`B203`）。
     * 康养/实验实训楼、纯楼栋（无教室号）及操场等特殊场地保持规范化后的原名。
     */
    fun formatRoomDisplay(rawRoom: String): String {
        val normalized = normalizeRoomText(rawRoom).replace(Regex("""\s+"""), " ").trim()
        if (normalized.isBlank()) return ""
        if (normalized.contains("康养") || normalized.contains("实验") || normalized.contains("实训")) {
            return normalized
        }
        val matches = ROOM_CODE_REGEX.findAll(normalized)
            .map { "${it.groupValues[1].uppercase()}${it.groupValues[2]}" }
            .distinct()
            .toList()
        return when (matches.size) {
            0 -> normalized
            1 -> matches.first()
            else -> matches.joinToString("/")
        }
    }

    /** 规范化 24 小时制时钟字符串为 `HH:mm`（兼容全角数字、中文冒号与单数小时如 `8:15`）。 */
    fun normalizeClockTime(raw: String): String? {
        val cleaned = normalizeRoomText(raw)
            .replace('：', ':')
            .replace(" ", "")
        val match = CLOCK_REGEX.matchEntire(cleaned) ?: return null
        val hour = match.groupValues[1].toIntOrNull() ?: return null
        val minute = match.groupValues[2].toIntOrNull() ?: return null
        if (hour !in 0..23 || minute !in 0..59) return null
        return "%02d:%02d".format(hour, minute)
    }

    fun clockToMinutes(clock: String): Int? {
        val normalized = normalizeClockTime(clock) ?: return null
        val parts = normalized.split(':')
        val hour = parts.getOrNull(0)?.toIntOrNull() ?: return null
        val minute = parts.getOrNull(1)?.toIntOrNull() ?: return null
        return hour * 60 + minute
    }

    fun isValidTimeRange(startTime: String, endTime: String): Boolean {
        val startMin = clockToMinutes(startTime) ?: return false
        val endMin = clockToMinutes(endTime) ?: return false
        return endMin > startMin
    }

    fun parseTimeOverride(rawStart: String, rawEnd: String): CourseTimeOverride? {
        val start = normalizeClockTime(rawStart) ?: return null
        val end = normalizeClockTime(rawEnd) ?: return null
        if (!isValidTimeRange(start, end)) return null
        return CourseTimeOverride(startTime = start, endTime = end)
    }

    fun previewBuildingTimeRange(
        course: XqeCourse,
        rawRoom: String,
        fallbackPeriods: Map<Int, XqePeriodTime>,
    ): String {
        val group = detectBuildingGroup(rawRoom)
        val defaultPeriods = fallbackPeriods.ifEmpty { DEFAULT_XQE_PERIODS }
        val table = group?.let(::periodsFor) ?: defaultPeriods
        val start = table[course.startSection]?.start
            ?: defaultPeriods[course.startSection]?.start
            ?: course.startTime
        val end = table[course.endSection]?.end
            ?: defaultPeriods[course.endSection]?.end
            ?: course.endTime
        return when {
            start.isNotBlank() && end.isNotBlank() -> "$start-$end"
            start.isNotBlank() -> start
            else -> ""
        }
    }

    /** 稳定的课程自定义地点/时间键，同一门课在同一星期和节次跨周复用同一手动配置。 */
    fun courseRoomKey(course: XqeCourse): String {
        val identity = course.courseCode.trim().ifBlank { course.name.trim() }
        return "$identity|${course.weekday}|${course.startSection}-${course.endSection}"
    }

    /** 将自定义地点/时间隔离到「学校 + 账号 + 学期」作用域，避免换账号或跨学期串用。 */
    fun scheduleScopeKey(schoolCode: String, userId: String, termCode: String): String =
        listOf(schoolCode.trim(), userId.trim(), termCode.trim()).joinToString("|")

    private val SORT_CLOCK_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("H:mm")

    private fun parseSortClock(raw: String): LocalTime? =
        raw.trim().takeIf { it.isNotBlank() }?.let { runCatching { LocalTime.parse(it, SORT_CLOCK_FMT) }.getOrNull() }

    /**
     * 按合并自定义时间后的实际开始时间排序（稳定保留原节次与列表顺序作为次级排序），
     * 无有效开始时间的课程排在后面。用于首页/小组件选择「下一节」与「明日早课」。
     */
    fun sortByEffectiveStartTime(courses: List<XqeCourse>): List<XqeCourse> {
        if (courses.size <= 1) return courses
        return courses.withIndex()
            .sortedWith(
                compareBy<IndexedValue<XqeCourse>>(
                    { parseSortClock(it.value.startTime) == null },
                    { parseSortClock(it.value.startTime) },
                    { it.value.startSection },
                    { it.index },
                ),
            )
            .map { it.value }
    }

    fun resolveCourse(
        course: XqeCourse,
        customRooms: Map<String, String>,
        fallbackPeriods: Map<Int, XqePeriodTime>,
        customTimes: Map<String, CourseTimeOverride> = emptyMap(),
    ): ResolvedCourseSchedule {
        val key = courseRoomKey(course)
        val customRoom = customRooms[key]?.trim().orEmpty()
        val effectiveRoom = customRoom.ifBlank { course.room.trim() }
        val isCustom = customRoom.isNotBlank()
        val needsInput = effectiveRoom.isBlank()
        val group = detectBuildingGroup(effectiveRoom)
        val displayRoom = formatRoomDisplay(effectiveRoom)

        val validCustomTime = customTimes[key]?.let { parseTimeOverride(it.startTime, it.endTime) }
        val defaultPeriods = fallbackPeriods.ifEmpty { DEFAULT_XQE_PERIODS }
        val table = group?.let(::periodsFor) ?: defaultPeriods

        val resolvedStart = validCustomTime?.startTime
            ?: table[course.startSection]?.start
            ?: defaultPeriods[course.startSection]?.start
            ?: course.startTime
        val resolvedEnd = validCustomTime?.endTime
            ?: table[course.endSection]?.end
            ?: defaultPeriods[course.endSection]?.end
            ?: course.endTime

        return ResolvedCourseSchedule(
            course = course.copy(
                room = displayRoom,
                startTime = resolvedStart,
                endTime = resolvedEnd,
            ),
            buildingGroup = group,
            isCustomRoom = isCustom,
            needsRoomInput = needsInput,
            isCustomTime = validCustomTime != null,
        )
    }

    fun applyToWeek(
        week: XqeWeek,
        customRooms: Map<String, String>,
        fallbackPeriods: Map<Int, XqePeriodTime>,
        customTimes: Map<String, CourseTimeOverride> = emptyMap(),
    ): XqeWeek {
        val updatedDays = week.days.mapValues { (_, courses) ->
            courses.map { course -> resolveCourse(course, customRooms, fallbackPeriods, customTimes).course }
        }
        return week.copy(days = updatedDays)
    }

    /** 课表方块内部使用的紧凑时间文本（如 `8:15-9:50`），去掉前导 0 更省空间。 */
    fun compactTimeRange(course: XqeCourse): String {
        val start = stripLeadingZero(course.startTime)
        val end = stripLeadingZero(course.endTime)
        return when {
            start.isNotBlank() && end.isNotBlank() -> "$start-$end"
            start.isNotBlank() -> start
            else -> ""
        }
    }

    private fun stripLeadingZero(clock: String): String {
        val trimmed = clock.trim()
        return if (trimmed.length == 5 && trimmed.startsWith('0') && trimmed[2] == ':') {
            trimmed.substring(1)
        } else {
            trimmed
        }
    }

    private fun normalizeRoomText(raw: String): String {
        val sb = StringBuilder(raw.length)
        for (ch in raw.trim()) {
            when (ch) {
                in 'Ａ'..'Ｚ' -> sb.append((ch.code - 'Ａ'.code + 'A'.code).toChar())
                in 'ａ'..'ｚ' -> sb.append((ch.code - 'ａ'.code + 'a'.code).toChar())
                in '０'..'９' -> sb.append((ch.code - '０'.code + '0'.code).toChar())
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }
}
