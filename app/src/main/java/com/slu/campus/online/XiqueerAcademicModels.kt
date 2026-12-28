package com.slu.campus.online

import org.json.JSONArray
import org.json.JSONObject

// -------------------------------------------------------------------------
// Grades (wapController.jsp: action=getStucj)
// -------------------------------------------------------------------------

enum class XqeGradeFlag(val value: String, val label: String) {
    RAW("0", "原始成绩"),
    EFFECTIVE("1", "有效成绩"),
}

enum class XqeGradePassStatus {
    PASSED,
    FAILED,
    UNKNOWN,
}

data class XqeGradeItem(
    val courseCode: String,
    val courseName: String,
    val category: String = "",
    val credits: Double? = null,
    val scoreText: String = "",
    val gpaText: String = "",
    val examMode: String = "",
    val remark: String = "",
    val studyType: String = "",
    val passStatus: XqeGradePassStatus = XqeGradePassStatus.UNKNOWN,
)

/**
 * Term grade summary.
 * IMPORTANT (REPORT §9.5): when [items] is empty, [earnedCredits] and [averageGpa] are `null`
 * (never synthesized as `0.0`) so unannounced/empty grades are never mistaken for 0 earned credits.
 */
data class XqeGradeSummary(
    val termCode: String,
    val flag: XqeGradeFlag,
    val items: List<XqeGradeItem>,
    val earnedCredits: Double?,
    val passedCount: Int,
    val failedCount: Int,
    val unknownCount: Int,
    val averageGpa: Double?,
)

private val DISQUALIFY_REMARK_TOKENS = listOf("缺考", "作弊", "违纪", "取消")

fun gradePassStatusOf(scoreText: String, remark: String): XqeGradePassStatus {
    if (DISQUALIFY_REMARK_TOKENS.any { remark.contains(it) }) return XqeGradePassStatus.FAILED
    val numeric = scoreText.trim().toDoubleOrNull() ?: return XqeGradePassStatus.UNKNOWN
    return if (numeric >= 60.0) XqeGradePassStatus.PASSED else XqeGradePassStatus.FAILED
}

fun parseXqeGrades(
    json: JSONObject,
    termCode: String,
    flag: XqeGradeFlag,
): XqeGradeSummary {
    val array = json.optJSONArray("xscj")
        ?: json.optJSONObject("data")?.optJSONArray("xscj")
        ?: JSONArray()
    val items = array.objects().mapNotNull { item ->
        val name = item.stringOrNull("kcmc") ?: return@mapNotNull null
        val score = item.string("kscj")
        val remark = item.string("bz")
        XqeGradeItem(
            courseCode = item.string("kcdm"),
            courseName = name,
            category = item.string("kclb"),
            credits = item.doubleOrNull("xf"),
            scoreText = score,
            gpaText = item.string("jd"),
            examMode = item.string("khfs"),
            remark = remark,
            studyType = item.string("xdxz"),
            passStatus = gradePassStatusOf(score, remark),
        )
    }
    return summarizeXqeGrades(termCode, flag, items)
}

/**
 * Summarizes term grades while deduplicating makeup/retake attempts so the same course's credits
 * are never counted twice. Empty lists return `earnedCredits = null` and `averageGpa = null`.
 */
