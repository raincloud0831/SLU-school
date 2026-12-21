package com.slu.campus.online

import org.json.JSONArray
import org.json.JSONObject
import java.math.BigDecimal
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

fun formatSecondClassroomTotalScore(value: Double): String =
    String.format(Locale.US, "%.3f", value)

fun formatSecondClassroomScore(value: Double): String =
    if (value == value.toLong().toDouble()) value.toLong().toString()
    else String.format(Locale.US, "%.3f", value).trimEnd('0').trimEnd('.')

object SecondClassroomDefaults {
    const val BASE_URL = "https://win.9xueqi.com/api/app/client/v1/"
    const val ORIGIN = "https://win.9xueqi.com"
    const val SCHOOL_ID = "10959"
    const val SCHOOL_NAME = "安徽三联学院"
    const val OSS_BUCKET = "gytx-2ketang"
    const val OSS_HOST = "gytx-2ketang.oss-cn-hangzhou.aliyuncs.com"
    const val MAX_ATTACHMENT_BYTES = 3L * 1024L * 1024L
    const val MAX_REPORT_LENGTH = 300
    val SHANGHAI_ZONE: ZoneId = ZoneId.of("Asia/Shanghai")
}

class SecondClassroomApiException(
    message: String,
    val code: Int? = null,
    val tokenExpired: Boolean = false,
) : Exception(message)

/**
 * Authenticated Second Classroom session persisted inside Keystore-backed [OnlineStore].
 * Passwords are NEVER stored.
 */
data class SecondClassroomSession(
    val token: String,
    val account: String,
    val schoolId: String = SecondClassroomDefaults.SCHOOL_ID,
    val schoolName: String = SecondClassroomDefaults.SCHOOL_NAME,
    val schoolShortName: String = "",
    val userId: String = "",
    val userName: String = "",
    val studentNo: String = "",
    val collegeName: String = "",
    val majorName: String = "",
    val className: String = "",
    val gradeName: String = "",
    val hasMobile: Boolean? = null,
)

data class SecondClassroomSchool(
    val id: String,
    val name: String,
    val shortName: String = "",
)

data class SecondClassroomPage<T>(
    val total: Int = 0,
    val pageNum: Int = 1,
    val pageSize: Int = 10,
    val list: List<T> = emptyList(),
) {
    val hasMore: Boolean get() = list.size < total
}

data class SecondClassroomModuleEntry(
    val id: Long = 0L,
    val name: String,
    val router: String,
    val icon: String = "",
    val unicon: String = "",
)

data class SecondClassroomModules(
    val tabBar: List<SecondClassroomModuleEntry> = emptyList(),
    val mine: List<SecondClassroomModuleEntry> = emptyList(),
    val schoolServiceTitle: String = "校园服务",
    val schoolServices: List<SecondClassroomModuleEntry> = emptyList(),
    val stuDataTitle: String = "数据提醒",
    val stuData: List<SecondClassroomStatItem> = emptyList(),
    val stuActivityTitle: String = "推荐活动",
    val stuActivities: List<SecondClassroomActivity> = emptyList(),
    val rawJson: String = "",
)

data class SecondClassroomBanner(
    val id: String,
    val title: String,
    val imageUrl: String,
    val linkUrl: String = "",
)

data class SecondClassroomAnnouncement(
    val id: String,
    val title: String,
    val content: String = "",
    val publishTime: String = "",
)

data class SecondClassroomReportPop(
    val hasPop: Boolean = false,
    val title: String = "",
    val content: String = "",
    val rawJson: String = "",
)

data class SecondClassroomWaysConvert(
    val id: String = "",
    val name: String = "",
    val description: String = "",
    val rawJson: String = "",
)

data class SecondClassroomAchievementTag(
    val name: String,
    val userValue: Double,
    val minHours: Double? = null,
    val schoolValue: Double? = null,
    val unit: String = "学时",
)

data class SecondClassroomAchievementDetail(
    val totalValue: Double? = null,
    val requiredValue: Double? = null,
    val unit: String = "学时",
    val userName: String = "",
    val studentNo: String = "",
    val tags: List<SecondClassroomAchievementTag> = emptyList(),
    val rawJson: String = "",
)

data class SecondClassroomRankItem(
    val rank: Int,
    val name: String,
    val college: String = "",
    val value: Double = 0.0,
    val unit: String = "学时",
)

data class SecondClassroomSelfRank(
    val rank: Int? = null,
    val totalCount: Int? = null,
    val value: Double? = null,
    val unit: String = "学时",
    val rawJson: String = "",
)

