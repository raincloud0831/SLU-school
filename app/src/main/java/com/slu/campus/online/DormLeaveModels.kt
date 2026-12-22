package com.slu.campus.online

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter

object DormDefaults {
    const val BASE_URL = "https://sskq.ahzhuke.cn"
    const val LOGIN_REFERER = "https://sskq.ahzhuke.cn/portal/mobile/login?service=https://sskq.ahzhuke.cn:443/portal/"
    const val SERVICE_URL = "https://sskq.ahzhuke.cn:443/portal/"
    const val CLPCS_HUB_URL = "https://sskq.ahzhuke.cn/clpcs/h5/page/parentManage/inOutSchoolRecordManage?type=school&portal=true"
    const val CLPCS_APPLY_REFERER = "https://sskq.ahzhuke.cn/clpcs/h5/page/front/leavingManageNative/apply?mode=report"
    const val DFE_APP_ID = "ccdc1080-483a-11ec-afeb-716f041dd2f4"
    const val SCHOOL_NAME = "安徽三联学院"
    const val MAX_REASON_LENGTH = 50
    const val MAX_ADVANCE_DAYS = 30L
    const val USER_AGENT =
        "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
}

data class DormSession(
    val account: String,
    val userId: String = "",
    val personId: String = "",
    val personName: String = "",
    val orgId: String = "",
    val orgPathName: String = "",
    val campusId: String = "",
    val campusName: String = "",
    val schoolName: String = DormDefaults.SCHOOL_NAME,
) {
    /** Extract trailing class segment from Hikvision orgPathName (e.g. "三联学院/学生/.../2026级xxx班"). */
    val shortClassName: String
        get() = orgPathName
            .split("/")
            .map { it.trim() }
            .lastOrNull { it.isNotBlank() }
            .orEmpty()

    val effectivePersonId: String
        get() = personId.ifBlank { userId }.ifBlank { account }
}

data class DormLeaveType(
    val typeId: String,
    val typeName: String,
    val sort: Int = 0,
    val enable: Boolean = true,
    val isDel: Boolean = false,
)

data class DormCampusOption(
    val value: String,
    val label: String,
)

data class DormLeaveRecord(
    val id: String,
    val flowId: String = "",
    val leavingId: String = "",
    val leavingName: String = "",
    val jobNo: String = "",
    val typeId: String = "",
    val typeName: String = "",
    val beginTime: String = "",
    val finishTime: String = "",
    val leavingReason: String = "",
    val createTime: String = "",
    val campusName: String = "",
    val flowState: Int = -1,
    val authorityStatus: Int? = null,
    val cancellationTime: String = "",
    val guardConfirmTime: String = "",
    val orgLeaderNames: String = "",
) {
    /** Official clpcs H5 rule: cancel button visible when flowState == 0 or 1. */
    val canCancel: Boolean
        get() = id.isNotBlank() && (flowState == 0 || flowState == 1)

    /** Official clpcs H5 rule: request pass refresh available when approved and authorityStatus > 1. */
    val canRequestPass: Boolean
        get() = id.isNotBlank() && flowState == 1 && (authorityStatus ?: 0) > 1

    val statusLabel: String
        get() = when (flowState) {
            0 -> "审批中"
            1 -> "已通过"
            2 -> "未通过"
            3 -> "已销假"
            else -> "处理中"
        }

    val authorityLabel: String
        get() = when (authorityStatus) {
            1 -> "权限正常"
            2 -> "下发中"
            3 -> "下发失败"
            else -> ""
        }
}

data class DormLeavePageResult(
    val records: List<DormLeaveRecord>,
    val total: Int,
    val pageNo: Int,
    val totalPages: Int,
)

data class DormOverviewSnapshot(
    val session: DormSession,
    val leaveTypes: List<DormLeaveType>,
    val campuses: List<DormCampusOption>,
    val latestRecord: DormLeaveRecord?,
    val totalCount: Int,
)

data class DormApplyPayload(
    val leavingId: String,
    val typeId: String,
    val typeName: String,
    val beginTime: String,
    val finishTime: String,
    val campusId: String = "",
    val campusName: String = "",
    val leavingReason: String,
    val flowNeedApproval: Int = 1,
)

data class DormCaptchaChallenge(
    val base64Image: String,
    val verifyCodeId: String = "",
)

class DormCaptchaRequiredException(
    message: String,
    val challenge: DormCaptchaChallenge,
) : Exception(message)

data class DormDefaultTimeWindow(
    val startDate: String,
    val startTime: String,
    val endDate: String,
    val endTime: String,
)

object DormValidation {
    private val DATE_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd")
    private val TIME_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
    private val DATE_TIME_SEC_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")

