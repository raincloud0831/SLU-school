package com.slu.campus.online

import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.format.DateTimeFormatter

/**
 * Extended read-only models and defensive parsers for 安徽三联学院第二课堂 (win.9xueqi.com),
 * verified live against the school server via read-only inspection.
 */

data class SecondClassroomPlatformConfig(
    val hourUnit: Int = 2,
    val scoreUnit: String = "学分",
    val decimalPlaces: Int = 4,
    val schoolName: String = SecondClassroomDefaults.SCHOOL_NAME,
    val compulsoryName: String = "必修",
    val electiveName: String = "选修",
    val waysConvert: Int = 0,
    val rawJson: String = "",
)

data class SecondClassroomStatItem(
    val label: String,
    val value: Double,
    val url: String = "",
    val orderNo: Int = 0,
)

data class SecondClassroomScoreRecord(
    val name: String,
    val hours: Double,
    val classifyName: String = "",
    val time: String = "",
    val relationId: Long? = null,
    val sourceType: Int? = null,
)

data class SecondClassroomFilterOption(
    val id: String,
    val name: String,
    val des: String = "",
)

data class SecondClassroomActivityChoiceConfig(
    val sortOptions: List<SecondClassroomFilterOption> = emptyList(),
    val classifyOptions: List<SecondClassroomFilterOption> = emptyList(),
)

data class SecondClassroomActivityDetail(
    val id: Long,
    val name: String,
    val classifyName: String = "",
    val statusCode: Int? = null,
    val statusText: String = "",
    val hours: Double? = null,
    val definedHours: Double? = null,
    val startTime: String = "",
    val endTime: String = "",
    val enrollStartTime: String = "",
    val enrollEndTime: String = "",
    val address: String = "",
    val organizationName: String = "",
    val introduce: String = "",
    val joinMemberCount: Int = 0,
    val peopleLimit: Int = 0,
    val signAuditRequired: Boolean = false,
    val submitWorkRequired: Boolean = false,
    val courseName: String = "",
    val guidanceTeachers: List<String> = emptyList(),
    val notices: List<SecondClassroomAnnouncement> = emptyList(),
)

data class SecondClassroomAcademicYear(
    val id: String,
    val name: String,
    val startYear: Int? = null,
    val endYear: Int? = null,
)

data class SecondClassroomAssignRecord(
    val id: Long,
    val typeName: String = "",
    val projectName: String = "",
    val optionName: String = "",
    val classifyName: String = "",
    val activityClassifyName: String = "",
    val activityName: String = "",
    val identityName: String = "",
    val hours: Double? = null,
    val classHours: Double? = null,
    val time: String = "",
)

data class SecondClassroomDeclareProject(
    val id: Long,
    val name: String,
    val classifyName: String = "",
    val applyMembers: Int = 0,
    val optionsCount: Int = 0,
    val status: Int = 0,
    val closeApplyRemark: String = "",
)

data class SecondClassroomDeclareOption(
    val id: Long,
    val name: String,
    val hours: Double = 0.0,
    val planHours: Double? = null,
    val applyCount: Int = 0,
    val applyNumber: Int = 0,
)

data class SecondClassroomDeclareDetail(
    val id: Long,
    val name: String,
    val explains: String = "",
    val options: List<SecondClassroomDeclareOption> = emptyList(),
)

data class SecondClassroomOrgNature(
    val orgType: Int,
    val code: String,
    val name: String,
)

data class SecondClassroomOrgDetail(
    val id: Long,
    val name: String,
    val natureName: String = "",
    val affiliationName: String = "",
    val campusName: String = "",
    val chairmanName: String = "",
    val guiderName: String = "",
    val introduce: String = "",
    val memberCount: Int = 0,
    val activityCount: Int = 0,
    val energy: Double? = null,
    val foundTime: String = "",
    val isJoin: Boolean = false,
    val recentActivities: List<SecondClassroomActivity> = emptyList(),
)