fun summarizeXqeGrades(
    termCode: String,
    flag: XqeGradeFlag,
    items: List<XqeGradeItem>,
): XqeGradeSummary {
    if (items.isEmpty()) {
        return XqeGradeSummary(
            termCode = termCode,
            flag = flag,
            items = emptyList(),
            earnedCredits = null,
            passedCount = 0,
            failedCount = 0,
            unknownCount = 0,
            averageGpa = null,
        )
    }
    val passedCourseCredits = linkedMapOf<String, Double>()
    var weightedGpaSum = 0.0
    var weightedCreditSum = 0.0
    var passedCount = 0
    var failedCount = 0
    var unknownCount = 0

    // Group by course code (or course name when code missing) to avoid double-counting retakes.
    val grouped = linkedMapOf<String, MutableList<XqeGradeItem>>()
    items.forEach { item ->
        val key = item.courseCode.trim().ifBlank { item.courseName.trim() }
        grouped.getOrPut(key) { mutableListOf() }.add(item)
    }
    grouped.forEach { (key, attempts) ->
        val passedAttempt = attempts.firstOrNull { it.passStatus == XqeGradePassStatus.PASSED }
        when {
            passedAttempt != null -> {
                passedCount++
                val credit = passedAttempt.credits ?: attempts.firstNotNullOfOrNull { it.credits }
                if (credit != null && credit > 0.0) {
                    passedCourseCredits[key] = credit
                    val bestGpa = attempts
                        .filter { it.passStatus == XqeGradePassStatus.PASSED }
                        .mapNotNull { it.gpaText.toDoubleOrNull() }
                        .maxOrNull()
                    if (bestGpa != null) {
                        weightedGpaSum += bestGpa * credit
                        weightedCreditSum += credit
                    }
                }
            }
            attempts.any { it.passStatus == XqeGradePassStatus.FAILED } -> failedCount++
            else -> unknownCount++
        }
    }

    val earnedCredits = if (passedCount > 0 || passedCourseCredits.isNotEmpty()) {
        passedCourseCredits.values.sum()
    } else if (failedCount > 0) {
        0.0
    } else {
        null
    }
    val avgGpa = if (weightedCreditSum > 0.0) weightedGpaSum / weightedCreditSum else null
    return XqeGradeSummary(
        termCode = termCode,
        flag = flag,
        items = items,
        earnedCredits = earnedCredits,
        passedCount = passedCount,
        failedCount = failedCount,
        unknownCount = unknownCount,
        averageGpa = avgGpa,
    )
}

// -------------------------------------------------------------------------
// Exam Schedule (wapController.jsp: action=oriKsap)
// -------------------------------------------------------------------------

data class XqeExamRound(
    /** Authoritative term code `dm` returned by `oriKsap/list` (may differ from requested term). */
    val termCode: String,
    val termName: String,
    val roundCode: String,
    val roundName: String,
)

data class XqeExamItem(
    val courseName: String,
    val timeText: String = "",
    val location: String = "",
    val seatNumber: String = "",
    val examMode: String = "",
)

/** Locally maintained exam entry; never submitted to the school system. */
data class XqeCustomExam(
    val id: String,
    val courseName: String,
    val timeText: String = "",
    val location: String = "",
    val seatNumber: String = "",
    val examMode: String = "",
)

fun parseXqeExamRounds(json: JSONObject): List<XqeExamRound> {
    val termsArray = json.optJSONArray("xnxq")
        ?: json.optJSONObject("data")?.optJSONArray("xnxq")
        ?: return emptyList()
    val rounds = mutableListOf<XqeExamRound>()
    termsArray.objects().forEach { termObj ->
        val termCode = termObj.stringOrNull("dm") ?: return@forEach
        val termName = termObj.string("mc", termCode)
        val kslcArray = termObj.optJSONArray("kslc") ?: return@forEach
        kslcArray.objects().forEach { roundObj ->
            val lcdm = roundObj.stringOrNull("lcdm") ?: return@forEach
            val lcmc = roundObj.string("lcmc", lcdm)
            rounds.add(
                XqeExamRound(
                    termCode = termCode,
                    termName = termName,
                    roundCode = lcdm,
                    roundName = lcmc,
                ),
            )
        }
    }
    return rounds
}

fun parseXqeExams(json: JSONObject): List<XqeExamItem> {
    val array = json.optJSONArray("ksap")
        ?: json.optJSONObject("data")?.optJSONArray("ksap")
        ?: return emptyList()
    return array.objects().mapNotNull { item ->
        val name = item.stringOrNull("kcmc") ?: return@mapNotNull null
        XqeExamItem(
            courseName = name,
            timeText = item.string("kssj"),
            location = item.string("ksdd"),
            seatNumber = item.string("zwh"),
            examMode = item.string("ksfs", item.string("khfs")),
        )
    }
}

// -------------------------------------------------------------------------
// jwApi.jsp: Training Plan (pyfa/list)
// -------------------------------------------------------------------------