data class SecondClassroomClassifyScore(
    val name: String,
    val value: Double,
    val minValue: Double? = null,
    val unit: String = "学分",
    val classifyId: Long = 0L,
    val records: List<SecondClassroomScoreRecord> = emptyList(),
)

data class SecondClassroomTermScore(
    val termName: String,
    val value: Double,
    val count: Int? = null,
    val unit: String = "学分",
    val termNumber: Int? = null,
    val records: List<SecondClassroomScoreRecord> = emptyList(),
)

data class SecondClassroomActivity(
    val id: Long,
    val name: String,
    val classifyName: String = "",
    val statusText: String = "",
    val startTime: String = "",
    val endTime: String = "",
    val address: String = "",
    val hours: Double? = null,
    val scoreUnit: String = "学分",
    val organizationName: String = "",
    val classifySecondName: String = "",
    val grantHours: Double? = null,
    val enrollCount: Int = 0,
    val peopleLimit: Int = 0,
    val enrollStartTime: String = "",
    val enrollEndTime: String = "",
    val statusCode: Int? = null,
)

data class SecondClassroomRewardPenalty(
    val id: String,
    val title: String,
    val typeName: String = "",
    val time: String = "",
    val detail: String = "",
)

data class SecondClassroomExamItem(
    val id: String,
    val title: String,
    val statusText: String = "",
    val scoreText: String = "",
    val time: String = "",
)

data class SecondClassroomSiteApply(
    val id: String,
    val siteName: String,
    val statusText: String = "",
    val timeRange: String = "",
    val remark: String = "",
)

data class SecondClassroomOrgItem(
    val id: String,
    val name: String,
    val roleName: String = "",
    val memberCount: Int? = null,
    val statusText: String = "",
    val introduce: String = "",
    val energy: Double? = null,
    val isJoin: Boolean = false,
)

data class SecondClassroomCreditSummary(
    val score: String = "",
    val levelName: String = "",
    val records: List<String> = emptyList(),
    val creditValue: Double? = null,
    val faithUpdateTime: String = "",
    val blacklistText: String = "",
    val rawJson: String = "",
) {
    val effectiveLevel: String
        get() = levelName.ifBlank {
            val v = creditValue ?: score.toDoubleOrNull()
            when {
                v == null -> ""
                v >= 90.0 -> "信用极好"
                v >= 80.0 -> "信用良好"
                v >= 60.0 -> "信用正常"
                else -> "信用预警"
            }
        }
}

data class SecondClassroomModuleFlags(
    val historyActivity: Boolean = true,
    val interlocution: Boolean = true,
    val sport: Boolean = false,
    val coordination: Boolean = true,
)

// -------------------------------------------------------------------------
// M3: Comprehensive Evaluation (综合测评) models & local validation
// -------------------------------------------------------------------------

data class EvaluateProjectItem(
    val id: Long,
    val name: String,
    val classifyName: String = "",
    val applyMembers: Int = 0,
    val optionsCount: Int = 0,
    val status: Int = 0,
    val closeApplyRemark: String = "",
    val projectLimitType: Int? = null,
)

data class EvaluateRequestRecord(
    val id: Long,
    val projectName: String,
    val optionName: String = "",
    val classifyName: String = "",
    val hours: Double? = null,
    val optionHours: Double? = null,
    val scoreUnit: String = "学时",
    val status: Int = 0,
    val remark: String = "",
    val startTime: String = "",
    val endTime: String = "",
    val submitTime: String = "",
) {
    val statusLabel: String
        get() = when (status) {
            0 -> "已撤销"
            1 -> "待审核"
            2 -> "已通过"
            3 -> "已驳回"
            else -> "状态 $status"
        }
}

data class EvaluateOption(
    val id: Long,
    val name: String,
    val hours: Double = 0.0,
    val des: String = "学时",
    val classify: String = "",
    val awardsValid: Int? = null,
    val applyCount: Int = 0,
    val applyNumber: Int = 0,
) {
    val requiresJoinNumberStepper: Boolean get() = des.trim() == "综合测评"
}

data class EvaluateProjectDetail(
    val id: Long,
    val name: String,
    val explains: String = "",
    val optionList: List<EvaluateOption> = emptyList(),
)

