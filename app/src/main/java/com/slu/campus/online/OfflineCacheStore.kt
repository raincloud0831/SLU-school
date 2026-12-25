package com.slu.campus.online

import android.content.Context
import com.slu.campus.ui.ProjectWalletSummary
import com.slu.campus.ui.QzxyProjectBill
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

data class CachedQzxyWallets(
    val userId: String,
    val activeProjectId: String,
    val wallet: QzxyWallet?,
    val projectWallets: Map<String, QzxyWallet>,
    val updatedAtMs: Long,
    val projectNames: Map<String, String> = emptyMap(),
)

data class CachedYktBalance(
    val workNo: String,
    val balance: YktBalance,
    val updatedAtMs: Long,
)

data class CachedXqeTimetable(
    val userId: String,
    val terms: List<XqeTerm>,
    val selectedTermCode: String?,
    val periodTimes: Map<Int, XqePeriodTime>,
    val weeks: Map<String, XqeWeek>,
    val maxWeek: Int,
    val updatedAtMs: Long,
    val schoolCode: String = "",
) {
    fun weekFor(termCode: String, weekNumber: Int): XqeWeek? = weeks["$termCode:$weekNumber"]
}

data class CachedLibraryLoansSnapshot(
    val account: String,
    val loans: List<LibraryLoan>,
    val updatedAtMs: Long,
)

data class CachedLibraryHistorySnapshot(
    val account: String,
    val history: List<LibraryHistoryItem>,
    val updatedAtMs: Long,
)

data class CachedQzxyBillsSnapshot(
    val userId: String,
    val projectBills: List<QzxyProjectBill>,
    val updatedAtMs: Long,
)

data class CachedYktTradesSnapshot(
    val workNo: String,
    val days: Int,
    val total: Int,
    val trades: List<YktTrade>,
    val updatedAtMs: Long,
)

data class CachedXqeTrainingPlan(
    val userId: String,
    val plan: XqeTrainingPlan,
    val updatedAtMs: Long,
)

data class CachedXqeGrades(
    val userId: String,
    val gradeTerms: List<XqeTerm>,
    val summaries: Map<String, XqeGradeSummary>,
    val levelExams: List<XqeLevelExamItem>,
    val updatedAtMs: Long,
) {
    fun summaryFor(termCode: String?, flag: XqeGradeFlag): XqeGradeSummary? {
        if (!termCode.isNullOrBlank()) {
            summaries["$termCode|${flag.value}"]?.let { return it }
        }
        return summaries.values.lastOrNull()
    }
}

data class CachedXqeExams(
    val userId: String,
    val rounds: List<XqeExamRound>,
    val examsByRound: Map<String, List<XqeExamItem>>,
    val updatedAtMs: Long,
) {
    fun examsFor(round: XqeExamRound): List<XqeExamItem>? = examsByRound["${round.termCode}|${round.roundCode}"]
}

data class CachedXqeCalendar(
    val userId: String,
    val calendars: Map<String, XqeSchoolCalendar>,
    val bellPeriods: List<XqeJwBellPeriod>,
    val updatedAtMs: Long,
) {
    fun calendarFor(termCode: String?): XqeSchoolCalendar? =
        termCode?.takeIf { it.isNotBlank() }?.let { calendars[it] } ?: calendars.values.lastOrNull()
}

data class CachedXqeFreeRooms(
    val userId: String,
    val buildings: List<XqeClassroomBuilding>,
    val matrices: Map<String, XqeBuildingFreeRoomsResult>,
    val fallbackRooms: List<XqeFreeClassroom>,
    val updatedAtMs: Long,
) {
    fun matrixFor(date: String, buildingCode: String?): XqeBuildingFreeRoomsResult? {
        if (!buildingCode.isNullOrBlank()) {
            matrices["$date|$buildingCode"]?.let { return it }
            matrices.values.lastOrNull { it.buildingCode == buildingCode }?.let { return it }
        }
        return matrices.values.lastOrNull()
    }
}

data class CachedDormLeaveSnapshot(
    val account: String,
    val leaveTypes: List<DormLeaveType>,
    val campuses: List<DormCampusOption>,
    val latestRecord: DormLeaveRecord?,
    val records: List<DormLeaveRecord>,
    val totalCount: Int,
    val updatedAtMs: Long,
)

data class CachedXqeTeacherWeeks(
    val userId: String,
    val recentTeachers: List<XqeTeacherRef>,
    val weeks: Map<String, XqeWeek>,
    val updatedAtMs: Long,
) {
    fun weekFor(teacherCode: String, termCode: String, weekNumber: Int): XqeWeek? =
        weeks["$teacherCode|$termCode|$weekNumber"]
}

/**
 * Plain read-only offline display cache so balances, timetable, and library loans remain
 * readable when the school network or portals are unavailable.
 *
 * Never stores credentials or tokens (those stay exclusively in [CredentialVault]).
 * Cached entries are scoped by account/userId and cleared on logout or session expiry.
 */