data class XqePlanTheoryCourse(
    val termLabel: String,
    val name: String,
    val category: String = "",
    val credits: Double = 0.0,
    val examMode: String = "",
    val totalHours: String = "",
    val weeklyHours: String = "",
    val lectureHours: String = "",
    val labHours: String = "",
    val computerHours: String = "",
    val otherHours: String = "",
    val minorTag: String = "",
)

data class XqePlanPracticeItem(
    val groupLabel: String,
    val name: String,
    val category: String = "",
    val credits: Double = 0.0,
    val totalHours: String = "",
    val examMode: String = "",
    val minorTag: String = "",
)

data class XqePlanTermGroup(
    val termLabel: String,
    val courses: List<XqePlanTheoryCourse>,
) {
    val totalCredits: Double get() = courses.sumOf { it.credits }
}

data class XqePlanPracticeGroup(
    val groupLabel: String,
    val items: List<XqePlanPracticeItem>,
) {
    val totalCredits: Double get() = items.sumOf { it.credits }
}

data class XqeTrainingPlan(
    val theoryGroups: List<XqePlanTermGroup> = emptyList(),
    val practiceGroups: List<XqePlanPracticeGroup> = emptyList(),
) {
    val theoryCourseCount: Int get() = theoryGroups.sumOf { it.courses.size }
    val practiceItemCount: Int get() = practiceGroups.sumOf { it.items.size }
    val totalTheoryCredits: Double get() = theoryGroups.sumOf { it.totalCredits }
    val totalPracticeCredits: Double get() = practiceGroups.sumOf { it.totalCredits }
    val totalPlanCredits: Double get() = totalTheoryCredits + totalPracticeCredits
    val isEmpty: Boolean get() = theoryCourseCount == 0 && practiceItemCount == 0
}

/**
 * Parses `jwApi.jsp` `type=pyfa&step=list`.
 * `resultSet` is a JSONObject containing `llkc[]` (theory courses grouped by `xq`) and
 * `sjhj[]` (practice segments with distinct field names `hjmc`/`hjlb`/`zhs`).
 */
fun parseXqeTrainingPlan(json: JSONObject): XqeTrainingPlan {
    val resultSet = json.optJSONObject("resultSet") ?: return XqeTrainingPlan()
    val theoryGroups = mutableListOf<XqePlanTermGroup>()
    resultSet.optJSONArray("llkc")?.objects().orEmpty().forEachIndexed { idx, groupObj ->
        val termLabel = groupObj.stringOrNull("xq")
            ?: groupObj.stringOrNull("xqmc")
            ?: groupObj.stringOrNull("mc")
            ?: "第 ${idx + 1} 学期"
        val rawCourses = groupObj.optJSONArray("kc")?.objects()
            ?: groupObj.optJSONArray("list")?.objects()
            ?: emptyList()
        val courses = rawCourses.mapNotNull { kc ->
            val name = kc.stringOrNull("kcmc") ?: return@mapNotNull null
            XqePlanTheoryCourse(
                termLabel = termLabel,
                name = name,
                category = kc.string("kclb"),
                credits = kc.double("xf"),
                examMode = kc.string("khfs"),
                totalHours = kc.string("zxs"),
                weeklyHours = kc.string("zhxs"),
                lectureHours = kc.string("js"),
                labHours = kc.string("sy"),
                computerHours = kc.string("sj"),
                otherHours = kc.string("qt"),
                minorTag = kc.string("fxbj"),
            )
        }
        if (courses.isNotEmpty()) {
            theoryGroups.add(XqePlanTermGroup(termLabel = termLabel, courses = courses))
        }
    }

    val practiceGroups = mutableListOf<XqePlanPracticeGroup>()
    val flatPractice = mutableListOf<XqePlanPracticeItem>()
    resultSet.optJSONArray("sjhj")?.objects().orEmpty().forEachIndexed { idx, entry ->
        val nested = entry.optJSONArray("hj")?.objects()
            ?: entry.optJSONArray("kc")?.objects()
            ?: entry.optJSONArray("sj")?.objects()
            ?: entry.optJSONArray("list")?.objects()
        if (nested != null) {
            val label = entry.stringOrNull("xq")
                ?: entry.stringOrNull("xqmc")
                ?: entry.stringOrNull("mc")
                ?: "实践环节 ${idx + 1}"
            val items = nested.mapNotNull { item -> parsePracticeItem(item, label) }
            if (items.isNotEmpty()) {
                practiceGroups.add(XqePlanPracticeGroup(groupLabel = label, items = items))
            }
        } else {
            val label = entry.stringOrNull("xq") ?: "实践环节"
            parsePracticeItem(entry, label)?.let { flatPractice.add(it) }
        }
    }
    if (flatPractice.isNotEmpty()) {
        flatPractice.groupBy { it.groupLabel }.forEach { (label, items) ->
            practiceGroups.add(XqePlanPracticeGroup(groupLabel = label, items = items))
        }
    }
    return XqeTrainingPlan(theoryGroups = theoryGroups, practiceGroups = practiceGroups)
}