data class EvaluateAuditStep(
    val auditUser: String,
    val auditStatus: Int,
    val auditRemark: String = "",
    val time: String = "",
) {
    val statusLabel: String
        get() = when (auditStatus) {
            0 -> "待流转"
            1 -> "待审核"
            2 -> "审批通过"
            3 -> "审批驳回"
            else -> "状态 $auditStatus"
        }
}

data class EvaluateApplyDetail(
    val id: Long,
    val projectId: Long,
    val optionId: Long = 0L,
    val projectName: String,
    val optionName: String = "",
    val classifyName: String = "",
    val explains: String = "",
    val hours: Double? = null,
    val scoreUnit: String = "学时",
    val status: Int = 0,
    val startTime: String = "",
    val endTime: String = "",
    val submitTime: String = "",
    val report: String = "",
    val auditRemark: String = "",
    val joinNumber: Int = 1,
    val relateActivityId: Long? = null,
    val relateActivityName: String = "",
    val attachments: List<EvaluateAttachment> = emptyList(),
    val auditSteps: List<EvaluateAuditStep> = emptyList(),
) {
    val statusLabel: String
        get() = when (status) {
            0 -> "已撤销"
            1 -> "待审核"
            2 -> "已通过"
            3 -> "已驳回"
            else -> "状态 $status"
        }

    val canEdit: Boolean get() = status == 1 || status == 3
    val canRepeal: Boolean get() = status == 1
    val canDelete: Boolean get() = status == 0 || status == 3
}

data class SecondClassroomFaqItem(
    val id: Long,
    val title: String,
    val answer: String,
    val typeName: String = "",
    val time: String = "",
)

data class SecondClassroomNoticeItem(
    val id: String,
    val title: String,
    val content: String = "",
    val time: String = "",
    val isRead: Boolean = true,
)

data class SecondClassroomTodoSummary(
    val totalPending: Int = 0,
    val waitingSignCount: Int = 0,
    val waitingSubmitWorkCount: Int = 0,
    val waitingReportCount: Int = 0,
    val waitingLeaveCount: Int = 0,
    val activityAuditCount: Int = 0,
    val projectAuditCount: Int = 0,
    val items: List<SecondClassroomNoticeItem> = emptyList(),
)

data class SecondClassroomDynamicPost(
    val id: Long,
    val authorName: String,
    val collegeName: String = "",
    val majorName: String = "",
    val topicName: String = "",
    val content: String = "",
    val likeCount: Int = 0,
    val commentCount: Int = 0,
    val time: String = "",
)

data class SecondClassroomCreditRecord(
    val id: String,
    val title: String,
    val changeText: String = "",
    val statusText: String = "",
    val time: String = "",
    val detail: String = "",
)

data class SecondClassroomClockTask(
    val id: String,
    val title: String,
    val statusText: String = "",
    val timeRange: String = "",
    val detail: String = "",
)

data class SecondClassroomSiteItem(
    val id: String,
    val name: String,
    val address: String = "",
    val capacity: String = "",
    val statusText: String = "",
)

data class SecondClassroomSpecialItem(
    val id: String,
    val title: String,
    val tag: String = "",
    val subtitle: String = "",
    val time: String = "",
)

/**
 * Payload for updating an existing comprehensive evaluation or award declaration (`update_3_0_1`).
 * Always guarded against live server submission by [SecondClassroomApi.allowLiveWriteSubmit].
 */
data class EvaluateUpdatePayload(
    val id: Long,
    val apply: EvaluateApplyPayload,
) {
    fun toOrderedMap(): Map<String, Any?> = linkedMapOf<String, Any?>("id" to id).apply {
        putAll(apply.toOrderedMap())
    }
}

/**
 * Draft attachment held by the declaration UI before submission.
 * Either references an already-uploaded OSS [uploaded] attachment, or a local device file [localUriString]
 * that will be uploaded to OSS via STS only after the user explicitly confirms submission.
 */
data class SecondClassroomDraftAttachment(
    val displayName: String,
    val sizeBytes: Long,
    val type: Int,
    val mimeType: String = "application/octet-stream",
    val localUriString: String? = null,
    val uploaded: EvaluateAttachment? = null,
) {
    val isLocalPendingUpload: Boolean get() = uploaded == null && !localUriString.isNullOrBlank()
}