data class EvaluateAttachment(
    val id: Long = 0L,
    val url: String,
    val name: String,
    val size: Long,
    val type: Int,
) {
    fun toOrderedMap(): Map<String, Any?> = linkedMapOf(
        "id" to id,
        "url" to url,
        "name" to name,
        "size" to size,
        "type" to type,
    )

    companion object {
        private val FORBIDDEN_EXTENSIONS = setOf("php", "html", "py", "js", "ts", "apk")

        fun isForbiddenFileName(fileName: String): Boolean {
            val ext = fileName.substringAfterLast('.', "").trim().lowercase(Locale.US)
            return ext in FORBIDDEN_EXTENSIONS
        }

        /** Maps attachment MIME/extension to platform `type` enum per REPORT §6.4. */
        fun inferType(fileName: String, mimeType: String? = null): Int {
            val ext = fileName.substringAfterLast('.', "").trim().lowercase(Locale.US)
            val mime = mimeType?.trim()?.lowercase(Locale.US).orEmpty()
            return when {
                ext in setOf("gif", "jpeg", "jpg", "png") || mime.startsWith("image/") -> 1
                ext in setOf("doc", "docx") || mime == "application/msword" ||
                    mime == "application/vnd.openxmlformats-officedocument.wordprocessingml.document" -> 3
                ext in setOf("xls", "xlsx") || mime.contains("spreadsheet") || mime == "application/vnd.ms-excel" -> 4
                ext == "pdf" || mime == "application/pdf" -> 5
                else -> 6
            }
        }

        fun formatIndexedName(index: Int, originalFileName: String): String =
            if (index > 0) "$index$originalFileName" else originalFileName
    }
}

/**
 * Comprehensive evaluation submission payload matching REPORT §6.3 and `submit_request_decoded.json`.
 * Preserves exact key order and explicit `relateActivityId: null` when unlinked.
 */
data class EvaluateApplyPayload(
    val projectId: Long,
    val optionId: Long,
    val startTime: Long,
    val relateActivityId: Long? = null,
    val relateActivityName: String = "",
    val endTime: Long,
    val report: String,
    val joinNumber: Int = 1,
    val urls: List<EvaluateAttachment>,
) {
    fun toOrderedMap(): Map<String, Any?> = linkedMapOf(
        "projectId" to projectId,
        "optionId" to optionId,
        "startTime" to startTime,
        "relateActivityId" to relateActivityId,
        "relateActivityName" to relateActivityName,
        "endTime" to endTime,
        "report" to report,
        "joinNumber" to joinNumber,
        "urls" to urls.map { it.toOrderedMap() },
    )

    companion object {
        /** Converts `YYYY-MM-DD` to Asia/Shanghai local midnight epoch ms (matches `new Date("YYYY/MM/DD").getTime()`). */
        fun dateToShanghaiEpochMs(date: LocalDate): Long =
            date.atStartOfDay(SecondClassroomDefaults.SHANGHAI_ZONE).toInstant().toEpochMilli()

        /**
         * Validates draft fields in exact REPORT §6.3 frontend order.
         * Returns user-facing error message or `null` when valid.
         */
        fun validateDraft(
            optionId: Long?,
            startDate: LocalDate?,
            endDate: LocalDate?,
            report: String,
            attachments: List<EvaluateAttachment>,
        ): String? = when {
            optionId == null || optionId <= 0L -> "请选择奖项名称"
            startDate == null -> "请选择项目开始日期"
            endDate == null -> "请选择项目结束日期"
            endDate.isBefore(startDate) -> "结束日期不能小于开始日期"
            report.trim().isEmpty() -> "请输入总结报告"
            report.length > SecondClassroomDefaults.MAX_REPORT_LENGTH ->
                "总结报告不能超过 ${SecondClassroomDefaults.MAX_REPORT_LENGTH} 字"
            attachments.isEmpty() -> "请上传证明材料"
            else -> null
        }
    }
}

/** Temporary Aliyun OSS STS credentials — MUST remain in memory only; never persist or log. */
data class AliyunStsCredentials(
    val accessKeyId: String,
    val accessKeySecret: String,
    val accessSecurityToken: String,
    val expiration: String = "",
)

data class EvaluateApplyResult(
    val id: Long? = null,
    val rawCode: Int = 0,
    val message: String = "",
)

// -------------------------------------------------------------------------
// Defensive JSON Parsers
// -------------------------------------------------------------------------

fun parseSecondClassroomSchools(data: Any?): List<SecondClassroomSchool> =
    data.asObjectList().mapNotNull { obj ->
        val id = obj.stringOrNull("id") ?: obj.stringOrNull("schoolId") ?: obj.stringOrNull("code") ?: return@mapNotNull null
        val name = obj.stringOrNull("name") ?: obj.stringOrNull("schoolName") ?: return@mapNotNull null
        SecondClassroomSchool(
            id = id,
            name = name,
            shortName = obj.string("shortName", obj.string("schoolShortName")),
        )
    }