private fun parsePracticeItem(item: JSONObject, groupLabel: String): XqePlanPracticeItem? {
    val name = item.stringOrNull("hjmc") ?: item.stringOrNull("kcmc") ?: return null
    return XqePlanPracticeItem(
        groupLabel = groupLabel,
        name = name,
        category = item.string("hjlb", item.string("kclb")),
        credits = item.double("xf"),
        totalHours = item.string("zhs", item.string("zxs")),
        examMode = item.string("khfs"),
        minorTag = item.string("fxbj"),
    )
}

// -------------------------------------------------------------------------
// jwApi.jsp: Level Exams (djkscj/detail), Calendar (xlcx), Bells (zxsj), Free Rooms (kxjs)
// -------------------------------------------------------------------------

data class XqeLevelExamItem(
    val category: String,
    val name: String,
    val examYearMonth: String = "",
    val writtenScore: String = "",
    val practicalScore: String = "",
    val totalScore: String = "",
)

fun parseXqeLevelExams(json: JSONObject): List<XqeLevelExamItem> {
    val array = json.optJSONArray("resultSet") ?: return emptyList()
    return array.objects().mapNotNull { item ->
        val name = item.stringOrNull("djmc") ?: item.stringOrNull("lbmc") ?: return@mapNotNull null
        XqeLevelExamItem(
            category = item.string("lbmc"),
            name = name,
            examYearMonth = item.string("ksny"),
            writtenScore = item.string("llcj"),
            practicalScore = item.string("czcj"),
            totalScore = item.string("zhcj"),
        )
    }
}

data class XqeCalendarWeekRow(
    val weekNumber: String,
    val days: List<String>,
)

data class XqeCalendarMonth(
    val yearMonth: String,
    val weeks: List<XqeCalendarWeekRow>,
)

data class XqeSchoolCalendar(
    val termCode: String,
    val headers: List<String> = emptyList(),
    val months: List<XqeCalendarMonth> = emptyList(),
    val remark: String = "",
)

fun parseXqeSchoolCalendar(json: JSONObject, termCode: String): XqeSchoolCalendar {
    val headers = buildList {
        val xqmb = json.optJSONArray("xqmb")
        if (xqmb != null) {
            for (i in 0 until xqmb.length()) {
                val entry = xqmb.opt(i)
                when (entry) {
                    is JSONObject -> entry.stringOrNull("mc") ?: entry.stringOrNull("name") ?: entry.stringOrNull("xq")
                    is String -> entry.trim().takeIf { it.isNotEmpty() }
                    else -> null
                }?.let(::add)
            }
        }
    }
    val months = json.optJSONArray("resultSet")?.objects().orEmpty().mapNotNull { monthObj ->
        val ny = monthObj.stringOrNull("ny") ?: monthObj.stringOrNull("yf") ?: return@mapNotNull null
        val weeks = monthObj.optJSONArray("data")?.objects().orEmpty().map { row ->
            val zc = row.string("zc")
            val days = buildList {
                val rq = row.optJSONArray("rq")
                if (rq != null) {
                    for (i in 0 until rq.length()) {
                        val cell = rq.opt(i)
                        val label = when (cell) {
                            is JSONObject -> cell.string("rq", cell.string("day", cell.string("mc")))
                            null, JSONObject.NULL -> ""
                            else -> cell.toString().trim()
                        }
                        add(label)
                    }
                }
            }
            XqeCalendarWeekRow(weekNumber = zc, days = days)
        }
        XqeCalendarMonth(yearMonth = ny, weeks = weeks)
    }
    return XqeSchoolCalendar(
        termCode = termCode,
        headers = headers,
        months = months,
        remark = json.string("bz"),
    )
}