/**
 * Local dry-run preview produced when a user triggers any guarded Second Classroom mutation in the UI.
 * Guarantees that zero write requests reach production school servers while validating exact wire format.
 */
data class SecondClassroomMutationPreview(
    val actionLabel: String,
    val endpointPath: String,
    val decodedPayloadJson: String,
    val wireBytes: Int,
    val safetyNote: String = "安全保护已生效：本次修改操作仅完成本地校验与协议编码预演，未向学校服务器发送任何写请求。",
)

private val DATETIME_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")

internal fun formatSecondClassroomDateTime(raw: Any?): String {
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
        Instant.ofEpochMilli(millis)
            .atZone(SecondClassroomDefaults.SHANGHAI_ZONE)
            .format(DATETIME_FMT)
    }.getOrDefault(num.toString())
}

fun parseSecondClassroomPlatformConfig(data: Any?): SecondClassroomPlatformConfig {
    val obj = data as? JSONObject ?: return SecondClassroomPlatformConfig(rawJson = data?.toString().orEmpty())
    val unit = obj.stringOrNull("hourUnitShow")?.takeIf { it.isNotBlank() }
        ?: if (obj.int("hourUnit", 2) == 2) "学分" else "学时"
    return SecondClassroomPlatformConfig(
        hourUnit = obj.int("hourUnit", 2),
        scoreUnit = unit,
        decimalPlaces = obj.int("decimalPlaces", 4),
        schoolName = obj.string("name", SecondClassroomDefaults.SCHOOL_NAME),
        compulsoryName = obj.string("compulsoryName", "必修"),
        electiveName = obj.string("electiveName", "选修"),
        waysConvert = obj.int("waysConvert", 0),
        rawJson = obj.toString(),
    )
}

fun parseSecondClassroomStatItems(array: JSONArray?): List<SecondClassroomStatItem> =
    array?.objects().orEmpty().mapNotNull { item ->
        val label = item.stringOrNull("stuDes") ?: item.stringOrNull("name") ?: return@mapNotNull null
        SecondClassroomStatItem(
            label = label,
            value = item.double("score", item.double("value", 0.0)),
            url = item.string("url"),
            orderNo = item.int("orderNo", 0),
        )
    }

fun parseSecondClassroomScoreRecords(array: JSONArray?, fallbackClassify: String = ""): List<SecondClassroomScoreRecord> =
    array?.objects().orEmpty().mapNotNull { item ->
        val name = item.stringOrNull("name") ?: item.stringOrNull("activityName") ?: item.stringOrNull("projectName")
            ?: return@mapNotNull null
        SecondClassroomScoreRecord(
            name = name,
            hours = item.double("hours", item.double("amount", item.double("signedAmount", 0.0))),
            classifyName = item.string("classifyName", fallbackClassify),
            time = formatSecondClassroomDateTime(item.opt("time") ?: item.opt("ctime")),
            relationId = item.longOrNull("relationId") ?: item.longOrNull("id"),
            sourceType = item.intOrNull("sourceType"),
        )
    }

fun parseSecondClassroomFilterOptions(data: Any?): List<SecondClassroomFilterOption> =
    data.asObjectList().mapNotNull { obj ->
        val id = obj.stringOrNull("id") ?: return@mapNotNull null
        val name = obj.stringOrNull("name") ?: return@mapNotNull null
        SecondClassroomFilterOption(
            id = id,
            name = name,
            des = obj.string("des"),
        )
    }

fun parseSecondClassroomActivityChoiceConfig(data: JSONObject?): SecondClassroomActivityChoiceConfig {
    if (data == null) return SecondClassroomActivityChoiceConfig()
    return SecondClassroomActivityChoiceConfig(
        sortOptions = parseSecondClassroomFilterOptions(data.optJSONArray("sortArray")),
        classifyOptions = parseSecondClassroomFilterOptions(data.optJSONArray("filterArray")),
    )
}