fun parseSecondClassroomUserInfo(data: JSONObject?, current: SecondClassroomSession): SecondClassroomSession {
    if (data == null) return current
    val userObj = data.optJSONObject("user") ?: data
    val classObj = userObj.optJSONObject("classInfo")
        ?: userObj.optJSONObject("clazz")
        ?: data.optJSONObject("classInfo")
        ?: data.optJSONObject("clazz")
    val resolvedClassName = userObj.stringOrNull("className")
        ?: data.stringOrNull("className")
        ?: userObj.stringOrNull("klassName")
        ?: data.stringOrNull("klassName")
        ?: userObj.stringOrNull("classesName")
        ?: data.stringOrNull("classesName")
        ?: userObj.stringOrNull("class_name")
        ?: data.stringOrNull("class_name")
        ?: userObj.stringOrNull("bjmc")
        ?: data.stringOrNull("bjmc")
        ?: classObj?.stringOrNull("name")
        ?: classObj?.stringOrNull("className")
        ?: current.className
    return current.copy(
        schoolId = data.stringOrNull("schoolId") ?: userObj.stringOrNull("schoolId") ?: current.schoolId,
        schoolName = data.stringOrNull("schoolName") ?: userObj.stringOrNull("schoolName") ?: current.schoolName,
        schoolShortName = data.stringOrNull("schoolShortName") ?: userObj.stringOrNull("schoolShortName") ?: current.schoolShortName,
        userId = data.stringOrNull("id") ?: userObj.stringOrNull("id") ?: userObj.stringOrNull("userId") ?: current.userId,
        userName = userObj.stringOrNull("name") ?: userObj.stringOrNull("realName") ?: userObj.stringOrNull("userName") ?: current.userName,
        studentNo = userObj.stringOrNull("code") ?: userObj.stringOrNull("studentNo") ?: current.studentNo,
        collegeName = userObj.stringOrNull("collegeName") ?: userObj.stringOrNull("college") ?: current.collegeName,
        majorName = userObj.stringOrNull("majorName") ?: userObj.stringOrNull("major") ?: current.majorName,
        className = resolvedClassName,
        gradeName = userObj.stringOrNull("grade") ?: userObj.stringOrNull("gradeName") ?: current.gradeName,
    )
}

private fun parseModuleEntryList(array: JSONArray?): List<SecondClassroomModuleEntry> =
    array?.objects().orEmpty().mapNotNull { item ->
        val name = item.stringOrNull("name") ?: item.stringOrNull("title") ?: return@mapNotNull null
        SecondClassroomModuleEntry(
            id = item.long("id"),
            name = name,
            router = item.string("router", item.string("url")),
            icon = item.string("icon"),
            unicon = item.string("unicon"),
        )
    }

fun parseSecondClassroomModules(data: JSONObject?): SecondClassroomModules {
    if (data == null) return SecondClassroomModules()
    val schoolRestFul = data.optJSONObject("schoolRestFul")
    val stuDataObj = data.optJSONObject("stuData")
    val stuActObj = data.optJSONObject("stuActivity")
    return SecondClassroomModules(
        tabBar = parseModuleEntryList(data.optJSONArray("tabBar")),
        mine = parseModuleEntryList(data.optJSONArray("mine")),
        schoolServiceTitle = schoolRestFul?.stringOrNull("serviceName") ?: "校园服务",
        schoolServices = parseModuleEntryList(schoolRestFul?.optJSONArray("list")),
        stuDataTitle = stuDataObj?.stringOrNull("serviceName") ?: "数据提醒",
        stuData = parseSecondClassroomStatItems(stuDataObj?.optJSONArray("list")),
        stuActivityTitle = stuActObj?.stringOrNull("serviceName") ?: "推荐活动",
        stuActivities = parseSecondClassroomActivitiesPage(stuActObj?.optJSONArray("list")).list,
        rawJson = data.toString(),
    )
}

fun parseSecondClassroomBanners(data: Any?): List<SecondClassroomBanner> =
    data.asObjectList().mapIndexedNotNull { idx, obj ->
        val imageUrl = obj.stringOrNull("url") ?: obj.stringOrNull("imgUrl") ?: obj.stringOrNull("image") ?: ""
        val title = obj.stringOrNull("title") ?: obj.stringOrNull("name") ?: "校园公告"
        if (imageUrl.isBlank() && title.isBlank()) return@mapIndexedNotNull null
        SecondClassroomBanner(
            id = obj.stringOrNull("id") ?: "banner-$idx",
            title = title,
            imageUrl = imageUrl,
            linkUrl = obj.string("jumpUrl", obj.string("linkUrl")),
        )
    }