class OfflineCacheStore(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    // ---------------------------------------------------------------------
    // Quzhi wallets
    // ---------------------------------------------------------------------

    fun saveQzxyWallets(
        userId: String,
        activeProjectId: String,
        wallet: QzxyWallet?,
        projectWallets: Map<String, ProjectWalletSummary>,
        updatedAtMs: Long = System.currentTimeMillis(),
    ) {
        if (userId.isBlank()) return
        val walletsMap = buildMap<String, QzxyWallet> {
            projectWallets.forEach { (projectId, summary) ->
                summary.wallet?.let { put(projectId, it) }
            }
            if (activeProjectId.isNotBlank() && wallet != null) {
                put(activeProjectId, wallet)
            }
        }
        val namesMap = buildMap<String, String> {
            projectWallets.forEach { (projectId, summary) ->
                val label = summary.projectName.trim()
                if (projectId.isNotBlank() && label.isNotBlank()) put(projectId, label)
            }
        }
        if (wallet == null && walletsMap.isEmpty()) return
        runCatching {
            val root = JSONObject()
                .put("userId", userId)
                .put("activeProjectId", activeProjectId)
                .put("updatedAtMs", updatedAtMs)
            wallet?.let { root.put("wallet", encodeQzxyWallet(it)) }
            root.put(
                "projectWallets",
                JSONObject().apply {
                    walletsMap.forEach { (pid, w) -> put(pid, encodeQzxyWallet(w)) }
                },
            )
            if (namesMap.isNotEmpty()) {
                root.put(
                    "projectNames",
                    JSONObject().apply {
                        namesMap.forEach { (pid, name) -> put(pid, name) }
                    },
                )
            }
            prefs.edit().putString(KEY_QZXY_WALLETS, root.toString()).apply()
        }
    }

    fun loadQzxyWallets(expectedUserId: String?): CachedQzxyWallets? {
        val raw = prefs.getString(KEY_QZXY_WALLETS, null) ?: return null
        return runCatching {
            val root = JSONObject(raw)
            val userId = root.string("userId")
            if (userId.isBlank()) return null
            if (!expectedUserId.isNullOrBlank() && userId != expectedUserId) return null
            val wallet = root.optJSONObject("wallet")?.let(::decodeQzxyWallet)
            val projectWallets = buildMap<String, QzxyWallet> {
                root.optJSONObject("projectWallets")?.let { obj ->
                    obj.keys().forEach { pid ->
                        obj.optJSONObject(pid)?.let(::decodeQzxyWallet)?.let { put(pid, it) }
                    }
                }
            }
            val projectNames = buildMap<String, String> {
                root.optJSONObject("projectNames")?.let { obj ->
                    obj.keys().forEach { pid ->
                        val name = obj.optString(pid).trim()
                        if (pid.isNotBlank() && name.isNotBlank()) put(pid, name)
                    }
                }
            }
            if (wallet == null && projectWallets.isEmpty()) return null
            CachedQzxyWallets(
                userId = userId,
                activeProjectId = root.string("activeProjectId"),
                wallet = wallet,
                projectWallets = projectWallets,
                updatedAtMs = root.long("updatedAtMs"),
                projectNames = projectNames,
            )
        }.getOrNull()
    }

    fun clearQzxyWallets() {
        prefs.edit().remove(KEY_QZXY_WALLETS).apply()
    }

    // ---------------------------------------------------------------------
    // YKT balance
    // ---------------------------------------------------------------------

    fun saveYktBalance(
        workNo: String,
        balance: YktBalance,
        updatedAtMs: Long = System.currentTimeMillis(),
    ) {
        if (workNo.isBlank()) return
        runCatching {
            val root = JSONObject()
                .put("workNo", workNo)
                .put("updatedAtMs", updatedAtMs)
                .put("wallet0Cents", balance.wallet0Cents ?: JSONObject.NULL)
                .put("wallet1Cents", balance.wallet1Cents ?: JSONObject.NULL)
                .put("wallet2Cents", balance.wallet2Cents ?: JSONObject.NULL)
                .put("amountCents", balance.amountCents ?: JSONObject.NULL)
                .put("cardStatus", balance.cardStatus ?: JSONObject.NULL)
                .put("cardType", balance.cardType ?: JSONObject.NULL)
            prefs.edit().putString(KEY_YKT_BALANCE, root.toString()).apply()
        }
    }

    fun loadYktBalance(expectedWorkNo: String?): CachedYktBalance? {
        val raw = prefs.getString(KEY_YKT_BALANCE, null) ?: return null
        return runCatching {
            val root = JSONObject(raw)
            val workNo = root.string("workNo")
            if (workNo.isBlank()) return null
            if (!expectedWorkNo.isNullOrBlank() && workNo != expectedWorkNo) return null
            val balance = YktBalance(
                wallet0Cents = if (root.isNull("wallet0Cents")) null else root.optLong("wallet0Cents"),
                wallet1Cents = if (root.isNull("wallet1Cents")) null else root.optLong("wallet1Cents"),
                wallet2Cents = if (root.isNull("wallet2Cents")) null else root.optLong("wallet2Cents"),
                amountCents = if (root.isNull("amountCents")) null else root.optLong("amountCents"),
                cardStatus = if (root.isNull("cardStatus")) null else root.optInt("cardStatus"),
                cardType = if (root.isNull("cardType")) null else root.optInt("cardType"),
            )
            if (!balance.hasAnyValue) return null
            CachedYktBalance(
                workNo = workNo,
                balance = balance,
                updatedAtMs = root.long("updatedAtMs"),
            )
        }.getOrNull()
    }

    fun clearYktBalance() {
        prefs.edit().remove(KEY_YKT_BALANCE).apply()
    }

    // ---------------------------------------------------------------------
    // Xique'er timetable
    // ---------------------------------------------------------------------

    fun saveXqeTimetable(
        userId: String,
        terms: List<XqeTerm>,
        selectedTermCode: String?,
        periodTimes: Map<Int, XqePeriodTime>,
        week: XqeWeek?,
        nextWeek: XqeWeek? = null,
        maxWeek: Int = 20,
        updatedAtMs: Long = System.currentTimeMillis(),
        schoolCode: String = "",
    ) {
        if (userId.isBlank()) return
        runCatching {
            val existing = loadXqeTimetable(userId)
            val mergedWeeks = LinkedHashMap<String, XqeWeek>()
            existing?.weeks?.forEach { (key, value) -> mergedWeeks[key] = value }
            week?.let { mergedWeeks["${it.termCode}:${it.week}"] = it }
            nextWeek?.let { mergedWeeks["${it.termCode}:${it.week}"] = it }
            // Keep at most 12 cached weeks to bound prefs size.
            while (mergedWeeks.size > MAX_CACHED_WEEKS) {
                val oldestKey = mergedWeeks.keys.firstOrNull() ?: break
                mergedWeeks.remove(oldestKey)
            }
            val effectiveTerms = terms.ifEmpty { existing?.terms.orEmpty() }
            val effectivePeriods = periodTimes.ifEmpty { existing?.periodTimes.orEmpty() }
            val effectiveSchoolCode = schoolCode.trim().ifBlank { existing?.schoolCode.orEmpty() }
            val root = JSONObject()
                .put("userId", userId)
                .put("schoolCode", effectiveSchoolCode)
                .put("selectedTermCode", selectedTermCode ?: existing?.selectedTermCode.orEmpty())
                .put("maxWeek", maxOf(maxWeek, week?.maxWeek ?: 1, existing?.maxWeek ?: 1))
                .put("updatedAtMs", updatedAtMs)
                .put(
                    "terms",
                    JSONArray().apply {
                        effectiveTerms.forEach { t ->
                            put(
                                JSONObject()
                                    .put("code", t.code)
                                    .put("name", t.name)
                                    .put("isCurrent", t.isCurrent),
                            )
                        }
                    },
                )
                .put(
                    "periods",
                    JSONArray().apply {
                        effectivePeriods.values.sortedBy { it.section }.forEach { p ->
                            put(
                                JSONObject()
                                    .put("section", p.section)
                                    .put("start", p.start)
                                    .put("end", p.end),
                            )
                        }
                    },
                )
                .put(
                    "weeks",
                    JSONObject().apply {
                        mergedWeeks.forEach { (k, w) -> put(k, encodeXqeWeek(w)) }
                    },
                )
            prefs.edit().putString(KEY_XQE_TIMETABLE, root.toString()).apply()
        }
    }

    fun loadXqeTimetable(expectedUserId: String?): CachedXqeTimetable? {
        val raw = prefs.getString(KEY_XQE_TIMETABLE, null) ?: return null
        return runCatching {
            val root = JSONObject(raw)
            val userId = root.string("userId")
            if (userId.isBlank()) return null
            if (!expectedUserId.isNullOrBlank() && userId != expectedUserId) return null
            val terms = root.optJSONArray("terms")?.objects().orEmpty().mapNotNull { obj ->
                val code = obj.string("code")
                if (code.isBlank()) null
                else XqeTerm(code = code, name = obj.string("name"), isCurrent = obj.optBoolean("isCurrent", false))
            }
            val periods = buildMap<Int, XqePeriodTime> {
                root.optJSONArray("periods")?.objects().orEmpty().forEach { obj ->
                    val sec = obj.int("section")
                    if (sec > 0) {
                        put(sec, XqePeriodTime(sec, obj.string("start"), obj.string("end")))
                    }
                }
            }
            val weeks = LinkedHashMap<String, XqeWeek>()
            root.optJSONObject("weeks")?.let { weeksObj ->
                weeksObj.keys().forEach { key ->
                    weeksObj.optJSONObject(key)?.let(::decodeXqeWeek)?.let { weeks[key] = it }
                }
            }
            if (terms.isEmpty() && weeks.isEmpty()) return null
            CachedXqeTimetable(
                userId = userId,
                terms = terms,
                selectedTermCode = root.stringOrNull("selectedTermCode"),
                periodTimes = periods,
                weeks = weeks,
                maxWeek = root.int("maxWeek", 20).coerceAtLeast(1),
                updatedAtMs = root.long("updatedAtMs"),
                schoolCode = root.string("schoolCode"),
            )
        }.getOrNull()
    }

    fun clearXqeTimetable() {
        prefs.edit()
            .remove(KEY_XQE_TIMETABLE)
            .remove(KEY_XQE_TRAINING_PLAN)
            .remove(KEY_XQE_GRADES)
            .remove(KEY_XQE_EXAMS)
            .remove(KEY_XQE_CALENDAR)
            .remove(KEY_XQE_FREE_ROOMS)
            .remove(KEY_XQE_TEACHER_WEEKS)
            .apply()
    }

    // ---------------------------------------------------------------------
    // Xique'er Academic, Free Rooms & Teacher Timetable offline fallback cache
    // ---------------------------------------------------------------------

    fun saveXqeTrainingPlan(
        userId: String,
        plan: XqeTrainingPlan,
        updatedAtMs: Long = System.currentTimeMillis(),
    ) {
        if (userId.isBlank()) return
        runCatching {
            val root = JSONObject()
                .put("userId", userId)
                .put("updatedAtMs", updatedAtMs)
                .put(
                    "theoryGroups",
                    JSONArray().apply {
                        plan.theoryGroups.forEach { g ->
                            put(
                                JSONObject()
                                    .put("termLabel", g.termLabel)
                                    .put(
                                        "courses",
                                        JSONArray().apply {
                                            g.courses.forEach { c ->
                                                put(
                                                    JSONObject()
                                                        .put("termLabel", c.termLabel)
                                                        .put("name", c.name)
                                                        .put("category", c.category)
                                                        .put("credits", c.credits)
                                                        .put("examMode", c.examMode)
                                                        .put("totalHours", c.totalHours)
                                                        .put("weeklyHours", c.weeklyHours)
                                                        .put("lectureHours", c.lectureHours)
                                                        .put("labHours", c.labHours)
                                                        .put("computerHours", c.computerHours)
                                                        .put("otherHours", c.otherHours)
                                                        .put("minorTag", c.minorTag),
                                                )
                                            }
                                        },
                                    ),
                            )
                        }
                    },
                )
                .put(
                    "practiceGroups",
                    JSONArray().apply {
                        plan.practiceGroups.forEach { g ->
                            put(
                                JSONObject()
                                    .put("groupLabel", g.groupLabel)
                                    .put(
                                        "items",
                                        JSONArray().apply {
                                            g.items.forEach { item ->
                                                put(
                                                    JSONObject()
                                                        .put("groupLabel", item.groupLabel)
                                                        .put("name", item.name)
                                                        .put("category", item.category)
                                                        .put("credits", item.credits)
                                                        .put("totalHours", item.totalHours)
                                                        .put("examMode", item.examMode)
                                                        .put("minorTag", item.minorTag),
                                                )
                                            }
                                        },
                                    ),
                            )
                        }
                    },
                )
            prefs.edit().putString(KEY_XQE_TRAINING_PLAN, root.toString()).apply()
        }
    }

    fun loadXqeTrainingPlan(expectedUserId: String?): CachedXqeTrainingPlan? {
        val raw = prefs.getString(KEY_XQE_TRAINING_PLAN, null) ?: return null
        return runCatching {
            val root = JSONObject(raw)
            val userId = root.string("userId")
            if (userId.isBlank() || (!expectedUserId.isNullOrBlank() && userId != expectedUserId)) return null
            val theoryGroups = root.optJSONArray("theoryGroups")?.objects().orEmpty().map { g ->
                val label = g.string("termLabel")
                val courses = g.optJSONArray("courses")?.objects().orEmpty().map { c ->
                    XqePlanTheoryCourse(
                        termLabel = c.string("termLabel", label),
                        name = c.string("name"),
                        category = c.string("category"),
                        credits = c.double("credits"),
                        examMode = c.string("examMode"),
                        totalHours = c.string("totalHours"),
                        weeklyHours = c.string("weeklyHours"),
                        lectureHours = c.string("lectureHours"),
                        labHours = c.string("labHours"),
                        computerHours = c.string("computerHours"),
                        otherHours = c.string("otherHours"),
                        minorTag = c.string("minorTag"),
                    )
                }
                XqePlanTermGroup(termLabel = label, courses = courses)
            }
            val practiceGroups = root.optJSONArray("practiceGroups")?.objects().orEmpty().map { g ->
                val label = g.string("groupLabel")
                val items = g.optJSONArray("items")?.objects().orEmpty().map { it ->
                    XqePlanPracticeItem(
                        groupLabel = it.string("groupLabel", label),
                        name = it.string("name"),
                        category = it.string("category"),
                        credits = it.double("credits"),
                        totalHours = it.string("totalHours"),
                        examMode = it.string("examMode"),
                        minorTag = it.string("minorTag"),
                    )
                }
                XqePlanPracticeGroup(groupLabel = label, items = items)
            }
            CachedXqeTrainingPlan(
                userId = userId,
                plan = XqeTrainingPlan(theoryGroups = theoryGroups, practiceGroups = practiceGroups),
                updatedAtMs = root.long("updatedAtMs"),
            )
        }.getOrNull()
    }

    fun saveXqeGrades(
        userId: String,
        gradeTerms: List<XqeTerm>,
        summary: XqeGradeSummary?,
        levelExams: List<XqeLevelExamItem>?,
        updatedAtMs: Long = System.currentTimeMillis(),
    ) {
        if (userId.isBlank()) return
        runCatching {
            val existing = loadXqeGrades(userId)
            val mergedSummaries = LinkedHashMap<String, XqeGradeSummary>()
            existing?.summaries?.forEach { (k, v) -> mergedSummaries[k] = v }
            if (summary != null && summary.termCode.isNotBlank()) {
                val key = "${summary.termCode}|${summary.flag.value}"
                mergedSummaries.remove(key)
                mergedSummaries[key] = summary
            }
            while (mergedSummaries.size > MAX_CACHED_GRADE_BUCKETS) {
                val oldest = mergedSummaries.keys.firstOrNull() ?: break
                mergedSummaries.remove(oldest)
            }
            val effectiveTerms = gradeTerms.ifEmpty { existing?.gradeTerms.orEmpty() }
            val effectiveLevels = levelExams ?: existing?.levelExams.orEmpty()
            val root = JSONObject()
                .put("userId", userId)
                .put("updatedAtMs", updatedAtMs)
                .put(
                    "gradeTerms",
                    JSONArray().apply {
                        effectiveTerms.forEach { t ->
                            put(JSONObject().put("code", t.code).put("name", t.name).put("isCurrent", t.isCurrent))
                        }
                    },
                )
                .put(
                    "summaries",
                    JSONObject().apply {
                        mergedSummaries.forEach { (k, s) ->
                            put(
                                k,
                                JSONObject()
                                    .put("termCode", s.termCode)
                                    .put("flag", s.flag.value)
                                    .put(
                                        "items",
                                        JSONArray().apply {
                                            s.items.forEach { item ->
                                                put(
                                                    JSONObject()
                                                        .put("courseCode", item.courseCode)
                                                        .put("courseName", item.courseName)
                                                        .put("category", item.category)
                                                        .put("credits", item.credits ?: JSONObject.NULL)
                                                        .put("scoreText", item.scoreText)
                                                        .put("gpaText", item.gpaText)
                                                        .put("examMode", item.examMode)
                                                        .put("remark", item.remark)
                                                        .put("studyType", item.studyType)
                                                        .put("passStatus", item.passStatus.name),
                                                )
                                            }
                                        },
                                    ),
                            )
                        }
                    },
                )
                .put(
                    "levelExams",
                    JSONArray().apply {
                        effectiveLevels.forEach { l ->
                            put(
                                JSONObject()
                                    .put("category", l.category)
                                    .put("name", l.name)
                                    .put("examYearMonth", l.examYearMonth)
                                    .put("writtenScore", l.writtenScore)
                                    .put("practicalScore", l.practicalScore)
                                    .put("totalScore", l.totalScore),
                            )
                        }
                    },
                )
            prefs.edit().putString(KEY_XQE_GRADES, root.toString()).apply()
        }
    }

    fun loadXqeGrades(expectedUserId: String?): CachedXqeGrades? {
        val raw = prefs.getString(KEY_XQE_GRADES, null) ?: return null
        return runCatching {
            val root = JSONObject(raw)
            val userId = root.string("userId")
            if (userId.isBlank() || (!expectedUserId.isNullOrBlank() && userId != expectedUserId)) return null
            val terms = root.optJSONArray("gradeTerms")?.objects().orEmpty().mapNotNull { obj ->
                val code = obj.string("code")
                if (code.isBlank()) null else XqeTerm(code, obj.string("name"), obj.optBoolean("isCurrent", false))
            }
            val summaries = LinkedHashMap<String, XqeGradeSummary>()
            root.optJSONObject("summaries")?.let { obj ->
                obj.keys().forEach { key ->
                    val row = obj.optJSONObject(key) ?: return@forEach
                    val termCode = row.string("termCode")
                    val flag = XqeGradeFlag.entries.firstOrNull { it.value == row.string("flag") } ?: XqeGradeFlag.RAW
                    val items = row.optJSONArray("items")?.objects().orEmpty().map { it ->
                        val passStatus = runCatching { XqeGradePassStatus.valueOf(it.string("passStatus")) }
                            .getOrDefault(gradePassStatusOf(it.string("scoreText"), it.string("remark")))
                        XqeGradeItem(
                            courseCode = it.string("courseCode"),
                            courseName = it.string("courseName"),
                            category = it.string("category"),
                            credits = if (it.isNull("credits")) null else it.optDouble("credits").takeIf { d -> !d.isNaN() },
                            scoreText = it.string("scoreText"),
                            gpaText = it.string("gpaText"),
                            examMode = it.string("examMode"),
                            remark = it.string("remark"),
                            studyType = it.string("studyType"),
                            passStatus = passStatus,
                        )
                    }
                    summaries[key] = summarizeXqeGrades(termCode, flag, items)
                }
            }
            val levels = root.optJSONArray("levelExams")?.objects().orEmpty().map { l ->
                XqeLevelExamItem(
                    category = l.string("category"),
                    name = l.string("name"),
                    examYearMonth = l.string("examYearMonth"),
                    writtenScore = l.string("writtenScore"),
                    practicalScore = l.string("practicalScore"),
                    totalScore = l.string("totalScore"),
                )
            }
            if (terms.isEmpty() && summaries.isEmpty() && levels.isEmpty()) return null
            CachedXqeGrades(
                userId = userId,
                gradeTerms = terms,
                summaries = summaries,
                levelExams = levels,
                updatedAtMs = root.long("updatedAtMs"),
            )
        }.getOrNull()
    }

    fun saveXqeExams(
        userId: String,
        rounds: List<XqeExamRound>,
        selectedRound: XqeExamRound?,
        exams: List<XqeExamItem>,
        updatedAtMs: Long = System.currentTimeMillis(),
    ) {
        if (userId.isBlank()) return
        runCatching {
            val existing = loadXqeExams(userId)
            val merged = LinkedHashMap<String, List<XqeExamItem>>()
            existing?.examsByRound?.forEach { (k, v) -> merged[k] = v }
            if (selectedRound != null) {
                val key = "${selectedRound.termCode}|${selectedRound.roundCode}"
                merged.remove(key)
                merged[key] = exams
            }
            while (merged.size > MAX_CACHED_EXAM_ROUNDS) {
                val oldest = merged.keys.firstOrNull() ?: break
                merged.remove(oldest)
            }
            val effectiveRounds = rounds.ifEmpty { existing?.rounds.orEmpty() }
            val root = JSONObject()
                .put("userId", userId)
                .put("updatedAtMs", updatedAtMs)
                .put(
                    "rounds",
                    JSONArray().apply {
                        effectiveRounds.forEach { r ->
                            put(
                                JSONObject()
                                    .put("termCode", r.termCode)
                                    .put("termName", r.termName)
                                    .put("roundCode", r.roundCode)
                                    .put("roundName", r.roundName),
                            )
                        }
                    },
                )
                .put(
                    "examsByRound",
                    JSONObject().apply {
                        merged.forEach { (k, list) ->
                            put(
                                k,
                                JSONArray().apply {
                                    list.forEach { item ->
                                        put(
                                            JSONObject()
                                                .put("courseName", item.courseName)
                                                .put("timeText", item.timeText)
                                                .put("location", item.location)
                                                .put("seatNumber", item.seatNumber)
                                                .put("examMode", item.examMode),
                                        )
                                    }
                                },
                            )
                        }
                    },
                )
            prefs.edit().putString(KEY_XQE_EXAMS, root.toString()).apply()
        }
    }

    fun loadXqeExams(expectedUserId: String?): CachedXqeExams? {
        val raw = prefs.getString(KEY_XQE_EXAMS, null) ?: return null
        return runCatching {
            val root = JSONObject(raw)
            val userId = root.string("userId")
            if (userId.isBlank() || (!expectedUserId.isNullOrBlank() && userId != expectedUserId)) return null
            val rounds = root.optJSONArray("rounds")?.objects().orEmpty().mapNotNull { obj ->
                val tc = obj.string("termCode")
                val rc = obj.string("roundCode")
                if (tc.isBlank() || rc.isBlank()) null
                else XqeExamRound(tc, obj.string("termName"), rc, obj.string("roundName"))
            }
            val examsByRound = LinkedHashMap<String, List<XqeExamItem>>()
            root.optJSONObject("examsByRound")?.let { obj ->
                obj.keys().forEach { key ->
                    val list = obj.optJSONArray(key)?.objects().orEmpty().map { it ->
                        XqeExamItem(
                            courseName = it.string("courseName"),
                            timeText = it.string("timeText"),
                            location = it.string("location"),
                            seatNumber = it.string("seatNumber"),
                            examMode = it.string("examMode"),
                        )
                    }
                    examsByRound[key] = list
                }
            }
            if (rounds.isEmpty() && examsByRound.isEmpty()) return null
            CachedXqeExams(
                userId = userId,
                rounds = rounds,
                examsByRound = examsByRound,
                updatedAtMs = root.long("updatedAtMs"),
            )
        }.getOrNull()
    }

    fun saveXqeCalendar(
        userId: String,
        calendar: XqeSchoolCalendar,
        bellPeriods: List<XqeJwBellPeriod>?,
        updatedAtMs: Long = System.currentTimeMillis(),
    ) {
        if (userId.isBlank()) return
        runCatching {
            val existing = loadXqeCalendar(userId)
            val merged = LinkedHashMap<String, XqeSchoolCalendar>()
            existing?.calendars?.forEach { (k, v) -> merged[k] = v }
            if (calendar.termCode.isNotBlank()) {
                merged.remove(calendar.termCode)
                merged[calendar.termCode] = calendar
            }
            while (merged.size > MAX_CACHED_CALENDARS) {
                val oldest = merged.keys.firstOrNull() ?: break
                merged.remove(oldest)
            }
            val effectiveBells = bellPeriods?.takeIf { it.isNotEmpty() } ?: existing?.bellPeriods.orEmpty()
            val root = JSONObject()
                .put("userId", userId)
                .put("updatedAtMs", updatedAtMs)
                .put(
                    "calendars",
                    JSONObject().apply {
                        merged.forEach { (termCode, cal) ->
                            put(
                                termCode,
                                JSONObject()
                                    .put("termCode", cal.termCode)
                                    .put("remark", cal.remark)
                                    .put("headers", JSONArray(cal.headers))
                                    .put(
                                        "months",
                                        JSONArray().apply {
                                            cal.months.forEach { m ->
                                                put(
                                                    JSONObject()
                                                        .put("yearMonth", m.yearMonth)
                                                        .put(
                                                            "weeks",
                                                            JSONArray().apply {
                                                                m.weeks.forEach { w ->
                                                                    put(
                                                                        JSONObject()
                                                                            .put("weekNumber", w.weekNumber)
                                                                            .put("days", JSONArray(w.days)),
                                                                    )
                                                                }
                                                            },
                                                        ),
                                                )
                                            }
                                        },
                                    ),
                            )
                        }
                    },
                )
                .put(
                    "bellPeriods",
                    JSONArray().apply {
                        effectiveBells.forEach { p ->
                            put(
                                JSONObject()
                                    .put("code", p.code)
                                    .put("name", p.name)
                                    .put("timeRange", p.timeRange)
                                    .put("remark", p.remark),
                            )
                        }
                    },
                )
            prefs.edit().putString(KEY_XQE_CALENDAR, root.toString()).apply()
        }
    }

    fun loadXqeCalendar(expectedUserId: String?): CachedXqeCalendar? {
        val raw = prefs.getString(KEY_XQE_CALENDAR, null) ?: return null
        return runCatching {
            val root = JSONObject(raw)
            val userId = root.string("userId")
            if (userId.isBlank() || (!expectedUserId.isNullOrBlank() && userId != expectedUserId)) return null
            val calendars = LinkedHashMap<String, XqeSchoolCalendar>()
            root.optJSONObject("calendars")?.let { obj ->
                obj.keys().forEach { key ->
                    val row = obj.optJSONObject(key) ?: return@forEach
                    val headers = buildList {
                        val arr = row.optJSONArray("headers")
                        if (arr != null) for (i in 0 until arr.length()) add(arr.optString(i))
                    }
                    val months = row.optJSONArray("months")?.objects().orEmpty().map { m ->
                        val weeks = m.optJSONArray("weeks")?.objects().orEmpty().map { w ->
                            val days = buildList {
                                val arr = w.optJSONArray("days")
                                if (arr != null) for (i in 0 until arr.length()) add(arr.optString(i))
                            }
                            XqeCalendarWeekRow(w.string("weekNumber"), days)
                        }
                        XqeCalendarMonth(m.string("yearMonth"), weeks)
                    }
                    calendars[key] = XqeSchoolCalendar(
                        termCode = row.string("termCode", key),
                        headers = headers,
                        months = months,
                        remark = row.string("remark"),
                    )
                }
            }
            val bells = root.optJSONArray("bellPeriods")?.objects().orEmpty().map { p ->
                XqeJwBellPeriod(p.string("code"), p.string("name"), p.string("timeRange"), p.string("remark"))
            }
            if (calendars.isEmpty() && bells.isEmpty()) return null
            CachedXqeCalendar(
                userId = userId,
                calendars = calendars,
                bellPeriods = bells,
                updatedAtMs = root.long("updatedAtMs"),
            )
        }.getOrNull()
    }

    fun saveXqeFreeRooms(
        userId: String,
        buildings: List<XqeClassroomBuilding>,
        matrix: XqeBuildingFreeRoomsResult?,
        fallbackRooms: List<XqeFreeClassroom>?,
        updatedAtMs: Long = System.currentTimeMillis(),
    ) {
        if (userId.isBlank()) return
        runCatching {
            val existing = loadXqeFreeRooms(userId)
            val merged = LinkedHashMap<String, XqeBuildingFreeRoomsResult>()
            existing?.matrices?.forEach { (k, v) -> merged[k] = v }
            if (matrix != null && matrix.date.isNotBlank() && matrix.buildingCode.isNotBlank()) {
                val key = "${matrix.date}|${matrix.buildingCode}"
                merged.remove(key)
                merged[key] = matrix
            }
            while (merged.size > MAX_CACHED_FREE_ROOM_MATRICES) {
                val oldest = merged.keys.firstOrNull() ?: break
                merged.remove(oldest)
            }
            val effectiveBuildings = buildings.ifEmpty { existing?.buildings.orEmpty() }
            val effectiveFallback = fallbackRooms ?: existing?.fallbackRooms.orEmpty()
            val root = JSONObject()
                .put("userId", userId)
                .put("updatedAtMs", updatedAtMs)
                .put(
                    "buildings",
                    JSONArray().apply {
                        effectiveBuildings.forEach { b ->
                            put(
                                JSONObject()
                                    .put("code", b.code)
                                    .put("name", b.name)
                                    .put("campusCode", b.campusCode)
                                    .put("campusName", b.campusName),
                            )
                        }
                    },
                )
                .put(
                    "matrices",
                    JSONObject().apply {
                        merged.forEach { (k, m) ->
                            put(
                                k,
                                JSONObject()
                                    .put("date", m.date)
                                    .put("buildingCode", m.buildingCode)
                                    .put("maxPeriods", m.maxPeriods)
                                    .put(
                                        "rooms",
                                        JSONArray().apply {
                                            m.rooms.forEach { r ->
                                                put(
                                                    JSONObject()
                                                        .put("name", r.name)
                                                        .put("capacity", r.capacity ?: JSONObject.NULL)
                                                        .put("capacityText", r.capacityText)
                                                        .put("typeCode", r.typeCode)
                                                        .put("typeName", r.typeName)
                                                        .put("sfkx", r.periodStatuses.joinToString(",") { it.rawCode }),
                                                )
                                            }
                                        },
                                    ),
                            )
                        }
                    },
                )
                .put(
                    "fallbackRooms",
                    JSONArray().apply {
                        effectiveFallback.forEach { f ->
                            put(
                                JSONObject()
                                    .put("campus", f.campus)
                                    .put("building", f.building)
                                    .put("room", f.room)
                                    .put("capacity", f.capacity)
                                    .put("roomCode", f.roomCode),
                            )
                        }
                    },
                )
            prefs.edit().putString(KEY_XQE_FREE_ROOMS, root.toString()).apply()
        }
    }

    fun loadXqeFreeRooms(expectedUserId: String?): CachedXqeFreeRooms? {
        val raw = prefs.getString(KEY_XQE_FREE_ROOMS, null) ?: return null
        return runCatching {
            val root = JSONObject(raw)
            val userId = root.string("userId")
            if (userId.isBlank() || (!expectedUserId.isNullOrBlank() && userId != expectedUserId)) return null
            val buildings = root.optJSONArray("buildings")?.objects().orEmpty().mapNotNull { b ->
                val code = b.string("code")
                if (code.isBlank()) null
                else XqeClassroomBuilding(code, b.string("name"), b.string("campusCode"), b.string("campusName"))
            }
            val matrices = LinkedHashMap<String, XqeBuildingFreeRoomsResult>()
            root.optJSONObject("matrices")?.let { obj ->
                obj.keys().forEach { key ->
                    val row = obj.optJSONObject(key) ?: return@forEach
                    val rooms = row.optJSONArray("rooms")?.objects().orEmpty().map { r ->
                        val sfkx = r.string("sfkx")
                        val statuses = if (sfkx.isBlank()) emptyList() else sfkx.split(',').map(XqeSlotStatus::fromCode)
                        XqeClassroomSchedule(
                            name = r.string("name"),
                            capacity = if (r.isNull("capacity")) null else r.optInt("capacity"),
                            capacityText = r.string("capacityText"),
                            typeCode = r.string("typeCode"),
                            typeName = r.string("typeName"),
                            periodStatuses = statuses,
                        )
                    }
                    matrices[key] = XqeBuildingFreeRoomsResult(
                        date = row.string("date"),
                        buildingCode = row.string("buildingCode"),
                        maxPeriods = row.int("maxPeriods", 12).coerceAtLeast(1),
                        rooms = rooms,
                    )
                }
            }
            val fallback = root.optJSONArray("fallbackRooms")?.objects().orEmpty().map { f ->
                XqeFreeClassroom(f.string("campus"), f.string("building"), f.string("room"), f.string("capacity"), f.string("roomCode"))
            }
            if (buildings.isEmpty() && matrices.isEmpty() && fallback.isEmpty()) return null
            CachedXqeFreeRooms(
                userId = userId,
                buildings = buildings,
                matrices = matrices,
                fallbackRooms = fallback,
                updatedAtMs = root.long("updatedAtMs"),
            )
        }.getOrNull()
    }

    fun saveXqeTeacherWeek(
        userId: String,
        teacher: XqeTeacherRef,
        week: XqeWeek,
        updatedAtMs: Long = System.currentTimeMillis(),
    ) {
        if (userId.isBlank() || teacher.code.isBlank()) return
        runCatching {
            val existing = loadXqeTeacherWeeks(userId)
            val mergedWeeks = LinkedHashMap<String, XqeWeek>()
            existing?.weeks?.forEach { (k, v) -> mergedWeeks[k] = v }
            val key = "${teacher.code}|${week.termCode}|${week.week}"
            mergedWeeks.remove(key)
            mergedWeeks[key] = week
            while (mergedWeeks.size > MAX_CACHED_TEACHER_WEEKS) {
                val oldest = mergedWeeks.keys.firstOrNull() ?: break
                mergedWeeks.remove(oldest)
            }
            val recent = (listOf(teacher) + existing?.recentTeachers.orEmpty())
                .distinctBy { it.code }
                .take(MAX_CACHED_TEACHERS)
            val root = JSONObject()
                .put("userId", userId)
                .put("updatedAtMs", updatedAtMs)
                .put(
                    "recentTeachers",
                    JSONArray().apply {
                        recent.forEach { t ->
                            put(
                                JSONObject()
                                    .put("code", t.code)
                                    .put("name", t.name)
                                    .put("sampleCourses", JSONArray(t.sampleCourses)),
                            )
                        }
                    },
                )
                .put(
                    "weeks",
                    JSONObject().apply {
                        mergedWeeks.forEach { (k, w) -> put(k, encodeXqeWeek(w)) }
                    },
                )
            prefs.edit().putString(KEY_XQE_TEACHER_WEEKS, root.toString()).apply()
        }
    }

    fun loadXqeTeacherWeeks(expectedUserId: String?): CachedXqeTeacherWeeks? {
        val raw = prefs.getString(KEY_XQE_TEACHER_WEEKS, null) ?: return null
        return runCatching {
            val root = JSONObject(raw)
            val userId = root.string("userId")
            if (userId.isBlank() || (!expectedUserId.isNullOrBlank() && userId != expectedUserId)) return null
            val teachers = root.optJSONArray("recentTeachers")?.objects().orEmpty().mapNotNull { t ->
                val code = t.string("code")
                if (code.isBlank()) null
                else {
                    val courses = buildList {
                        val arr = t.optJSONArray("sampleCourses")
                        if (arr != null) for (i in 0 until arr.length()) add(arr.optString(i))
                    }
                    XqeTeacherRef(code = code, name = t.string("name"), sampleCourses = courses)
                }
            }
            val weeks = LinkedHashMap<String, XqeWeek>()
            root.optJSONObject("weeks")?.let { obj ->
                obj.keys().forEach { key ->
                    obj.optJSONObject(key)?.let(::decodeXqeWeek)?.let { weeks[key] = it }
                }
            }
            if (teachers.isEmpty() && weeks.isEmpty()) return null
            CachedXqeTeacherWeeks(
                userId = userId,
                recentTeachers = teachers,
                weeks = weeks,
                updatedAtMs = root.long("updatedAtMs"),
            )
        }.getOrNull()
    }

    // ---------------------------------------------------------------------
    // Library loans
    // ---------------------------------------------------------------------

    fun saveLibraryLoans(
        account: String,
        loans: List<LibraryLoan>,
        updatedAtMs: Long = System.currentTimeMillis(),
    ) {
        if (account.isBlank()) return
        runCatching {
            val root = JSONObject()
                .put("account", account)
                .put("updatedAtMs", updatedAtMs)
                .put(
                    "loans",
                    JSONArray().apply {
                        loans.forEach { loan ->
                            put(
                                JSONObject()
                                    .put("key", loan.key)
                                    .put("title", loan.title)
                                    .put("callNumber", loan.callNumber)
                                    .put("location", loan.location)
                                    .put("renewCount", loan.renewCount ?: -1)
                                    .put("borrowDate", loan.borrowDate)
                                    .put("dueDate", loan.dueDate)
                                    .put("overdueText", loan.overdueText)
                                    .put("renewable", false), // Offline snapshot cannot trigger renew
                            )
                        }
                    },
                )
            prefs.edit().putString(KEY_LIBRARY_LOANS, root.toString()).apply()
        }
    }

    fun loadLibraryLoans(expectedAccount: String?): CachedLibraryLoansSnapshot? {
        val raw = prefs.getString(KEY_LIBRARY_LOANS, null) ?: return null
        return runCatching {
            val root = JSONObject(raw)
            val account = root.string("account")
            if (account.isBlank()) return null
            if (!expectedAccount.isNullOrBlank() && account != expectedAccount) return null
            val loans = root.optJSONArray("loans")?.objects().orEmpty().map { obj ->
                val rc = obj.int("renewCount", -1)
                LibraryLoan(
                    key = obj.string("key"),
                    title = obj.string("title").ifBlank { "未命名图书" },
                    callNumber = obj.string("callNumber"),
                    location = obj.string("location"),
                    renewCount = if (rc >= 0) rc else null,
                    borrowDate = obj.string("borrowDate"),
                    dueDate = obj.string("dueDate"),
                    overdueText = obj.string("overdueText"),
                    renewable = false,
                    checkboxName = null,
                )
            }
            CachedLibraryLoansSnapshot(
                account = account,
                loans = loans,
                updatedAtMs = root.long("updatedAtMs"),
            )
        }.getOrNull()
    }

    fun saveLibraryHistory(
        account: String,
        history: List<LibraryHistoryItem>,
        updatedAtMs: Long = System.currentTimeMillis(),
    ) {
        if (account.isBlank()) return
        runCatching {
            val root = JSONObject()
                .put("account", account)
                .put("updatedAtMs", updatedAtMs)
                .put(
                    "history",
                    JSONArray().apply {
                        history.take(MAX_CACHED_BILLS).forEach { item ->
                            put(
                                JSONObject()
                                    .put("title", item.title)
                                    .put("callNumber", item.callNumber)
                                    .put("borrowDate", item.borrowDate)
                                    .put("returnDate", item.returnDate)
                                    .put("renewDate", item.renewDate)
                                    .put("currentlyBorrowed", item.currentlyBorrowed)
                                    .put("dueDate", item.dueDate)
                                    .put("renewCount", item.renewCount),
                            )
                        }
                    },
                )
            prefs.edit().putString(KEY_LIBRARY_HISTORY, root.toString()).apply()
        }
    }

    fun loadLibraryHistory(expectedAccount: String?): CachedLibraryHistorySnapshot? {
        val raw = prefs.getString(KEY_LIBRARY_HISTORY, null) ?: return null
        return runCatching {
            val root = JSONObject(raw)
            val account = root.string("account")
            if (account.isBlank()) return null
            if (!expectedAccount.isNullOrBlank() && account != expectedAccount) return null
            val items = root.optJSONArray("history")?.objects().orEmpty().map { obj ->
                LibraryHistoryItem(
                    title = obj.string("title").ifBlank { "未命名图书" },
                    callNumber = obj.string("callNumber"),
                    borrowDate = obj.string("borrowDate"),
                    returnDate = obj.string("returnDate"),
                    renewDate = obj.string("renewDate"),
                    currentlyBorrowed = obj.optBoolean("currentlyBorrowed", false),
                    dueDate = obj.string("dueDate"),
                    renewCount = obj.int("renewCount", 0),
                )
            }
            CachedLibraryHistorySnapshot(
                account = account,
                history = items,
                updatedAtMs = root.long("updatedAtMs"),
            )
        }.getOrNull()
    }

    fun clearLibraryLoans() {
        prefs.edit()
            .remove(KEY_LIBRARY_LOANS)
            .remove(KEY_LIBRARY_HISTORY)
            .apply()
    }

    // ---------------------------------------------------------------------
    // Spending analytics offline bill snapshots (Quzhi + YKT)
    // ---------------------------------------------------------------------

    fun saveQzxyBills(
        userId: String,
        projectBills: List<QzxyProjectBill>,
        updatedAtMs: Long = System.currentTimeMillis(),
    ) {
        if (userId.isBlank()) return
        runCatching {
            val array = JSONArray()
            projectBills.take(MAX_CACHED_BILLS).forEach { entry ->
                val b = entry.bill
                array.put(
                    JSONObject()
                        .put("projectId", entry.projectId)
                        .put("projectName", entry.projectName)
                        .put("orderId", b.orderId)
                        .put("orderNo", b.orderNo)
                        .put("consumeDate", b.consumeDate)
                        .put("amountYuan", b.amountYuan)
                        .put("description", b.description)
                        .put("deviceTypeName", b.deviceTypeName)
                        .put("deviceDescription", b.deviceDescription),
                )
            }
            val root = JSONObject()
                .put("userId", userId)
                .put("updatedAtMs", updatedAtMs)
                .put("bills", array)
            prefs.edit().putString(KEY_QZXY_BILLS, root.toString()).apply()
        }
    }

    fun loadQzxyBills(expectedUserId: String?): CachedQzxyBillsSnapshot? {
        val raw = prefs.getString(KEY_QZXY_BILLS, null) ?: return null
        return runCatching {
            val root = JSONObject(raw)
            val userId = root.string("userId")
            if (userId.isBlank()) return null
            if (!expectedUserId.isNullOrBlank() && userId != expectedUserId) return null
            val list = root.optJSONArray("bills")?.objects().orEmpty().map { obj ->
                QzxyProjectBill(
                    projectId = obj.string("projectId"),
                    projectName = obj.string("projectName"),
                    bill = QzxyBill(
                        orderId = obj.string("orderId"),
                        orderNo = obj.string("orderNo"),
                        consumeDate = obj.string("consumeDate"),
                        amountYuan = obj.double("amountYuan"),
                        description = obj.string("description"),
                        deviceTypeName = obj.string("deviceTypeName"),
                        deviceDescription = obj.string("deviceDescription"),
                    ),
                )
            }
            CachedQzxyBillsSnapshot(
                userId = userId,
                projectBills = list,
                updatedAtMs = root.long("updatedAtMs"),
            )
        }.getOrNull()
    }

    fun clearQzxyBills() {
        prefs.edit().remove(KEY_QZXY_BILLS).apply()
    }

    fun saveYktTrades(
        workNo: String,
        days: Int,
        total: Int,
        trades: List<YktTrade>,
        updatedAtMs: Long = System.currentTimeMillis(),
    ) {
        if (workNo.isBlank()) return
        runCatching {
            val array = JSONArray()
            trades.take(MAX_CACHED_BILLS).forEach { t ->
                array.put(
                    JSONObject()
                        .put("tradeNo", t.tradeNo)
                        .put("desc", t.desc)
                        .put("amountCents", t.amountCents)
                        .put("tradeTime", t.tradeTime)
                        .put("isRecharge", t.isRecharge ?: JSONObject.NULL)
                        .put("payWay", t.payWay ?: JSONObject.NULL)
                        .put("devName", t.devName)
                        .put("remark", t.remark)
                        .put("wallet0AfterCents", t.wallet0AfterCents ?: JSONObject.NULL),
                )
            }
            val root = JSONObject()
                .put("workNo", workNo)
                .put("days", days)
                .put("total", total)
                .put("updatedAtMs", updatedAtMs)
                .put("trades", array)
            prefs.edit().putString(KEY_YKT_TRADES, root.toString()).apply()
        }
    }

    fun loadYktTrades(expectedWorkNo: String?): CachedYktTradesSnapshot? {
        val raw = prefs.getString(KEY_YKT_TRADES, null) ?: return null
        return runCatching {
            val root = JSONObject(raw)
            val workNo = root.string("workNo")
            if (workNo.isBlank()) return null
            if (!expectedWorkNo.isNullOrBlank() && workNo != expectedWorkNo) return null
            val list = root.optJSONArray("trades")?.objects().orEmpty().map { obj ->
                YktTrade(
                    tradeNo = obj.string("tradeNo"),
                    desc = obj.string("desc"),
                    amountCents = obj.long("amountCents"),
                    tradeTime = obj.string("tradeTime"),
                    isRecharge = if (obj.isNull("isRecharge")) null else obj.optInt("isRecharge"),
                    payWay = if (obj.isNull("payWay")) null else obj.optInt("payWay"),
                    devName = obj.string("devName"),
                    remark = obj.string("remark"),
                    wallet0AfterCents = if (obj.isNull("wallet0AfterCents")) null else obj.optLong("wallet0AfterCents"),
                )
            }
            CachedYktTradesSnapshot(
                workNo = workNo,
                days = root.int("days", 30),
                total = root.int("total", list.size),
                trades = list,
                updatedAtMs = root.long("updatedAtMs"),
            )
        }.getOrNull()
    }

    fun clearYktTrades() {
        prefs.edit().remove(KEY_YKT_TRADES).apply()
    }

    private fun encodeQzxyWallet(w: QzxyWallet): JSONObject = JSONObject()
        .put("balance", w.balance)
        .put("basicMoney", w.basicMoney ?: JSONObject.NULL)
        .put("givenMoney", w.givenMoney ?: JSONObject.NULL)

    private fun decodeQzxyWallet(obj: JSONObject): QzxyWallet = QzxyWallet(
        balance = obj.double("balance"),
        basicMoney = if (obj.isNull("basicMoney")) null else obj.optDouble("basicMoney").takeIf { !it.isNaN() },
        givenMoney = if (obj.isNull("givenMoney")) null else obj.optDouble("givenMoney").takeIf { !it.isNaN() },
    )

    private fun encodeXqeWeek(week: XqeWeek): JSONObject = JSONObject()
        .put("termCode", week.termCode)
        .put("week", week.week)
        .put("firstMonday", week.firstMonday?.toString() ?: "")
        .put("maxWeek", week.maxWeek)
        .put(
            "days",
            JSONObject().apply {
                week.days.forEach { (weekday, courses) ->
                    put(
                        weekday.toString(),
                        JSONArray().apply {
                            courses.forEach { c ->
                                put(
                                    JSONObject()
                                        .put("id", c.id)
                                        .put("name", c.name)
                                        .put("teacher", c.teacher)
                                        .put("room", c.room)
                                        .put("weekday", c.weekday)
                                        .put("startSection", c.startSection)
                                        .put("endSection", c.endSection)
                                        .put("sectionsText", c.sectionsText)
                                        .put("startTime", c.startTime)
                                        .put("endTime", c.endTime)
                                        .put("weeksText", c.weeksText)
                                        .put("teachingClass", c.teachingClass)
                                        .put("courseCode", c.courseCode)
                                        .put("teacherCode", c.teacherCode)
                                        .put("studentCount", c.studentCount),
                                )
                            }
                        },
                    )
                }
            },
        )

    private fun decodeXqeWeek(obj: JSONObject): XqeWeek {
        val days = buildMap<Int, List<XqeCourse>> {
            val daysObj = obj.optJSONObject("days")
            for (day in 1..7) {
                val list = daysObj?.optJSONArray(day.toString())?.objects().orEmpty().map { c ->
                    XqeCourse(
                        id = c.string("id"),
                        name = c.string("name"),
                        teacher = c.string("teacher"),
                        room = c.string("room"),
                        weekday = c.int("weekday", day),
                        startSection = c.int("startSection", 1),
                        endSection = c.int("endSection", 1),
                        sectionsText = c.string("sectionsText"),
                        startTime = c.string("startTime"),
                        endTime = c.string("endTime"),
                        weeksText = c.string("weeksText"),
                        teachingClass = c.string("teachingClass"),
                        courseCode = c.string("courseCode"),
                        teacherCode = c.string("teacherCode"),
                        studentCount = c.string("studentCount"),
                    )
                }
                put(day, list)
            }
        }
        val firstMonday = obj.string("firstMonday").takeIf { it.isNotBlank() }?.let {
            runCatching { LocalDate.parse(it) }.getOrNull()
        }
        return XqeWeek(
            termCode = obj.string("termCode"),
            week = obj.int("week", 1),
            firstMonday = firstMonday,
            maxWeek = obj.int("maxWeek", 20).coerceAtLeast(1),
            days = days,
        )
    }

    fun saveDormLeave(
        account: String,
        leaveTypes: List<DormLeaveType>,
        campuses: List<DormCampusOption>,
        latestRecord: DormLeaveRecord?,
        records: List<DormLeaveRecord>,
        totalCount: Int,
        nowMs: Long = System.currentTimeMillis(),
    ) {
        val cleanAccount = account.trim()
        if (cleanAccount.isBlank()) return
        val root = JSONObject()
            .put("account", cleanAccount)
            .put("updatedAtMs", nowMs)
            .put("totalCount", totalCount.coerceAtLeast(records.size))
            .put(
                "leaveTypes",
                JSONArray().apply {
                    leaveTypes.forEach { t ->
                        put(
                            JSONObject()
                                .put("typeId", t.typeId)
                                .put("typeName", t.typeName)
                                .put("sort", t.sort),
                        )
                    }
                },
            )
            .put(
                "campuses",
                JSONArray().apply {
                    campuses.forEach { c ->
                        put(JSONObject().put("value", c.value).put("label", c.label))
                    }
                },
            )
            .put(
                "records",
                JSONArray().apply {
                    records.take(MAX_CACHED_DORM_RECORDS).forEach { r -> put(encodeDormRecord(r)) }
                },
            )
        if (latestRecord != null) {
            root.put("latestRecord", encodeDormRecord(latestRecord))
        }
        prefs.edit().putString(KEY_DORM_LEAVE, root.toString()).apply()
    }

    fun loadDormLeave(expectedAccount: String? = null): CachedDormLeaveSnapshot? = runCatching {
        val raw = prefs.getString(KEY_DORM_LEAVE, null) ?: return null
        val root = JSONObject(raw)
        val account = root.string("account")
        if (account.isBlank()) return null
        if (!expectedAccount.isNullOrBlank() && account != expectedAccount.trim()) return null
        val leaveTypes = root.optJSONArray("leaveTypes")?.objects().orEmpty().mapNotNull { obj ->
            val id = obj.string("typeId")
            val name = obj.string("typeName")
            if (id.isBlank() || name.isBlank()) null else DormLeaveType(typeId = id, typeName = name, sort = obj.int("sort", 0))
        }
        val campuses = root.optJSONArray("campuses")?.objects().orEmpty().mapNotNull { obj ->
            val v = obj.string("value")
            val l = obj.string("label")
            if (v.isBlank() || l.isBlank()) null else DormCampusOption(value = v, label = l)
        }
        val records = root.optJSONArray("records")?.objects().orEmpty().map(::decodeDormRecord)
        val latest = root.optJSONObject("latestRecord")?.let(::decodeDormRecord)
        CachedDormLeaveSnapshot(
            account = account,
            leaveTypes = leaveTypes,
            campuses = campuses,
            latestRecord = latest,
            records = records,
            totalCount = root.int("totalCount", records.size).coerceAtLeast(records.size),
            updatedAtMs = root.long("updatedAtMs"),
        )
    }.getOrNull()

    fun clearDormLeave() {
        prefs.edit().remove(KEY_DORM_LEAVE).apply()
    }

    private fun encodeDormRecord(r: DormLeaveRecord): JSONObject = JSONObject()
        .put("id", r.id)
        .put("flowId", r.flowId)
        .put("leavingId", r.leavingId)
        .put("leavingName", r.leavingName)
        .put("jobNo", r.jobNo)
        .put("typeId", r.typeId)
        .put("typeName", r.typeName)
        .put("beginTime", r.beginTime)
        .put("finishTime", r.finishTime)
        .put("leavingReason", r.leavingReason)
        .put("createTime", r.createTime)
        .put("campusName", r.campusName)
        .put("flowState", r.flowState)
        .put("authorityStatus", r.authorityStatus ?: JSONObject.NULL)
        .put("cancellationTime", r.cancellationTime)
        .put("guardConfirmTime", r.guardConfirmTime)
        .put("orgLeaderNames", r.orgLeaderNames)

    private fun decodeDormRecord(obj: JSONObject): DormLeaveRecord = DormLeaveRecord(
        id = obj.string("id"),
        flowId = obj.string("flowId"),
        leavingId = obj.string("leavingId"),
        leavingName = obj.string("leavingName"),
        jobNo = obj.string("jobNo"),
        typeId = obj.string("typeId"),
        typeName = obj.string("typeName"),
        beginTime = obj.string("beginTime"),
        finishTime = obj.string("finishTime"),
        leavingReason = obj.string("leavingReason"),
        createTime = obj.string("createTime"),
        campusName = obj.string("campusName"),
        flowState = obj.int("flowState", -1),
        authorityStatus = obj.intOrNull("authorityStatus"),
        cancellationTime = obj.string("cancellationTime"),
        guardConfirmTime = obj.string("guardConfirmTime"),
        orgLeaderNames = obj.string("orgLeaderNames"),
    )

    companion object {
        const val PREFS_NAME = "slu_offline_cache"
        private const val KEY_QZXY_WALLETS = "qzxy_wallets"
        private const val KEY_YKT_BALANCE = "ykt_balance"
        private const val KEY_XQE_TIMETABLE = "xqe_timetable"
        private const val KEY_XQE_TRAINING_PLAN = "xqe_training_plan"
        private const val KEY_XQE_GRADES = "xqe_grades"
        private const val KEY_XQE_EXAMS = "xqe_exams"
        private const val KEY_XQE_CALENDAR = "xqe_calendar"
        private const val KEY_XQE_FREE_ROOMS = "xqe_free_rooms"
        private const val KEY_XQE_TEACHER_WEEKS = "xqe_teacher_weeks"
        private const val KEY_LIBRARY_LOANS = "library_loans"
        private const val KEY_LIBRARY_HISTORY = "library_history"
        private const val KEY_QZXY_BILLS = "qzxy_bills"
        private const val KEY_YKT_TRADES = "ykt_trades"
        private const val KEY_DORM_LEAVE = "dorm_leave"
        private const val MAX_CACHED_WEEKS = 24
        private const val MAX_CACHED_BILLS = 300
        private const val MAX_CACHED_GRADE_BUCKETS = 16
        private const val MAX_CACHED_EXAM_ROUNDS = 12
        private const val MAX_CACHED_CALENDARS = 4
        private const val MAX_CACHED_FREE_ROOM_MATRICES = 12
        private const val MAX_CACHED_TEACHER_WEEKS = 24
        private const val MAX_CACHED_TEACHERS = 12
        private const val MAX_CACHED_DORM_RECORDS = 40
    }
}

private val CACHE_TIME_TODAY_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
private val CACHE_TIME_OTHER_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("MM-dd HH:mm")

fun formatCacheTimestamp(updatedAtMs: Long?): String {
    if (updatedAtMs == null || updatedAtMs <= 0L) return ""
    return runCatching {
        val zone = ZoneId.systemDefault()
        val dt = Instant.ofEpochMilli(updatedAtMs).atZone(zone)
        if (dt.toLocalDate() == LocalDate.now(zone)) {
            "今天 ${dt.format(CACHE_TIME_TODAY_FMT)}"
        } else {
            dt.format(CACHE_TIME_OTHER_FMT)
        }
    }.getOrDefault("")
}