fun parseSecondClassroomActivityDetail(
    data: JSONObject?,
    notices: List<SecondClassroomAnnouncement> = emptyList(),
): SecondClassroomActivityDetail? {
    if (data == null) return null
    val id = data.longOrNull("id") ?: return null
    val name = data.stringOrNull("name") ?: return null
    val statusCode = data.intOrNull("activityStatus") ?: data.intOrNull("status")
    val teachers = data.optJSONArray("guidanceList")?.objects().orEmpty()
        .mapNotNull { it.stringOrNull("name")?.takeIf { n -> n.isNotBlank() } }
    return SecondClassroomActivityDetail(
        id = id,
        name = name,
        classifyName = data.string("classifyName"),
        statusCode = statusCode,
        statusText = data.string("statusName", mapSecondClassroomActivityStatus(statusCode)),
        hours = data.doubleOrNull("hours") ?: data.doubleOrNull("grantHours"),
        definedHours = data.doubleOrNull("definedHours"),
        startTime = formatSecondClassroomDateTime(data.opt("startTime")),
        endTime = formatSecondClassroomDateTime(data.opt("endTime")),
        enrollStartTime = formatSecondClassroomDateTime(data.opt("enrollStartTime")),
        enrollEndTime = formatSecondClassroomDateTime(data.opt("enrollEndTime")),
        address = data.string("address"),
        organizationName = data.string("organizationName", data.string("organizer")),
        introduce = data.string("introduce"),
        joinMemberCount = data.int("joinMemberCount", data.int("enrollCount", 0)),
        peopleLimit = data.int("peopleLimit", 0),
        signAuditRequired = data.int("signAudit", 0) == 1,
        submitWorkRequired = data.int("isSubmitWork", 0) == 1 || data.int("isPostHomework", 0) == 1,
        courseName = data.string("courseName").takeUnless { it == "暂无" }.orEmpty(),
        guidanceTeachers = teachers,
        notices = notices,
    )
}

fun parseSecondClassroomAcademicYears(data: Any?): List<SecondClassroomAcademicYear> =
    data.asObjectList().mapNotNull { obj ->
        val id = obj.stringOrNull("id") ?: return@mapNotNull null
        val name = obj.stringOrNull("name") ?: return@mapNotNull null
        SecondClassroomAcademicYear(
            id = id,
            name = name,
            startYear = obj.intOrNull("startYear"),
            endYear = obj.intOrNull("endYear"),
        )
    }

fun parseSecondClassroomAssignRecords(data: Any?): List<SecondClassroomAssignRecord> =
    data.asObjectList().mapIndexedNotNull { idx, obj ->
        val projectName = obj.stringOrNull("projectName")
            ?: obj.stringOrNull("optionName")
            ?: obj.stringOrNull("activityName")
            ?: return@mapIndexedNotNull null
        SecondClassroomAssignRecord(
            id = obj.long("id", idx.toLong()),
            typeName = obj.string("typeName"),
            projectName = projectName,
            optionName = obj.string("optionName"),
            classifyName = obj.string("classifyName"),
            activityClassifyName = obj.string("activityClassifyIdName"),
            activityName = obj.string("activityName"),
            identityName = obj.string("identityName"),
            hours = obj.doubleOrNull("hours"),
            classHours = obj.doubleOrNull("classHours"),
            time = formatSecondClassroomDateTime(obj.opt("ctime")),
        )
    }

fun parseSecondClassroomDeclareProjectsPage(data: Any?): SecondClassroomPage<SecondClassroomDeclareProject> =
    parseSecondClassroomPagePublic(data) { _, obj ->
        val id = obj.longOrNull("id") ?: return@parseSecondClassroomPagePublic null
        val name = obj.stringOrNull("name") ?: return@parseSecondClassroomPagePublic null
        SecondClassroomDeclareProject(
            id = id,
            name = name,
            classifyName = obj.string("classifyName"),
            applyMembers = obj.int("applyMembers"),
            optionsCount = obj.int("optionsCount"),
            status = obj.int("status"),
            closeApplyRemark = obj.string("closeApplyRemark"),
        )
    }