fun parseSecondClassroomAnnouncements(data: Any?): List<SecondClassroomAnnouncement> =
    data.asObjectList().mapIndexedNotNull { idx, obj ->
        val title = obj.stringOrNull("title") ?: obj.stringOrNull("name") ?: obj.stringOrNull("noticeTitle")
            ?: return@mapIndexedNotNull null
        SecondClassroomAnnouncement(
            id = obj.stringOrNull("id") ?: "notice-$idx",
            title = title,
            content = obj.string("content", obj.string("remark")),
            publishTime = formatPossibleTimestamp(obj.opt("ctime") ?: obj.opt("createTime") ?: obj.opt("publishTime")),
        )
    }

fun parseSecondClassroomReportPop(data: Any?): SecondClassroomReportPop {
    val obj = data as? JSONObject ?: return SecondClassroomReportPop(hasPop = false)
    val title = obj.stringOrNull("title") ?: obj.stringOrNull("name") ?: ""
    val content = obj.stringOrNull("content") ?: obj.stringOrNull("remark") ?: ""
    val hasPop = obj.length() > 0 && (title.isNotBlank() || content.isNotBlank())
    return SecondClassroomReportPop(hasPop = hasPop, title = title, content = content, rawJson = obj.toString())
}

fun parseSecondClassroomWaysConvert(data: Any?): List<SecondClassroomWaysConvert> =
    when (data) {
        is JSONArray -> data.objects().mapIndexedNotNull { idx, obj ->
            val name = obj.string("name", obj.string("title", obj.string("typeName")))
            val desc = obj.string("remark", obj.string("des", obj.string("convertRule")))
            if (name.isBlank() && desc.isBlank()) return@mapIndexedNotNull null
            SecondClassroomWaysConvert(
                id = obj.stringOrNull("id") ?: "$idx",
                name = name,
                description = desc,
                rawJson = obj.toString(),
            )
        }
        is JSONObject -> {
            val name = data.string("name", data.string("unitName"))
            val desc = data.string("remark", data.string("des"))
            if (name.isBlank() && desc.isBlank()) {
                emptyList()
            } else {
                listOf(
                    SecondClassroomWaysConvert(
                        id = data.stringOrNull("id") ?: "0",
                        name = name.ifBlank { "学分换算说明" },
                        description = desc,
                        rawJson = data.toString(),
                    ),
                )
            }
        }
        else -> emptyList()
    }

fun parseSecondClassroomAchievementDetail(data: JSONObject?): SecondClassroomAchievementDetail {
    if (data == null) return SecondClassroomAchievementDetail()
    val userObj = data.optJSONObject("user")
    val unit = data.stringOrNull("unit") ?: data.stringOrNull("scoreUnit") ?: "学分"
    val tags = data.optJSONArray("tags")?.objects().orEmpty().mapNotNull { tag ->
        val name = tag.stringOrNull("name") ?: tag.stringOrNull("classifyName") ?: return@mapNotNull null
        SecondClassroomAchievementTag(
            name = name,
            userValue = tag.double("userValue", tag.double("hours", tag.double("score", 0.0))),
            minHours = tag.doubleOrNull("minHours") ?: tag.doubleOrNull("requiredHours"),
            schoolValue = tag.doubleOrNull("schoolValue"),
            unit = tag.stringOrNull("unit") ?: unit,
        )
    }
    val explicitTotal = data.doubleOrNull("totalHours")
        ?: data.doubleOrNull("totalScore")
        ?: data.doubleOrNull("sumHours")
        ?: data.doubleOrNull("hours")
        ?: data.doubleOrNull("userHours")
        ?: userObj?.doubleOrNull("totalHours")
        ?: userObj?.doubleOrNull("totalScore")
        ?: userObj?.doubleOrNull("score")
        ?: userObj?.doubleOrNull("hours")
    val totalValue = explicitTotal ?: tags.takeIf { it.isNotEmpty() }?.fold(BigDecimal.ZERO) { acc, tag ->
        acc.add(BigDecimal.valueOf(tag.userValue))
    }?.toDouble()
    val requiredValue = data.doubleOrNull("minHours")
        ?: data.doubleOrNull("requiredHours")
        ?: userObj?.doubleOrNull("minHours")
        ?: tags.mapNotNull { it.minHours }.takeIf { it.isNotEmpty() }?.fold(BigDecimal.ZERO) { acc, v ->
            acc.add(BigDecimal.valueOf(v))
        }?.toDouble()
    return SecondClassroomAchievementDetail(
        totalValue = totalValue,
        requiredValue = requiredValue,
        unit = unit,
        userName = userObj?.stringOrNull("name") ?: data.string("userName"),
        studentNo = userObj?.stringOrNull("code") ?: data.string("code"),
        tags = tags,
        rawJson = data.toString(),
    )
}