    /**
     * Matches official clpcs native apply default window:
     * - <= 16:10 -> today 16:10 ~ 20:30
     * - 16:11..20:29 -> (now + 1 min) ~ 20:30
     * - >= 20:30 -> (now + 1 min) ~ 23:59
     */
    fun defaultTimeWindow(now: LocalDateTime = LocalDateTime.now()): DormDefaultTimeWindow {
        val dateStr = now.toLocalDate().format(DATE_FMT)
        val totalMin = now.hour * 60 + now.minute
        return if (totalMin <= 16 * 60 + 10) {
            DormDefaultTimeWindow(dateStr, "16:10", dateStr, "20:30")
        } else {
            val startMin = (totalMin + 1).coerceAtMost(23 * 60 + 59)
            val startTime = LocalTime.of(startMin / 60, startMin % 60).format(TIME_FMT)
            val endTime = if (startMin < 20 * 60 + 30) "20:30" else "23:59"
            DormDefaultTimeWindow(dateStr, startTime, dateStr, endTime)
        }
    }

    /** Formats date ("yyyy-MM-dd") and time ("HH:mm") into server-required "yyyy-MM-dd HH:mm:00". */
    fun formatDateTime(date: String, time: String): String {
        val cleanDate = date.trim()
        val cleanTime = time.trim()
        return if (cleanTime.count { it == ':' } == 1) {
            "$cleanDate $cleanTime:00"
        } else {
            "$cleanDate $cleanTime"
        }
    }

    /** Formats ISO or timestamp-like strings cleanly for UI display ("yyyy-MM-dd HH:mm"). */
    fun displayTime(raw: String): String {
        val clean = raw.trim()
        if (clean.isBlank()) return ""
        val normalized = clean.replace('T', ' ')
        return if (normalized.length >= 16) normalized.take(16) else normalized
    }

    /** Computes portal pwdLevel (1..4) compatible with Hikvision eportal login. */
    fun computePasswordLevel(password: String): Int {
        var kinds = 0
        if (password.any { it in 'a'..'z' }) kinds++
        if (password.any { it in 'A'..'Z' }) kinds++
        if (password.any { it.isDigit() }) kinds++
        if (password.any { !it.isLetterOrDigit() }) kinds++
        return when {
            password.length < 8 || kinds <= 1 -> 1
            kinds == 2 -> 2
            kinds == 3 -> 3
            else -> 4
        }
    }

    /**
     * Validates a leave/outing payload before submission. Returns null when valid,
     * or a clear Chinese validation error message otherwise.
     */
    fun validateApply(
        payload: DormApplyPayload,
        now: LocalDateTime = LocalDateTime.now(),
    ): String? {
        if (payload.leavingId.isBlank()) return "未能识别当前学生档案，请先刷新"
        if (payload.typeId.isBlank()) return "请选择报备 / 请假类型"
        val reason = payload.leavingReason.trim()
        if (reason.isBlank()) return "请输入外出 / 请假事由"
        if (reason.length > DormDefaults.MAX_REASON_LENGTH) {
            return "事由不能超过 ${DormDefaults.MAX_REASON_LENGTH} 个字"
        }
        val begin = runCatching { LocalDateTime.parse(payload.beginTime.trim(), DATE_TIME_SEC_FMT) }.getOrNull()
            ?: return "开始时间格式不正确（需为 YYYY-MM-DD HH:mm:00）"
        val finish = runCatching { LocalDateTime.parse(payload.finishTime.trim(), DATE_TIME_SEC_FMT) }.getOrNull()
            ?: return "结束时间格式不正确（需为 YYYY-MM-DD HH:mm:00）"
        if (begin.isBefore(now.minusSeconds(30))) {
            return "开始时间不能早于当前时间"
        }
        if (!finish.isAfter(begin)) {
            return "结束时间必须晚于开始时间"
        }
        val maxDate: LocalDate = now.toLocalDate().plusDays(DormDefaults.MAX_ADVANCE_DAYS)
        if (begin.toLocalDate().isAfter(maxDate) || finish.toLocalDate().isAfter(maxDate)) {
            return "仅支持申请未来 ${DormDefaults.MAX_ADVANCE_DAYS} 天内的报备"
        }
        return null
    }
}

interface DormLeaveRemote {
    suspend fun login(account: String, password: String, verifyCode: String? = null): DormSession
    suspend fun fetchCaptcha(account: String): DormCaptchaChallenge
    suspend fun fetchOverview(sessionHint: DormSession): DormOverviewSnapshot
    suspend fun fetchRecords(pageNo: Int = 1, pageSize: Int = 10, type: String = "1"): DormLeavePageResult
    suspend fun submitLeaveApply(payload: DormApplyPayload)
    suspend fun cancelLeave(recordId: String)
    suspend fun requestPass(recordId: String)
    fun clearSession()
}