fun parseSecondClassroomDeclareDetail(data: JSONObject?): SecondClassroomDeclareDetail? {
    if (data == null) return null
    val id = data.longOrNull("id") ?: return null
    val name = data.stringOrNull("name") ?: return null
    val options = data.optJSONArray("optionList")?.objects().orEmpty().mapNotNull { opt ->
        val optId = opt.longOrNull("id") ?: return@mapNotNull null
        val optName = opt.stringOrNull("name") ?: return@mapNotNull null
        SecondClassroomDeclareOption(
            id = optId,
            name = optName,
            hours = opt.double("hours"),
            planHours = opt.doubleOrNull("planHours"),
            applyCount = opt.int("applyCount"),
            applyNumber = opt.int("applyNumber"),
        )
    }
    return SecondClassroomDeclareDetail(
        id = id,
        name = name,
        explains = data.string("explains"),
        options = options,
    )
}

fun parseSecondClassroomOrgNatures(data: Any?): List<SecondClassroomOrgNature> =
    data.asObjectList().mapNotNull { obj ->
        if (obj.boolOrNull("enabled") == false) return@mapNotNull null
        val name = obj.stringOrNull("name") ?: return@mapNotNull null
        SecondClassroomOrgNature(
            orgType = obj.int("orgType", 0),
            code = obj.string("code"),
            name = name,
        )
    }

fun parseSecondClassroomOrgDetail(
    data: JSONObject?,
    activities: List<SecondClassroomActivity> = emptyList(),
): SecondClassroomOrgDetail? {
    if (data == null) return null
    val id = data.longOrNull("id") ?: return null
    val name = data.stringOrNull("name") ?: return null
    return SecondClassroomOrgDetail(
        id = id,
        name = name,
        natureName = data.string("natureName"),
        affiliationName = data.string("affiliationName", data.string("collegeName")),
        campusName = data.string("campusName"),
        chairmanName = data.string("chairmanName"),
        guiderName = data.string("guiderName"),
        introduce = data.string("introduce"),
        memberCount = data.int("memberCount", data.optJSONArray("memberList")?.length() ?: 0),
        activityCount = data.int("activityCount", activities.size),
        energy = data.doubleOrNull("energy"),
        foundTime = formatSecondClassroomDateTime(data.opt("foundTime") ?: data.opt("ctime")),
        isJoin = data.int("isJoin", 0) == 1,
        recentActivities = activities,
    )
}

fun parseEvaluateApplyDetail(data: JSONObject?): EvaluateApplyDetail? {
    if (data == null) return null
    val id = data.longOrNull("id") ?: return null
    val projectObj = data.optJSONObject("project")
    val attachments = data.optJSONArray("attachment")?.objects().orEmpty().mapNotNull { att ->
        val url = att.stringOrNull("url") ?: return@mapNotNull null
        EvaluateAttachment(
            id = att.long("id"),
            url = url,
            name = att.string("name", "附件"),
            size = att.long("size"),
            type = att.int("type", 6),
        )
    }
    val auditSteps = projectObj?.optJSONArray("flowRecordList")?.objects().orEmpty().mapNotNull { step ->
        val user = step.stringOrNull("auditUser") ?: return@mapNotNull null
        EvaluateAuditStep(
            auditUser = user,
            auditStatus = step.int("auditStatus", 0),
            auditRemark = step.string("auditRemark"),
            time = formatSecondClassroomDateTime(step.opt("ltime") ?: step.opt("ctime")),
        )
    }
    val fallbackOptId = projectObj?.optJSONArray("optionList")?.optJSONObject(0)?.longOrNull("id") ?: 0L
    return EvaluateApplyDetail(
        id = id,
        projectId = data.long("projectId", projectObj?.long("id") ?: 0L),
        optionId = data.long("optionId", fallbackOptId),
        projectName = data.string("projectName", projectObj?.string("name").orEmpty()).ifBlank { "综合测评申报" },
        optionName = data.string("optionName"),
        classifyName = data.string("classifyName", projectObj?.string("classifyName").orEmpty()),
        explains = data.string("explains", projectObj?.string("explains").orEmpty()),
        hours = data.doubleOrNull("hours") ?: data.doubleOrNull("defaultHours"),
        scoreUnit = data.string("scoreUnit", "学时"),
        status = data.int("status", 0),
        startTime = formatSecondClassroomDateTime(data.opt("startTime")).substringBefore(" "),
        endTime = formatSecondClassroomDateTime(data.opt("endTime")).substringBefore(" "),
        submitTime = formatSecondClassroomDateTime(data.opt("ctime") ?: data.opt("ltime")),
        report = data.string("report"),
        auditRemark = data.string("auditRemark"),
        joinNumber = data.int("joinNumber", 1),
        relateActivityId = data.longOrNull("relateActivityId"),
        relateActivityName = data.string("relateActivityName"),
        attachments = attachments,
        auditSteps = auditSteps,
    )
}