fun parseSecondClassroomRankPage(data: Any?): SecondClassroomPage<SecondClassroomRankItem> =
    parseSecondClassroomPage(data) { idx, obj ->
        val name = obj.stringOrNull("name") ?: obj.stringOrNull("userName") ?: obj.stringOrNull("realName")
            ?: return@parseSecondClassroomPage null
        SecondClassroomRankItem(
            rank = obj.int("rank", obj.int("rownum", idx + 1)),
            name = name,
            college = obj.string("collegeName", obj.string("orgName")),
            value = obj.double("hours", obj.double("score", obj.double("value", 0.0))),
            unit = obj.string("unit", "学分"),
        )
    }

fun parseSecondClassroomSelfRank(data: JSONObject?): SecondClassroomSelfRank {
    if (data == null) return SecondClassroomSelfRank()
    return SecondClassroomSelfRank(
        rank = data.intOrNull("rank") ?: data.intOrNull("ranking") ?: data.intOrNull("rankNum") ?: data.intOrNull("rownum") ?: data.intOrNull("myRank"),
        totalCount = data.intOrNull("total") ?: data.intOrNull("totalCount") ?: data.intOrNull("peopleCount"),
        value = data.doubleOrNull("hours") ?: data.doubleOrNull("score") ?: data.doubleOrNull("value"),
        unit = data.string("unit", "学分"),
        rawJson = data.toString(),
    )
}

fun parseSecondClassroomClassifyScores(data: Any?): List<SecondClassroomClassifyScore> =
    data.asObjectList().mapNotNull { obj ->
        val name = obj.stringOrNull("classifyName") ?: obj.stringOrNull("name") ?: return@mapNotNull null
        val value = obj.doubleOrNull("classifyScore")
            ?: obj.doubleOrNull("classifyHours")
            ?: obj.doubleOrNull("hours")
            ?: obj.doubleOrNull("userValue")
            ?: obj.doubleOrNull("score")
            ?: 0.0
        val minVal = obj.doubleOrNull("minScore")?.takeIf { it > 0.0 }
            ?: obj.doubleOrNull("minHours")?.takeIf { it > 0.0 }
            ?: obj.doubleOrNull("requiredHours")?.takeIf { it > 0.0 }
        val records = parseSecondClassroomScoreRecords(obj.optJSONArray("hoursRecordList"), fallbackClassify = name)
        SecondClassroomClassifyScore(
            name = name,
            value = value,
            minValue = minVal,
            unit = obj.string("unit", "学分"),
            classifyId = obj.long("classifyId"),
            records = records,
        )
    }

fun parseSecondClassroomTermScores(data: Any?): List<SecondClassroomTermScore> =
    data.asObjectList().mapNotNull { obj ->
        val rawTerm = obj.stringOrNull("termName") ?: obj.stringOrNull("name") ?: obj.stringOrNull("term")
            ?: return@mapNotNull null
        val termNum = obj.intOrNull("termNumber")?.takeIf { it > 0 }
        val displayTerm = if (termNum != null && !rawTerm.contains("学期")) {
            "$rawTerm 第${termNum}学期"
        } else {
            rawTerm
        }
        val value = obj.doubleOrNull("termHours")
            ?: obj.doubleOrNull("hours")
            ?: obj.doubleOrNull("score")
            ?: obj.doubleOrNull("value")
            ?: 0.0
        val records = parseSecondClassroomScoreRecords(obj.optJSONArray("hoursRecordList"))
        val count = obj.intOrNull("count") ?: obj.intOrNull("activityCount") ?: records.size.takeIf { it > 0 }
        val unit = obj.stringOrNull("unit")
            ?: if (obj.intOrNull("termHoursUnit") == 1) "学时" else "学分"
        SecondClassroomTermScore(
            termName = displayTerm,
            value = value,
            count = count,
            unit = unit,
            termNumber = termNum,
            records = records,
        )
    }

fun parseSecondClassroomActivitiesPage(data: Any?): SecondClassroomPage<SecondClassroomActivity> =
    parseSecondClassroomPage(data) { idx, obj ->
        val name = obj.stringOrNull("name") ?: obj.stringOrNull("activityName") ?: obj.stringOrNull("title")
            ?: return@parseSecondClassroomPage null
        val statusCode = obj.intOrNull("activityStatus") ?: obj.intOrNull("status")
        SecondClassroomActivity(
            id = obj.long("id", idx.toLong()),
            name = name,
            classifyName = obj.string("classifyName", obj.string("classify")),
            statusText = obj.string("statusName", obj.string("statusText", mapSecondClassroomActivityStatus(statusCode))),
            startTime = formatSecondClassroomDateTime(obj.opt("startTime") ?: obj.opt("beginTime")),
            endTime = formatSecondClassroomDateTime(obj.opt("endTime")),
            address = obj.string("address", obj.string("siteName")),
            hours = obj.doubleOrNull("hours") ?: obj.doubleOrNull("score"),
            scoreUnit = obj.string("scoreUnit", obj.string("unit", "学分")),
            organizationName = obj.string("organizationName"),
            classifySecondName = obj.string("classifySecondName"),
            grantHours = obj.doubleOrNull("grantHours"),
            enrollCount = obj.int("enrollCount", obj.int("joinMemberCount", 0)),
            peopleLimit = obj.int("peopleLimit", 0),
            enrollStartTime = formatSecondClassroomDateTime(obj.opt("enrollStartTime")),
            enrollEndTime = formatSecondClassroomDateTime(obj.opt("enrollEndTime")),
            statusCode = statusCode,
        )
    }