data class XqeJwBellPeriod(
    val code: String,
    val name: String,
    val timeRange: String,
    val remark: String = "",
)

fun parseXqeJwBellPeriods(json: JSONObject): List<XqeJwBellPeriod> {
    val array = json.optJSONArray("zxsj") ?: json.optJSONArray("resultSet") ?: return emptyList()
    return array.objects().mapNotNull { item ->
        val code = item.stringOrNull("dm") ?: return@mapNotNull null
        XqeJwBellPeriod(
            code = code,
            name = item.string("lx", "第${code}节"),
            timeRange = item.string("sj").replace("--", "–"),
            remark = item.string("bz"),
        )
    }
}

data class XqeFreeClassroom(
    val campus: String,
    val building: String,
    val room: String,
    val capacity: String = "",
    val roomCode: String = "",
)

fun parseXqeFreeClassrooms(json: JSONObject): List<XqeFreeClassroom> {
    val array = json.optJSONArray("resultSet") ?: return emptyList()
    return array.objects().mapNotNull { item ->
        val room = item.stringOrNull("js") ?: item.stringOrNull("fjbh") ?: return@mapNotNull null
        XqeFreeClassroom(
            campus = item.string("xq"),
            building = item.string("jxl"),
            room = room,
            capacity = item.string("rl"),
            roomCode = item.string("fjbh"),
        )
    }
}

// -------------------------------------------------------------------------
// wapController.jsp: Live Free Classrooms (action=oriKxjs, step=jxl / detail)
// -------------------------------------------------------------------------

/** Teaching building returned by `action=oriKxjs&step=jxl&flag=1`. */
data class XqeClassroomBuilding(
    val code: String,
    val name: String,
    val campusCode: String = "",
    val campusName: String = "",
) {
    /** Short label suitable for horizontal selector pills (strips repeated campus prefix on main campus). */
    val shortName: String
        get() = if (campusName.isNotBlank() && name.startsWith(campusName)) {
            name.removePrefix(campusName).trim().ifBlank { name }
        } else {
            name
        }
}

/**
 * Per-period occupancy status parsed from `oriKxjs/detail` `sfkx` (comma-separated values for periods 1..12).
 * Cross-verified against live SLU schedules: `"1"` = free, `"2"` = class in session.
 */
enum class XqeSlotStatus(val rawCode: String, val label: String) {
    FREE("1", "空闲"),
    OCCUPIED("2", "有课"),
    EVENT("3", "临时活动"),
    CONFLICT("4", "冲突"),
    UNKNOWN("", "占用"),
    ;

    val isFree: Boolean get() = this == FREE

    companion object {
        fun fromCode(raw: String): XqeSlotStatus = when (raw.trim()) {
            "1" -> FREE
            "2" -> OCCUPIED
            "3" -> EVENT
            "4" -> CONFLICT
            else -> UNKNOWN
        }
    }
}

/** Single classroom row returned by `action=oriKxjs&step=detail&rq=YYYY-MM-DD&jxl=<dm>`. */
data class XqeClassroomSchedule(
    val name: String,
    val capacity: Int? = null,
    val capacityText: String = "",
    val typeCode: String = "",
    val typeName: String = "",
    val periodStatuses: List<XqeSlotStatus> = emptyList(),
) {
    /** 1-based period availability check. */
    fun isFreeAt(period: Int): Boolean =
        periodStatuses.getOrNull(period - 1)?.isFree == true

    /** True only when the classroom is free in every 1-based period in [periods]. */
    fun isFreeForAll(periods: Collection<Int>): Boolean =
        periods.isNotEmpty() && periods.all(::isFreeAt)

    val freePeriodCount: Int get() = periodStatuses.count { it.isFree }
}

/** Snapshot of all classrooms in one building on one date (`oriKxjs/detail`). */
data class XqeBuildingFreeRoomsResult(
    val date: String,
    val buildingCode: String,
    val maxPeriods: Int = 12,
    val rooms: List<XqeClassroomSchedule> = emptyList(),
)