fun parseSecondClassroomFaqPage(data: Any?): SecondClassroomPage<SecondClassroomFaqItem> =
    parseSecondClassroomPagePublic(data) { idx, obj ->
        val title = obj.stringOrNull("name") ?: obj.stringOrNull("title") ?: return@parseSecondClassroomPagePublic null
        SecondClassroomFaqItem(
            id = obj.long("id", idx.toLong()),
            title = title,
            answer = obj.string("answer", obj.string("content")),
            typeName = obj.string("typeName"),
            time = formatSecondClassroomDateTime(obj.opt("ctime")),
        )
    }

fun parseSecondClassroomNoticePage(data: Any?): SecondClassroomPage<SecondClassroomNoticeItem> =
    parseSecondClassroomPagePublic(data) { idx, obj ->
        val title = obj.stringOrNull("title") ?: obj.stringOrNull("name") ?: obj.stringOrNull("content")
            ?: return@parseSecondClassroomPagePublic null
        SecondClassroomNoticeItem(
            id = obj.stringOrNull("id") ?: "msg-$idx",
            title = title,
            content = obj.string("content", obj.string("remark")),
            time = formatSecondClassroomDateTime(obj.opt("ctime") ?: obj.opt("createTime")),
            isRead = obj.int("isRead", 1) == 1,
        )
    }

fun parseSecondClassroomTodoSummary(stats: JSONObject?, listData: Any?): SecondClassroomTodoSummary {
    var total = 0
    if (stats != null) {
        val keys = stats.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            total += stats.int(k, 0)
        }
    }
    val items = listData.asObjectList().mapIndexedNotNull { idx, obj ->
        val title = obj.stringOrNull("name") ?: obj.stringOrNull("title") ?: return@mapIndexedNotNull null
        SecondClassroomNoticeItem(
            id = obj.stringOrNull("id") ?: "todo-$idx",
            title = title,
            content = obj.string("remark", obj.string("statusName")),
            time = formatSecondClassroomDateTime(obj.opt("ctime") ?: obj.opt("startTime")),
            isRead = false,
        )
    }
    return SecondClassroomTodoSummary(
        totalPending = maxOf(total, items.size),
        waitingSignCount = stats?.int("waitingSignCount", 0) ?: 0,
        waitingSubmitWorkCount = stats?.int("waitingSubmitWorkCount", 0) ?: 0,
        waitingReportCount = stats?.int("waitingReportCount", 0) ?: 0,
        waitingLeaveCount = stats?.int("waitingLeaveCount", 0) ?: 0,
        activityAuditCount = stats?.int("activityAuditCount", 0) ?: 0,
        projectAuditCount = stats?.int("projectAuditCount", 0) ?: 0,
        items = items,
    )
}

fun parseSecondClassroomDynamicPage(data: Any?): SecondClassroomPage<SecondClassroomDynamicPost> =
    parseSecondClassroomPagePublic(data) { idx, obj ->
        val content = obj.string("content").trim()
        val topic = obj.string("topicName")
        if (content.isBlank() && topic.isBlank()) return@parseSecondClassroomPagePublic null
        val creator = obj.optJSONObject("createUser")
        SecondClassroomDynamicPost(
            id = obj.long("id", idx.toLong()),
            authorName = creator?.stringOrNull("name") ?: "校园同学",
            collegeName = creator?.string("collegeName").orEmpty(),
            majorName = creator?.string("majorName").orEmpty(),
            topicName = topic,
            content = content,
            likeCount = obj.int("likeCount", 0),
            commentCount = obj.int("commentCount", 0),
            time = formatSecondClassroomDateTime(obj.opt("ctime")),
        )
    }