fun parseSecondClassroomRewardsPenalties(data: Any?): List<SecondClassroomRewardPenalty> =
    data.asObjectList().mapIndexedNotNull { idx, obj ->
        val title = obj.stringOrNull("title") ?: obj.stringOrNull("name") ?: obj.stringOrNull("reason")
            ?: return@mapIndexedNotNull null
        SecondClassroomRewardPenalty(
            id = obj.stringOrNull("id") ?: "rp-$idx",
            title = title,
            typeName = obj.string("typeName", obj.string("type")),
            time = formatPossibleTimestamp(obj.opt("ctime") ?: obj.opt("time") ?: obj.opt("createTime")),
            detail = obj.string("remark", obj.string("content")),
        )
    }

fun parseSecondClassroomExaminationsPage(data: Any?): SecondClassroomPage<SecondClassroomExamItem> =
    parseSecondClassroomPage(data) { idx, obj ->
        val title = obj.stringOrNull("title") ?: obj.stringOrNull("name") ?: obj.stringOrNull("examName")
            ?: return@parseSecondClassroomPage null
        SecondClassroomExamItem(
            id = obj.stringOrNull("id") ?: "exam-$idx",
            title = title,
            statusText = obj.string("statusName", obj.string("status")),
            scoreText = obj.string("score", obj.string("userScore")),
            time = formatPossibleTimestamp(obj.opt("ctime") ?: obj.opt("startTime") ?: obj.opt("submitTime")),
        )
    }

fun parseSecondClassroomSiteAppliesPage(data: Any?): SecondClassroomPage<SecondClassroomSiteApply> =
    parseSecondClassroomPage(data) { idx, obj ->
        val name = obj.stringOrNull("siteName") ?: obj.stringOrNull("name") ?: obj.stringOrNull("title")
            ?: return@parseSecondClassroomPage null
        val start = formatPossibleTimestamp(obj.opt("startTime"))
        val end = formatPossibleTimestamp(obj.opt("endTime"))
        SecondClassroomSiteApply(
            id = obj.stringOrNull("id") ?: "site-$idx",
            siteName = name,
            statusText = obj.string("statusName", obj.string("status")),
            timeRange = listOf(start, end).filter { it.isNotBlank() }.joinToString(" ~ "),
            remark = obj.string("remark", obj.string("reason")),
        )
    }

fun parseSecondClassroomOrgsPage(data: Any?): SecondClassroomPage<SecondClassroomOrgItem> =
    parseSecondClassroomPage(data) { idx, obj ->
        val name = obj.stringOrNull("name") ?: obj.stringOrNull("organizationName") ?: obj.stringOrNull("orgName")
            ?: return@parseSecondClassroomPage null
        SecondClassroomOrgItem(
            id = obj.stringOrNull("id") ?: "org-$idx",
            name = name,
            roleName = obj.string("roleName", obj.string("identityName")),
            memberCount = obj.intOrNull("memberCount") ?: obj.intOrNull("peopleCount"),
            statusText = obj.string("statusName"),
            introduce = obj.string("introduce"),
            energy = obj.doubleOrNull("energy"),
            isJoin = obj.int("isJoin", 0) == 1,
        )
    }

fun parseSecondClassroomModuleFlags(data: JSONObject?): SecondClassroomModuleFlags {
    if (data == null) return SecondClassroomModuleFlags()
    return SecondClassroomModuleFlags(
        historyActivity = data.bool("historyActivity", true),
        interlocution = data.bool("interlocution", true),
        sport = data.bool("sport", false),
        coordination = data.bool("coordination", true),
    )
}

fun parseEvaluateProjectsPage(data: Any?): SecondClassroomPage<EvaluateProjectItem> =
    parseSecondClassroomPage(data) { _, obj ->
        val id = obj.longOrNull("id") ?: return@parseSecondClassroomPage null
        val name = obj.stringOrNull("name") ?: return@parseSecondClassroomPage null
        EvaluateProjectItem(
            id = id,
            name = name,
            classifyName = obj.string("classifyName"),
            applyMembers = obj.int("applyMembers"),
            optionsCount = obj.int("optionsCount"),
            status = obj.int("status"),
            closeApplyRemark = obj.string("closeApplyRemark"),
            projectLimitType = obj.intOrNull("projectLimitType"),
        )
    }