fun parseXqeClassroomBuildings(json: JSONObject): List<XqeClassroomBuilding> {
    val array = json.optJSONArray("resultSet")
        ?: json.optJSONObject("data")?.optJSONArray("resultSet")
        ?: return emptyList()
    return array.objects().mapNotNull { item ->
        val code = item.stringOrNull("dm") ?: return@mapNotNull null
        val name = item.string("mc", code)
        XqeClassroomBuilding(
            code = code,
            name = name,
            campusCode = item.string("xqdm"),
            campusName = item.string("xqmc"),
        )
    }
}

fun parseXqeBuildingFreeRooms(
    json: JSONObject,
    date: String,
    buildingCode: String,
): XqeBuildingFreeRoomsResult {
    val resultObj = json.optJSONObject("result")
        ?: json.optJSONObject("data")
        ?: json
    val maxPeriods = resultObj.string("zdjc").toIntOrNull()?.coerceIn(1, 16) ?: 12
    val array = resultObj.optJSONArray("jsxx") ?: JSONArray()
    val rooms = array.objects().mapNotNull { item ->
        val name = item.stringOrNull("jsmc") ?: return@mapNotNull null
        val capacityText = item.string("jsrl")
        val rawSlots = item.string("sfkx")
            .split(",")
            .mapNotNull { token -> token.trim().takeIf { it.isNotEmpty() } }
            .map(XqeSlotStatus::fromCode)
        XqeClassroomSchedule(
            name = name,
            capacity = capacityText.trim().toIntOrNull(),
            capacityText = capacityText,
            typeCode = item.string("jslxdm"),
            typeName = item.string("jslxmc"),
            periodStatuses = rawSlots,
        )
    }
    return XqeBuildingFreeRoomsResult(
        date = date,
        buildingCode = buildingCode,
        maxPeriods = maxPeriods,
        rooms = rooms,
    )
}

// -------------------------------------------------------------------------
// wapController.jsp: Teacher & Course Search (action=oriCk, step=kc)
// -------------------------------------------------------------------------

private val COURSE_CODE_BRACKET_PREFIX = Regex("""^\[[^]]+]\s*""")

/** Single course / teacher hit returned by `action=oriCk&step=kc`. */
data class XqeCourseSearchItem(
    val teacherCode: String,
    val teacherName: String,
    val courseName: String,
    val courseCode: String = "",
    val teachingClassCode: String = "",
    val location: String = "",
    val scheduleText: String = "",
    val classNames: String = "",
    val studentCount: String = "",
) {
    /** Course name with leading `[kcyhdm]` bracket prefix removed for clean UI presentation. */
    val displayCourseName: String
        get() = courseName.replace(COURSE_CODE_BRACKET_PREFIX, "").trim().ifBlank { courseName }
}

/** Lightweight teacher identity used to open a teacher's weekly timetable (`usertype=TEA`). */
data class XqeTeacherRef(
    val code: String,
    val name: String,
    val sampleCourses: List<String> = emptyList(),
)

fun parseXqeCourseSearch(json: JSONObject): List<XqeCourseSearchItem> {
    val array = json.optJSONArray("resultSet")
        ?: json.optJSONObject("data")?.optJSONArray("resultSet")
        ?: return emptyList()
    return array.objects().mapNotNull { item ->
        val teacherCode = item.stringOrNull("jsdm").orEmpty()
        val teacherName = item.stringOrNull("ls") ?: item.stringOrNull("rkjs").orEmpty()
        val courseName = item.stringOrNull("kcmc").orEmpty()
        if (teacherCode.isBlank() && teacherName.isBlank() && courseName.isBlank()) return@mapNotNull null
        XqeCourseSearchItem(
            teacherCode = teacherCode,
            teacherName = teacherName,
            courseName = courseName,
            courseCode = item.string("kcdm"),
            teachingClassCode = item.string("skbj"),
            location = item.string("jsdd"),
            scheduleText = item.string("jc"),
            classNames = item.string("hbxx", item.string("skbjmc")),
            studentCount = item.string("hbrs"),
        )
    }
}