fun parseSecondClassroomCreditRecordsPage(data: Any?): SecondClassroomPage<SecondClassroomCreditRecord> =
    parseSecondClassroomPagePublic(data) { idx, obj ->
        val title = obj.stringOrNull("activityName") ?: obj.stringOrNull("name") ?: obj.stringOrNull("title")
            ?: return@parseSecondClassroomPagePublic null
        SecondClassroomCreditRecord(
            id = obj.stringOrNull("id") ?: "cr-$idx",
            title = title,
            changeText = obj.string("credit", obj.string("score")),
            statusText = obj.string("statusName", obj.string("typeName")),
            time = formatSecondClassroomDateTime(obj.opt("ctime") ?: obj.opt("startTime")),
            detail = obj.string("remark", obj.string("reason")),
        )
    }

fun parseSecondClassroomClockTasks(data: Any?): List<SecondClassroomClockTask> =
    data.asObjectList().mapIndexedNotNull { idx, obj ->
        val title = obj.stringOrNull("name") ?: obj.stringOrNull("title") ?: return@mapIndexedNotNull null
        val start = formatSecondClassroomDateTime(obj.opt("startTime"))
        val end = formatSecondClassroomDateTime(obj.opt("endTime"))
        SecondClassroomClockTask(
            id = obj.stringOrNull("id") ?: "clock-$idx",
            title = title,
            statusText = obj.string("statusName"),
            timeRange = listOf(start, end).filter { it.isNotBlank() }.joinToString(" ~ "),
            detail = obj.string("address", obj.string("remark")),
        )
    }

fun parseSecondClassroomSitesPage(data: Any?): SecondClassroomPage<SecondClassroomSiteItem> =
    parseSecondClassroomPagePublic(data) { idx, obj ->
        val name = obj.stringOrNull("name") ?: obj.stringOrNull("siteName") ?: return@parseSecondClassroomPagePublic null
        SecondClassroomSiteItem(
            id = obj.stringOrNull("id") ?: "site-item-$idx",
            name = name,
            address = obj.string("address"),
            capacity = obj.string("peopleLimit", obj.string("capacity")),
            statusText = obj.string("statusName"),
        )
    }

fun parseSecondClassroomSpecialItems(data: Any?, defaultTag: String = ""): List<SecondClassroomSpecialItem> {
    val list = when (data) {
        is JSONObject -> (data.optJSONArray("list") ?: data.optJSONArray("records") ?: data.optJSONArray("rows"))
            ?.objects().orEmpty()
        else -> data.asObjectList()
    }
    return list.mapIndexedNotNull { idx, obj ->
        val title = obj.stringOrNull("name") ?: obj.stringOrNull("title") ?: obj.stringOrNull("studioName")
            ?: return@mapIndexedNotNull null
        SecondClassroomSpecialItem(
            id = obj.stringOrNull("id") ?: "sp-$idx",
            title = title,
            tag = obj.string("classifyName", obj.string("typeName", defaultTag)),
            subtitle = obj.string("introduce", obj.string("remark", obj.string("organizationName"))),
            time = formatSecondClassroomDateTime(obj.opt("startTime") ?: obj.opt("ctime")),
        )
    }
}

internal fun mapSecondClassroomActivityStatus(status: Int?): String = when (status) {
    1 -> "审核中"
    2 -> "已驳回"
    3 -> "未开始"
    4 -> "待报名"
    5 -> "报名中"
    6 -> "待开始"
    7 -> "进行中"
    8, 9, 10, 11 -> "进行中"
    12 -> "已结束"
    else -> status?.let { "状态 $it" }.orEmpty()
}

internal fun <T> parseSecondClassroomPagePublic(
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