fun parseEvaluateRequestsPage(data: Any?): SecondClassroomPage<EvaluateRequestRecord> =
    parseSecondClassroomPage(data) { _, obj ->
        val id = obj.longOrNull("id") ?: return@parseSecondClassroomPage null
        val projectName = obj.stringOrNull("projectName") ?: obj.stringOrNull("name") ?: "综合测评申报"
        EvaluateRequestRecord(
            id = id,
            projectName = projectName,
            optionName = obj.string("optionName"),
            classifyName = obj.string("classifyName"),
            hours = obj.doubleOrNull("hours"),
            optionHours = obj.doubleOrNull("optionHours"),
            scoreUnit = obj.string("scoreUnit", "学时"),
            status = obj.int("status"),
            remark = obj.string("remark"),
            startTime = formatPossibleTimestamp(obj.opt("startTime")),
            endTime = formatPossibleTimestamp(obj.opt("endTime")),
            submitTime = formatPossibleTimestamp(obj.opt("ltime") ?: obj.opt("ctime")),
        )
    }

fun parseEvaluateProjectDetail(data: JSONObject?): EvaluateProjectDetail? {
    if (data == null) return null
    val id = data.longOrNull("id") ?: return null
    val name = data.stringOrNull("name") ?: return null
    val options = data.optJSONArray("optionList")?.objects().orEmpty().mapNotNull { item ->
        val optId = item.longOrNull("id") ?: return@mapNotNull null
        val optName = item.stringOrNull("name") ?: return@mapNotNull null
        EvaluateOption(
            id = optId,
            name = optName,
            hours = item.double("hours"),
            des = item.string("des", "学时"),
            classify = item.string("classify"),
            awardsValid = item.intOrNull("awardsValid"),
            applyCount = item.int("applyCount"),
            applyNumber = item.int("applyNumber"),
        )
    }
    return EvaluateProjectDetail(
        id = id,
        name = name,
        explains = data.string("explains"),
        optionList = options,
    )
}

fun parseAliyunStsCredentials(data: JSONObject?): AliyunStsCredentials? {
    if (data == null) return null
    val keyId = data.stringOrNull("accessKeyId") ?: return null
    val keySecret = data.stringOrNull("accessKeySecret") ?: return null
    val secToken = data.stringOrNull("accessSecurityToken") ?: return null
    return AliyunStsCredentials(
        accessKeyId = keyId,
        accessKeySecret = keySecret,
        accessSecurityToken = secToken,
        expiration = data.string("expiration"),
    )
}

private fun <T> parseSecondClassroomPage(
    data: Any?,
    mapper: (Int, JSONObject) -> T?,
): SecondClassroomPage<T> {
    if (data is JSONObject) {
        val items = (data.optJSONArray("list") ?: data.optJSONArray("records") ?: data.optJSONArray("rows"))
            ?.objects().orEmpty()
            .mapIndexedNotNull(mapper)
        return SecondClassroomPage(
            total = data.int("total", items.size),
            pageNum = data.int("pageNum", 1),
            pageSize = data.int("pageSize", 10),
            list = items,
        )
    }
    val items = data.asObjectList().mapIndexedNotNull(mapper)
    return SecondClassroomPage(total = items.size, pageNum = 1, pageSize = maxOf(items.size, 10), list = items)
}

private fun mapActivityStatus(status: Int?): String = when (status) {
    1 -> "未开始"
    2 -> "报名中"
    3 -> "待开始"
    4 -> "进行中"
    5 -> "已结束"
    else -> status?.let { "状态 $it" }.orEmpty()
}

private fun formatPossibleTimestamp(raw: Any?): String {
    if (raw == null || raw == JSONObject.NULL) return ""
    val num = when (raw) {
        is Number -> raw.toLong()
        is String -> {
            val trimmed = raw.trim()
            if (trimmed.isEmpty() || trimmed.equals("null", ignoreCase = true)) return ""
            trimmed.toLongOrNull() ?: return trimmed
        }
        else -> return raw.toString()
    }
    if (num <= 0L) return ""
    val millis = if (num < 10_000_000_000L) num * 1000L else num
    return runCatching {
        java.time.Instant.ofEpochMilli(millis)
            .atZone(SecondClassroomDefaults.SHANGHAI_ZONE)
            .toLocalDate()
            .toString()
    }.getOrDefault(num.toString())
}
