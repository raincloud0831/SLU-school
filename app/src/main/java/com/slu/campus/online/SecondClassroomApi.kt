package com.slu.campus.online

import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.net.URLEncoder

/**
 * Network contract for 安徽三联学院第二课堂 (win.9xueqi.com).
 * Completely separate from Xiqueer/Qzxy/YKT/Library sessions and signers.
 */
interface SecondClassroomRemote {
    suspend fun loginBanner(schoolId: String = SecondClassroomDefaults.SCHOOL_ID): String?
    suspend fun searchSchools(name: String): List<SecondClassroomSchool>
    suspend fun login(schoolCode: String, account: String, rawPassword: String): String
    suspend fun myInfo(token: String, current: SecondClassroomSession): SecondClassroomSession
    suspend fun myInfoMine(token: String, current: SecondClassroomSession): SecondClassroomSession
    suspend fun getUserId(token: String): String?
    suspend fun hasMobile(token: String): Boolean?
    suspend fun userModules(token: String): SecondClassroomModules
    suspend fun decimal(token: String): String
    suspend fun platformConfig(token: String): SecondClassroomPlatformConfig = SecondClassroomPlatformConfig()
    suspend fun unreadNoticeCount(token: String): Int
    suspend fun dynamicUnreadCount(token: String): Int
    suspend fun banners(token: String): List<SecondClassroomBanner>
    suspend fun announcements(token: String): List<SecondClassroomAnnouncement>
    suspend fun finalReportPop(token: String): SecondClassroomReportPop
    suspend fun waysConvert(token: String): List<SecondClassroomWaysConvert>
    suspend fun homeActivities(token: String, pageNum: Int = 1, pageSize: Int = 10): SecondClassroomPage<SecondClassroomActivity>
    suspend fun myActivities(token: String, pageNum: Int = 1, pageSize: Int = 10): SecondClassroomPage<SecondClassroomActivity>
    suspend fun achievementDetail(token: String): SecondClassroomAchievementDetail
    suspend fun achievementRank(token: String, pageNum: Int = 1, pageSize: Int = 10, level: Int = 10): SecondClassroomPage<SecondClassroomRankItem>
    suspend fun achievementSelfRank(token: String, level: Int = 10): SecondClassroomSelfRank
    suspend fun achievementByClassify(token: String): List<SecondClassroomClassifyScore>
    suspend fun achievementByTerm(token: String): List<SecondClassroomTermScore>
    suspend fun rewardsPenalties(token: String, userId: String): List<SecondClassroomRewardPenalty>
    suspend fun moduleFlags(token: String): SecondClassroomModuleFlags
    suspend fun myOrganizations(token: String, pageNum: Int = 1, pageSize: Int = 10): SecondClassroomPage<SecondClassroomOrgItem>
    suspend fun myCreatedOrganizations(token: String, pageNum: Int = 1, pageSize: Int = 10): SecondClassroomPage<SecondClassroomOrgItem>
    suspend fun myExaminations(token: String, pageNum: Int = 1, pageSize: Int = 10): SecondClassroomPage<SecondClassroomExamItem>
    suspend fun homeExaminations(token: String, pageNum: Int = 1, pageSize: Int = 50): SecondClassroomPage<SecondClassroomExamItem>
    suspend fun mySiteApplies(token: String, pageNum: Int = 1, pageSize: Int = 10): SecondClassroomPage<SecondClassroomSiteApply>
    suspend fun creditUserDetail(token: String): SecondClassroomCreditSummary

    // M3: Comprehensive Evaluation (read-only + guarded STS/OSS/submit)
    suspend fun evaluateProjects(
        token: String,
        search: String = "",
        classifyId: String = "",
        pageNum: Int = 1,
        pageSize: Int = 10,
    ): SecondClassroomPage<EvaluateProjectItem>

    suspend fun evaluateRequests(
        token: String,
        search: String = "",
        classifyId: String = "",
        pageNum: Int = 1,
        pageSize: Int = 10,
    ): SecondClassroomPage<EvaluateRequestRecord>

    suspend fun evaluateProjectDetail(token: String, projectId: Long): EvaluateProjectDetail
    suspend fun searchRelateActivities(token: String, keyword: String): List<SecondClassroomActivity>
    suspend fun assumeOssRole(token: String): AliyunStsCredentials

    /**
     * Uploads an attachment directly to OSS using in-memory STS credentials.
     * Guarded against unintended live uploads unless explicitly enabled.
     */
    suspend fun uploadAttachmentToOss(
        sts: AliyunStsCredentials,
        fileName: String,
        mimeType: String,
        bytes: ByteArray,
        timestampMs: Long = System.currentTimeMillis(),
    ): String

    /**
     * Submits `POST evaluate/project/apply/add_3_0_1` with the exact wire format.
     * Guarded by [SecondClassroomApi.allowLiveWriteSubmit] (false by default for production host).
     */
    suspend fun submitEvaluateApply(token: String, payload: EvaluateApplyPayload): EvaluateApplyResult

    // Guarded write / mutation endpoints (all blocked against production hosts unless explicitly opted in)
    suspend fun updateEvaluateApply(token: String, payload: EvaluateUpdatePayload): EvaluateApplyResult =
        throw SecondClassroomApiException("安全保护：默认禁止修改申报", code = SecondClassroomApi.WRITE_BLOCKED_CODE)
    suspend fun repealEvaluateApply(token: String, applyId: Long): EvaluateApplyResult =
        throw SecondClassroomApiException("安全保护：默认禁止撤销申报", code = SecondClassroomApi.WRITE_BLOCKED_CODE)
    suspend fun deleteEvaluateApply(token: String, applyId: Long): EvaluateApplyResult =
        throw SecondClassroomApiException("安全保护：默认禁止删除申报", code = SecondClassroomApi.WRITE_BLOCKED_CODE)
    suspend fun submitDeclareApply(token: String, payload: EvaluateApplyPayload): EvaluateApplyResult =
        throw SecondClassroomApiException("安全保护：默认禁止提交奖项申报", code = SecondClassroomApi.WRITE_BLOCKED_CODE)
    suspend fun updateDeclareApply(token: String, payload: EvaluateUpdatePayload): EvaluateApplyResult =
        throw SecondClassroomApiException("安全保护：默认禁止修改奖项申报", code = SecondClassroomApi.WRITE_BLOCKED_CODE)
    suspend fun repealDeclareApply(token: String, applyId: Long): EvaluateApplyResult =
        throw SecondClassroomApiException("安全保护：默认禁止撤销奖项申报", code = SecondClassroomApi.WRITE_BLOCKED_CODE)
    suspend fun deleteDeclareApply(token: String, applyId: Long): EvaluateApplyResult =
        throw SecondClassroomApiException("安全保护：默认禁止删除奖项申报", code = SecondClassroomApi.WRITE_BLOCKED_CODE)
    suspend fun enrollActivity(token: String, activityId: Long): EvaluateApplyResult =
        throw SecondClassroomApiException("安全保护：默认禁止报名活动", code = SecondClassroomApi.WRITE_BLOCKED_CODE)
    suspend fun cancelActivityEnroll(token: String, activityId: Long, reason: String = ""): EvaluateApplyResult =
        throw SecondClassroomApiException("安全保护：默认禁止取消活动报名", code = SecondClassroomApi.WRITE_BLOCKED_CODE)
    suspend fun applyJoinOrganization(token: String, orgId: Long, reason: String = ""): EvaluateApplyResult =
        throw SecondClassroomApiException("安全保护：默认禁止申请加入组织", code = SecondClassroomApi.WRITE_BLOCKED_CODE)
    suspend fun applyQuitOrganization(token: String, orgId: Long, reason: String = ""): EvaluateApplyResult =
        throw SecondClassroomApiException("安全保护：默认禁止申请退出组织", code = SecondClassroomApi.WRITE_BLOCKED_CODE)
    suspend fun markAllNoticesRead(token: String): EvaluateApplyResult =
        throw SecondClassroomApiException("安全保护：默认禁止标记消息已读", code = SecondClassroomApi.WRITE_BLOCKED_CODE)

    // Extended live-verified read-only endpoints (all GET)
    suspend fun activityChoiceConfig(token: String, moduleId: String = "1"): SecondClassroomActivityChoiceConfig =
        SecondClassroomActivityChoiceConfig()
    suspend fun activityPlazaList(
        token: String,
        search: String = "",
        classifyId: Long = 0L,
        sortType: Int = 1,
        status: String = "4,5,6,7",
        pageNum: Int = 1,
        pageSize: Int = 20,
    ): SecondClassroomPage<SecondClassroomActivity> = SecondClassroomPage()
    suspend fun activityDetail(token: String, activityId: Long): SecondClassroomActivityDetail =
        throw SecondClassroomApiException("未实现活动详情")
    suspend fun systemParaList(
        token: String,
        fieldType: String,
        keyWord: String? = null,
    ): List<SecondClassroomFilterOption> = emptyList()
    suspend fun assignYears(token: String): List<SecondClassroomAcademicYear> = emptyList()
    suspend fun assignTotalScore(
        token: String,
        userId: String,
        yearId: String = "",
        term: String = "",
        classifyId: String = "",
    ): Double? = null
    suspend fun assignScoreRecords(
        token: String,
        userId: String,
        yearId: String = "",
        term: String = "",
        classifyId: String = "",
    ): List<SecondClassroomAssignRecord> = emptyList()
    suspend fun declareChoiceConfig(token: String): SecondClassroomActivityChoiceConfig =
        SecondClassroomActivityChoiceConfig()
    suspend fun declareProjects(
        token: String,
        search: String = "",
        classifyId: Long = 0L,
        pageNum: Int = 1,
        pageSize: Int = 20,
    ): SecondClassroomPage<SecondClassroomDeclareProject> = SecondClassroomPage()
    suspend fun declareRequests(
        token: String,
        pageNum: Int = 1,
        pageSize: Int = 20,
    ): SecondClassroomPage<EvaluateRequestRecord> = SecondClassroomPage()
    suspend fun declareProjectDetail(token: String, projectId: Long): SecondClassroomDeclareDetail =
        throw SecondClassroomApiException("未实现奖项项目详情")
    suspend fun orgNatures(token: String): List<SecondClassroomOrgNature> = emptyList()
    suspend fun orgPlazaList(
        token: String,
        search: String = "",
        nature: Int = 0,
        pageNum: Int = 1,
        pageSize: Int = 20,
    ): SecondClassroomPage<SecondClassroomOrgItem> = SecondClassroomPage()
    suspend fun orgDetail(token: String, orgId: Long): SecondClassroomOrgDetail =
        throw SecondClassroomApiException("未实现组织详情")
    suspend fun evaluateApplyDetail(token: String, applyId: Long): EvaluateApplyDetail =
        throw SecondClassroomApiException("未实现申报详情")
    suspend fun faqList(
        token: String,
        type: Int = 0,
        keyWord: String = "",
        pageNum: Int = 1,
        pageSize: Int = 30,
    ): SecondClassroomPage<SecondClassroomFaqItem> = SecondClassroomPage()
    suspend fun noticeList(
        token: String,
        keyword: String = "",
        pageNum: Int = 1,
        pageSize: Int = 20,
    ): SecondClassroomPage<SecondClassroomNoticeItem> = SecondClassroomPage()
    suspend fun todoSummary(token: String): SecondClassroomTodoSummary = SecondClassroomTodoSummary()
    suspend fun dynamicFeed(
        token: String,
        pageNum: Int = 1,
        pageSize: Int = 20,
    ): SecondClassroomPage<SecondClassroomDynamicPost> = SecondClassroomPage()
    suspend fun creditUserRecords(
        token: String,
        type: Int = 1,
        pageNum: Int = 1,
        pageSize: Int = 20,
    ): SecondClassroomPage<SecondClassroomCreditRecord> = SecondClassroomPage()
    suspend fun clockTasks(
        token: String,
        dateMs: Long = System.currentTimeMillis(),
    ): List<SecondClassroomClockTask> = emptyList()
    suspend fun siteList(
        token: String,
        name: String = "",
        useDateMs: Long,
        pageNum: Int = 1,
        pageSize: Int = 20,
    ): SecondClassroomPage<SecondClassroomSiteItem> = SecondClassroomPage()
    suspend fun ideologyStudios(token: String): List<SecondClassroomSpecialItem> = emptyList()
    suspend fun innovationContests(token: String): List<SecondClassroomSpecialItem> = emptyList()
    suspend fun volunteerStatus(token: String): List<SecondClassroomSpecialItem> = emptyList()
    suspend fun practiceTopics(token: String): List<SecondClassroomSpecialItem> = emptyList()
    suspend fun buildActivities(
        token: String,
        pageNum: Int = 1,
        pageSize: Int = 20,
    ): SecondClassroomPage<SecondClassroomActivity> = SecondClassroomPage()
}

/**
 * Production HTTP client for https://win.9xueqi.com/api/app/client/v1/.
 *
 * Security & protocol guarantees:
 * - Double-encodes business JSON into the single `params` field (GET query or POST form body).
 * - Sends `Authorization: <raw token>` without `Bearer ` prefix.
 * - Parses JSON even when `Content-Type: text/plain;charset=utf-8`.
 * - Treats `code == 0` as success and `code == 10001` as token expiration.
 * - Blocks write calls to live school/OSS hosts by default unless explicitly opted in.
 * - Never logs tokens, passwords, Authorization headers, params, or STS credentials.
 */
class SecondClassroomApi(
    baseUrl: String = SecondClassroomDefaults.BASE_URL,
    private val ossEndpointBaseUrl: String = "https://${SecondClassroomDefaults.OSS_HOST}/",
    private val ossBucket: String = SecondClassroomDefaults.OSS_BUCKET,
    private val allowLiveWriteSubmit: Boolean = false,
) : SecondClassroomRemote {

    private val normalizedBase: String = if (baseUrl.endsWith("/")) baseUrl else "$baseUrl/"
    private val normalizedOssBase: String = if (ossEndpointBaseUrl.endsWith("/")) ossEndpointBaseUrl else "$ossEndpointBaseUrl/"
    // Write requests must NEVER auto-retry on connection failure (per REPORT §3.3).
    private val writeClient = Http.client.newBuilder().retryOnConnectionFailure(false).build()

    private fun isLocalMockHost(url: String): Boolean {
        val host = runCatching { url.toHttpUrl().host.lowercase() }.getOrDefault("")
        return host == "localhost" || host == "127.0.0.1" || host == "::1"
    }

    private fun requireWriteAllowed(targetUrl: String, actionLabel: String) {
        if (!allowLiveWriteSubmit && !isLocalMockHost(targetUrl)) {
            throw SecondClassroomApiException(
                "安全保护：当前版本默认禁止向学校服务器发起「$actionLabel」写操作，仅支持本地校验或 Mock 测试",
                code = WRITE_BLOCKED_CODE,
            )
        }
    }

    private suspend fun get(
        path: String,
        token: String? = null,
        params: Any? = null,
    ): JSONObject {
        val cleanPath = path.trimStart('/')
        val fullUrl = buildString {
            append(normalizedBase).append(cleanPath)
            if (params != null) {
                append("?params=").append(SecondClassroomCodec.encodeParamsValue(params))
            }
        }
        val builder = Request.Builder()
            .url(fullUrl)
            .header("Accept", "*/*")
            .get()
        if (!token.isNullOrBlank()) {
            builder.header("Authorization", token)
        }
        return parseEnvelope(Http.execute(builder.build(), writeClient))
    }

    private suspend fun post(
        path: String,
        payload: Any,
        token: String? = null,
    ): JSONObject {
        val cleanPath = path.trimStart('/')
        val fullUrl = normalizedBase + cleanPath
        val bodyText = SecondClassroomCodec.encodeFormBody(payload)
        val requestBody = bodyText.toRequestBody(FORM_MEDIA_TYPE)
        val builder = Request.Builder()
            .url(fullUrl)
            .header("Accept", "*/*")
            .post(requestBody)
        if (!token.isNullOrBlank()) {
            builder.header("Authorization", token)
        }
        return parseEnvelope(Http.execute(builder.build(), writeClient))
    }

    private fun parseEnvelope(rawBody: String): JSONObject {
        val trimmed = rawBody.trim()
        if (trimmed.isEmpty()) {
            throw SecondClassroomApiException("第二课堂服务返回空响应，请稍后重试")
        }
        val json = runCatching { JSONObject(trimmed) }.getOrElse {
            throw SecondClassroomApiException("第二课堂服务返回了无法识别的数据")
        }
        val code = json.intOrNull("code")
            ?: throw SecondClassroomApiException("第二课堂响应缺少业务状态码")
        if (code == TOKEN_EXPIRED_CODE) {
            throw SecondClassroomApiException(
                message = json.stringOrNull("msg") ?: "第二课堂登录已失效，请重新登录",
                code = code,
                tokenExpired = true,
            )
        }
        if (code != 0) {
            val msg = json.stringOrNull("msg") ?: "第二课堂请求失败（错误码 $code）"
            throw SecondClassroomApiException(message = msg, code = code, tokenExpired = false)
        }
        return json
    }

    override suspend fun loginBanner(schoolId: String): String? {
        val json = get("login/banner", params = linkedMapOf("schoolId" to schoolId))
        return json.optJSONObject("data")?.stringOrNull("url")
    }

    override suspend fun searchSchools(name: String): List<SecondClassroomSchool> {
        val json = get("common/all-school", params = linkedMapOf("name" to name.trim()))
        return parseSecondClassroomSchools(json.opt("data"))
    }

    override suspend fun login(schoolCode: String, account: String, rawPassword: String): String {
        val payload = linkedMapOf<String, Any?>(
            "schoolCode" to schoolCode.trim(),
            "code" to account.trim(),
            "password" to rawPassword,
            "openId" to "",
        )
        val json = post("token", payload = payload, token = null)
        return json.optJSONObject("data")?.stringOrNull("access_token")
            ?: throw SecondClassroomApiException("登录响应缺少访问令牌")
    }

    override suspend fun myInfo(token: String, current: SecondClassroomSession): SecondClassroomSession {
        val json = get("student/user/my-info", token = token)
        return parseSecondClassroomUserInfo(json.optJSONObject("data"), current)
    }

    override suspend fun myInfoMine(token: String, current: SecondClassroomSession): SecondClassroomSession {
        val json = get("student/user/my/info/mine", token = token)
        return parseSecondClassroomUserInfo(json.optJSONObject("data"), current)
    }

    override suspend fun getUserId(token: String): String? {
        val json = get("student/get/userId", token = token)
        val data = json.opt("data") ?: return null
        return when (data) {
            is JSONObject -> data.stringOrNull("id") ?: data.stringOrNull("userId")
            is Number -> data.toString()
            is String -> data.trim().takeIf { it.isNotEmpty() }
            else -> null
        }
    }

    override suspend fun hasMobile(token: String): Boolean? {
        val json = get("student/has-mobile", token = token)
        val data = json.opt("data") ?: return null
        return when (data) {
            is Boolean -> data
            is Number -> data.toInt() != 0
            is JSONObject -> data.boolOrNull("hasMobile") ?: data.boolOrNull("status")
            else -> null
        }
    }

    override suspend fun userModules(token: String): SecondClassroomModules {
        val json = get("user/modules", token = token, params = emptyMap<String, Any?>())
        return parseSecondClassroomModules(json.optJSONObject("data"))
    }

    override suspend fun decimal(token: String): String {
        val json = get("decimal", token = token)
        return json.opt("data")?.toString().orEmpty()
    }

    override suspend fun platformConfig(token: String): SecondClassroomPlatformConfig {
        val json = get("decimal", token = token)
        return parseSecondClassroomPlatformConfig(json.opt("data"))
    }

    override suspend fun unreadNoticeCount(token: String): Int {
        val json = get("message/notice/un-read-count", token = token)
        val data = json.opt("data") ?: return 0
        return when (data) {
            is Number -> data.toInt()
            is String -> data.trim().toIntOrNull() ?: 0
            is JSONObject -> data.int("count", data.int("unReadCount", 0))
            else -> 0
        }
    }

    override suspend fun dynamicUnreadCount(token: String): Int {
        val json = get("dynamic/unread/count", token = token)
        val data = json.opt("data") ?: return 0
        return when (data) {
            is Number -> data.toInt()
            is String -> data.trim().toIntOrNull() ?: 0
            is JSONObject -> data.int("count", 0)
            else -> 0
        }
    }

    override suspend fun banners(token: String): List<SecondClassroomBanner> {
        val json = get("banners", token = token, params = linkedMapOf("type" to 1))
        return parseSecondClassroomBanners(json.opt("data"))
    }

    override suspend fun announcements(token: String): List<SecondClassroomAnnouncement> {
        val json = get("announcement/list/noPage", token = token, params = linkedMapOf("noticeType" to 1))
        return parseSecondClassroomAnnouncements(json.opt("data"))
    }

    override suspend fun finalReportPop(token: String): SecondClassroomReportPop {
        val json = get("final/report/pop", token = token)
        return parseSecondClassroomReportPop(json.opt("data"))
    }

    override suspend fun waysConvert(token: String): List<SecondClassroomWaysConvert> {
        val json = get("ways-convert", token = token)
        return parseSecondClassroomWaysConvert(json.opt("data"))
    }

    override suspend fun homeActivities(
        token: String,
        pageNum: Int,
        pageSize: Int,
    ): SecondClassroomPage<SecondClassroomActivity> {
        val params = linkedMapOf<String, Any?>(
            "pageNum" to pageNum,
            "pageSize" to pageSize,
            "sortType" to 1,
            "status" to "5",
            "fieldType" to "activity_iseErollment",
            "keyWord" to "switch",
            "rank" to 2,
        )
        val json = get("page/activity/list", token = token, params = params)
        return parseSecondClassroomActivitiesPage(json.opt("data"))
    }

    override suspend fun myActivities(
        token: String,
        pageNum: Int,
        pageSize: Int,
    ): SecondClassroomPage<SecondClassroomActivity> {
        val params = linkedMapOf<String, Any?>(
            "pageNum" to pageNum,
            "pageSize" to pageSize,
            "applyStatus" to "",
            "status" to "1,2,3,4,5,6,7,8,9,10,11,12",
        )
        val json = get("activity/my-list", token = token, params = params)
        return parseSecondClassroomActivitiesPage(json.opt("data"))
    }

    override suspend fun achievementDetail(token: String): SecondClassroomAchievementDetail {
        val json = get("student/achievement/detail-app", token = token)
        return parseSecondClassroomAchievementDetail(json.optJSONObject("data"))
    }

    override suspend fun achievementRank(
        token: String,
        pageNum: Int,
        pageSize: Int,
        level: Int,
    ): SecondClassroomPage<SecondClassroomRankItem> {
        val params = linkedMapOf<String, Any?>(
            "pageNum" to pageNum,
            "pageSize" to pageSize,
            "level" to level,
        )
        val json = get("student/achievement/rank", token = token, params = params)
        return parseSecondClassroomRankPage(json.opt("data"))
    }

    override suspend fun achievementSelfRank(token: String, level: Int): SecondClassroomSelfRank {
        val json = get("student/achievement/self/rank", token = token, params = linkedMapOf("level" to level))
        return parseSecondClassroomSelfRank(json.optJSONObject("data"))
    }

    override suspend fun achievementByClassify(token: String): List<SecondClassroomClassifyScore> {
        val json = get("student/achievement/by-classify-list", token = token)
        return parseSecondClassroomClassifyScores(json.opt("data"))
    }

    override suspend fun achievementByTerm(token: String): List<SecondClassroomTermScore> {
        val json = get("student/achievement/by-term-list", token = token)
        return parseSecondClassroomTermScores(json.opt("data"))
    }

    override suspend fun rewardsPenalties(token: String, userId: String): List<SecondClassroomRewardPenalty> {
        val json = get("student/personal-rewards-penalties", token = token, params = linkedMapOf("id" to userId))
        return parseSecondClassroomRewardsPenalties(json.opt("data"))
    }

    override suspend fun moduleFlags(token: String): SecondClassroomModuleFlags {
        val json = get("is/module", token = token)
        return parseSecondClassroomModuleFlags(json.optJSONObject("data"))
    }

    override suspend fun myOrganizations(
        token: String,
        pageNum: Int,
        pageSize: Int,
    ): SecondClassroomPage<SecondClassroomOrgItem> {
        val params = linkedMapOf<String, Any?>("pageNum" to pageNum, "pageSize" to pageSize, "status" to 2)
        val json = get("organization/my-list", token = token, params = params)
        return parseSecondClassroomOrgsPage(json.opt("data"))
    }

    override suspend fun myCreatedOrganizations(
        token: String,
        pageNum: Int,
        pageSize: Int,
    ): SecondClassroomPage<SecondClassroomOrgItem> {
        val params = linkedMapOf<String, Any?>("pageNum" to pageNum, "pageSize" to pageSize, "status" to 2)
        val json = get("organization/my-create-list", token = token, params = params)
        return parseSecondClassroomOrgsPage(json.opt("data"))
    }

    override suspend fun myExaminations(
        token: String,
        pageNum: Int,
        pageSize: Int,
    ): SecondClassroomPage<SecondClassroomExamItem> {
        val params = linkedMapOf<String, Any?>("pageNum" to pageNum, "pageSize" to pageSize)
        val json = get("wd-examination/my-list", token = token, params = params)
        return parseSecondClassroomExaminationsPage(json.opt("data"))
    }

    override suspend fun homeExaminations(
        token: String,
        pageNum: Int,
        pageSize: Int,
    ): SecondClassroomPage<SecondClassroomExamItem> {
        val params = linkedMapOf<String, Any?>("pageNum" to pageNum, "pageSize" to pageSize)
        val json = get("wd-examination/home-page/list", token = token, params = params)
        return parseSecondClassroomExaminationsPage(json.opt("data"))
    }

    override suspend fun mySiteApplies(
        token: String,
        pageNum: Int,
        pageSize: Int,
    ): SecondClassroomPage<SecondClassroomSiteApply> {
        val params = linkedMapOf<String, Any?>(
            "pageNum" to pageNum,
            "pageSize" to pageSize,
            "status" to "0,1,2,3,4",
            "name" to "",
        )
        val json = get("site/my/apply/list", token = token, params = params)
        return parseSecondClassroomSiteAppliesPage(json.opt("data"))
    }

    override suspend fun creditUserDetail(token: String): SecondClassroomCreditSummary {
        val json = get("credit/user/detail", token = token)
        val data = json.optJSONObject("data")
        val creditNum = data?.doubleOrNull("credit")
            ?: data?.doubleOrNull("score")
            ?: data?.doubleOrNull("creditValue")
        val scoreStr = creditNum?.let(::formatSecondClassroomScore)
            ?: data?.string("credit", data.string("score", data.string("creditValue", ""))).orEmpty()
        val blacklist = data?.opt("blacklist")?.takeUnless { it == JSONObject.NULL }?.toString().orEmpty()
        return SecondClassroomCreditSummary(
            score = scoreStr,
            levelName = data?.string("levelName", data.string("gradeName", "")).orEmpty(),
            creditValue = creditNum,
            faithUpdateTime = formatSecondClassroomDateTime(data?.opt("faithUpdateTime")),
            blacklistText = blacklist,
            rawJson = data?.toString().orEmpty(),
        )
    }

    // -------------------------------------------------------------------------
    // M3: Comprehensive Evaluation (综合测评)
    // -------------------------------------------------------------------------

    override suspend fun evaluateProjects(
        token: String,
        search: String,
        classifyId: String,
        pageNum: Int,
        pageSize: Int,
    ): SecondClassroomPage<EvaluateProjectItem> {
        val params = linkedMapOf<String, Any?>(
            "search" to search,
            "pageNum" to pageNum,
            "pageSize" to pageSize,
            "sortType" to 0,
            "classifyId" to classifyId,
        )
        val json = get("evaluate/project/home/page/list", token = token, params = params)
        return parseEvaluateProjectsPage(json.opt("data"))
    }

    override suspend fun evaluateRequests(
        token: String,
        search: String,
        classifyId: String,
        pageNum: Int,
        pageSize: Int,
    ): SecondClassroomPage<EvaluateRequestRecord> {
        val params = linkedMapOf<String, Any?>(
            "search" to search,
            "pageNum" to pageNum,
            "pageSize" to pageSize,
            "status" to "0,1,2,3",
            "classifyId" to classifyId,
        )
        val json = get("evaluate/project/request/list1", token = token, params = params)
        return parseEvaluateRequestsPage(json.opt("data"))
    }

    override suspend fun evaluateProjectDetail(token: String, projectId: Long): EvaluateProjectDetail {
        val json = get("evaluate/project/detail/info", token = token, params = linkedMapOf("id" to projectId))
        return parseEvaluateProjectDetail(json.optJSONObject("data"))
            ?: throw SecondClassroomApiException("未获取到综合测评项目详情")
    }

    override suspend fun searchRelateActivities(token: String, keyword: String): List<SecondClassroomActivity> {
        val json = get("activity/search/list", token = token, params = linkedMapOf("searchName" to keyword.trim()))
        return parseSecondClassroomActivitiesPage(json.opt("data")).list
    }

    override suspend fun assumeOssRole(token: String): AliyunStsCredentials {
        val json = get("common/aliyun/sts/assume-role", token = token)
        return parseAliyunStsCredentials(json.optJSONObject("data"))
            ?: throw SecondClassroomApiException("获取附件上传临时凭证失败")
    }

    override suspend fun uploadAttachmentToOss(
        sts: AliyunStsCredentials,
        fileName: String,
        mimeType: String,
        bytes: ByteArray,
        timestampMs: Long,
    ): String {
        val safeName = fileName.trim()
            .replace('/', '_')
            .replace('\\', '_')
            .ifBlank { "attachment.bin" }
        if (EvaluateAttachment.isForbiddenFileName(safeName)) {
            throw SecondClassroomApiException("不支持上传该类型的文件：$safeName")
        }
        if (bytes.size.toLong() > SecondClassroomDefaults.MAX_ATTACHMENT_BYTES) {
            throw SecondClassroomApiException("单文件大小不能超过 3MB")
        }
        val encodedName = URLEncoder.encode(safeName, "UTF-8").replace("+", "%20")
        val objectKey = "activity/$timestampMs/$safeName"
        val targetUrl = "${normalizedOssBase}activity/$timestampMs/$encodedName"
        requireWriteAllowed(targetUrl, "上传附件到 OSS")

        val resolvedMediaType = runCatching { mimeType.ifBlank { "application/octet-stream" }.toMediaType() }
            .getOrElse { "application/octet-stream".toMediaType() }
        val requestBody = bytes.toRequestBody(resolvedMediaType)
        val effectiveContentType = requestBody.contentType()?.toString() ?: resolvedMediaType.toString()

        val xOssDate = AliyunOssSigner.formatHttpDate(timestampMs)
        val userAgent = "aliyun-sdk-android-slu-campus"
        val auth = AliyunOssSigner.signPut(
            accessKeyId = sts.accessKeyId,
            accessKeySecret = sts.accessKeySecret,
            securityToken = sts.accessSecurityToken,
            bucket = ossBucket,
            objectKey = objectKey,
            contentType = effectiveContentType,
            xOssDate = xOssDate,
            xOssUserAgent = userAgent,
        )
        val request = Request.Builder()
            .url(targetUrl)
            .header("Date", xOssDate)
            .header("Content-Type", effectiveContentType)
            .header("x-oss-date", xOssDate)
            .header("x-oss-security-token", sts.accessSecurityToken)
            .header("x-oss-user-agent", userAgent)
            .header("authorization", auth)
            .put(requestBody)
            .build()
        try {
            Http.execute(request, writeClient)
        } catch (e: OnlineException) {
            throw SecondClassroomApiException("证明材料上传 OSS 失败（${e.message}）", code = e.code)
        }
        return targetUrl
    }

    override suspend fun submitEvaluateApply(
        token: String,
        payload: EvaluateApplyPayload,
    ): EvaluateApplyResult {
        val targetUrl = normalizedBase + "evaluate/project/apply/add_3_0_1"
        requireWriteAllowed(targetUrl, "提交综合测评申报")
        val json = post("evaluate/project/apply/add_3_0_1", payload = payload.toOrderedMap(), token = token)
        val newId = json.optJSONObject("data")?.longOrNull("id")
        return EvaluateApplyResult(
            id = newId,
            rawCode = json.int("code"),
            message = json.string("msg"),
        )
    }

    private suspend fun guardedPostMutation(
        path: String,
        actionLabel: String,
        token: String,
        payload: Map<String, Any?>,
    ): EvaluateApplyResult {
        val cleanPath = path.trimStart('/')
        requireWriteAllowed(normalizedBase + cleanPath, actionLabel)
        val json = post(cleanPath, payload = payload, token = token)
        return EvaluateApplyResult(
            id = json.optJSONObject("data")?.longOrNull("id"),
            rawCode = json.int("code"),
            message = json.string("msg"),
        )
    }

    override suspend fun updateEvaluateApply(
        token: String,
        payload: EvaluateUpdatePayload,
    ): EvaluateApplyResult = guardedPostMutation(
        path = "evaluate/project/apply/update_3_0_1",
        actionLabel = "修改综合测评申报",
        token = token,
        payload = payload.toOrderedMap(),
    )

    override suspend fun repealEvaluateApply(token: String, applyId: Long): EvaluateApplyResult =
        guardedPostMutation(
            path = "evaluate/project/apply/repeal",
            actionLabel = "撤销综合测评申报",
            token = token,
            payload = linkedMapOf("id" to applyId),
        )

    override suspend fun deleteEvaluateApply(token: String, applyId: Long): EvaluateApplyResult =
        guardedPostMutation(
            path = "evaluate/project/apply/delete",
            actionLabel = "删除综合测评申报",
            token = token,
            payload = linkedMapOf("id" to applyId),
        )

    override suspend fun submitDeclareApply(
        token: String,
        payload: EvaluateApplyPayload,
    ): EvaluateApplyResult = guardedPostMutation(
        path = "project/apply/add_3_0_1",
        actionLabel = "提交奖项申报",
        token = token,
        payload = payload.toOrderedMap(),
    )

    override suspend fun updateDeclareApply(
        token: String,
        payload: EvaluateUpdatePayload,
    ): EvaluateApplyResult = guardedPostMutation(
        path = "project/apply/update_3_0_1",
        actionLabel = "修改奖项申报",
        token = token,
        payload = payload.toOrderedMap(),
    )

    override suspend fun repealDeclareApply(token: String, applyId: Long): EvaluateApplyResult =
        guardedPostMutation(
            path = "project/apply/repeal",
            actionLabel = "撤销奖项申报",
            token = token,
            payload = linkedMapOf("id" to applyId),
        )

    override suspend fun deleteDeclareApply(token: String, applyId: Long): EvaluateApplyResult =
        guardedPostMutation(
            path = "project/apply/delete",
            actionLabel = "删除奖项申报",
            token = token,
            payload = linkedMapOf("id" to applyId),
        )

    override suspend fun enrollActivity(token: String, activityId: Long): EvaluateApplyResult =
        guardedPostMutation(
            path = "activity/enroll/person",
            actionLabel = "报名校园活动",
            token = token,
            payload = linkedMapOf("activityId" to activityId),
        )

    override suspend fun cancelActivityEnroll(
        token: String,
        activityId: Long,
        reason: String,
    ): EvaluateApplyResult = guardedPostMutation(
        path = "activity/enroll/cancel/person",
        actionLabel = "取消活动报名",
        token = token,
        payload = linkedMapOf("activityId" to activityId, "remark" to reason.trim()),
    )

    override suspend fun applyJoinOrganization(
        token: String,
        orgId: Long,
        reason: String,
    ): EvaluateApplyResult = guardedPostMutation(
        path = "organization/user-apply/add",
        actionLabel = "申请加入学生组织",
        token = token,
        payload = linkedMapOf("organizationId" to orgId, "reason" to reason.trim()),
    )

    override suspend fun applyQuitOrganization(
        token: String,
        orgId: Long,
        reason: String,
    ): EvaluateApplyResult = guardedPostMutation(
        path = "organization/quit/user-apply",
        actionLabel = "申请退出学生组织",
        token = token,
        payload = linkedMapOf("organizationId" to orgId, "reason" to reason.trim()),
    )

    override suspend fun markAllNoticesRead(token: String): EvaluateApplyResult =
        guardedPostMutation(
            path = "message/notice/read-all",
            actionLabel = "全部消息标为已读",
            token = token,
            payload = emptyMap(),
        )

    // -------------------------------------------------------------------------
    // Extended live-verified read-only endpoints (all GET, zero mutations)
    // -------------------------------------------------------------------------

    override suspend fun activityChoiceConfig(
        token: String,
        moduleId: String,
    ): SecondClassroomActivityChoiceConfig {
        val json = get("dict/activity/choice-sort", token = token, params = linkedMapOf("moduleId" to moduleId))
        return parseSecondClassroomActivityChoiceConfig(json.optJSONObject("data"))
    }

    override suspend fun activityPlazaList(
        token: String,
        search: String,
        classifyId: Long,
        sortType: Int,
        status: String,
        pageNum: Int,
        pageSize: Int,
    ): SecondClassroomPage<SecondClassroomActivity> {
        val params = linkedMapOf<String, Any?>(
            "search" to search.trim(),
            "pageNum" to pageNum,
            "pageSize" to pageSize,
            "sortType" to sortType,
            "classifyId" to classifyId,
            "status" to status,
            "level" to 0,
            "organizationName" to "",
            "fieldType" to "activity_iseErollment",
            "keyWord" to "switch",
        )
        val json = get("page/activity/list", token = token, params = params)
        return parseSecondClassroomActivitiesPage(json.opt("data"))
    }

    override suspend fun activityDetail(token: String, activityId: Long): SecondClassroomActivityDetail {
        val idParam = linkedMapOf<String, Any?>("id" to activityId.toString())
        val detailJson = runCatching { get("activity/detail/non-member", token = token, params = idParam) }
            .getOrElse { firstErr ->
                if (firstErr is SecondClassroomApiException && firstErr.tokenExpired) throw firstErr
                get("activity/detail/participant", token = token, params = idParam)
            }
        val notices = runCatching {
            val nJson = get(
                "activity/noticeList",
                token = token,
                params = linkedMapOf("pageNum" to 1, "pageSize" to 10, "activityId" to activityId.toString()),
            )
            val arr = nJson.optJSONObject("data")?.optJSONArray("list") ?: nJson.opt("data")
            parseSecondClassroomAnnouncements(arr)
        }.getOrDefault(emptyList())
        return parseSecondClassroomActivityDetail(detailJson.optJSONObject("data"), notices)
            ?: throw SecondClassroomApiException("未获取到活动详情")
    }

    override suspend fun systemParaList(
        token: String,
        fieldType: String,
        keyWord: String?,
    ): List<SecondClassroomFilterOption> {
        val params = linkedMapOf<String, Any?>("fieldType" to fieldType)
        if (!keyWord.isNullOrBlank()) params["keyWord"] = keyWord
        val json = get("dict/school/system-para/list", token = token, params = params)
        return parseSecondClassroomFilterOptions(json.opt("data"))
    }

    override suspend fun assignYears(token: String): List<SecondClassroomAcademicYear> {
        val json = get("evaluate/project/years", token = token, params = emptyMap<String, Any?>())
        return parseSecondClassroomAcademicYears(json.opt("data"))
    }

    override suspend fun assignTotalScore(
        token: String,
        userId: String,
        yearId: String,
        term: String,
        classifyId: String,
    ): Double? {
        val params = linkedMapOf<String, Any?>(
            "userId" to userId,
            "yearId" to yearId,
            "term" to term,
            "classifyId" to classifyId,
        )
        val json = get("evaluate/project/education/total/score", token = token, params = params)
        return when (val data = json.opt("data")) {
            is Number -> data.toDouble()
            is String -> data.trim().toDoubleOrNull()
            else -> null
        }
    }

    override suspend fun assignScoreRecords(
        token: String,
        userId: String,
        yearId: String,
        term: String,
        classifyId: String,
    ): List<SecondClassroomAssignRecord> {
        val params = linkedMapOf<String, Any?>(
            "userId" to userId,
            "yearId" to yearId,
            "term" to term,
            "classifyId" to classifyId,
        )
        val json = get("evaluate/project/education/score/info", token = token, params = params)
        return parseSecondClassroomAssignRecords(json.opt("data"))
    }

    override suspend fun declareChoiceConfig(token: String): SecondClassroomActivityChoiceConfig {
        val json = get("dict/project/choice-sort", token = token, params = linkedMapOf("moduleId" to "2"))
        return parseSecondClassroomActivityChoiceConfig(json.optJSONObject("data"))
    }

    override suspend fun declareProjects(
        token: String,
        search: String,
        classifyId: Long,
        pageNum: Int,
        pageSize: Int,
    ): SecondClassroomPage<SecondClassroomDeclareProject> {
        val params = linkedMapOf<String, Any?>(
            "search" to search.trim(),
            "pageNum" to pageNum,
            "pageSize" to pageSize,
            "sortType" to 0,
            "classifyId" to classifyId,
            "category" to "",
        )
        val json = get("project/home/page/list", token = token, params = params)
        return parseSecondClassroomDeclareProjectsPage(json.opt("data"))
    }

    override suspend fun declareRequests(
        token: String,
        pageNum: Int,
        pageSize: Int,
    ): SecondClassroomPage<EvaluateRequestRecord> {
        val params = linkedMapOf<String, Any?>(
            "pageNum" to pageNum,
            "pageSize" to pageSize,
            "status" to "0,1,2,3",
        )
        val json = get("project/request/list1", token = token, params = params)
        return parseEvaluateRequestsPage(json.opt("data"))
    }

    override suspend fun declareProjectDetail(token: String, projectId: Long): SecondClassroomDeclareDetail {
        val json = get("project/detail/info", token = token, params = linkedMapOf("id" to projectId.toString()))
        return parseSecondClassroomDeclareDetail(json.optJSONObject("data"))
            ?: throw SecondClassroomApiException("未获取到奖项申报项目详情")
    }

    override suspend fun orgNatures(token: String): List<SecondClassroomOrgNature> {
        val json = get("organization/nature/list", token = token)
        return parseSecondClassroomOrgNatures(json.opt("data"))
    }

    override suspend fun orgPlazaList(
        token: String,
        search: String,
        nature: Int,
        pageNum: Int,
        pageSize: Int,
    ): SecondClassroomPage<SecondClassroomOrgItem> {
        val params = linkedMapOf<String, Any?>(
            "search" to search.trim(),
            "pageSize" to pageSize,
            "nature" to nature,
            "sortType" to 0,
            "pageNum" to pageNum,
        )
        val json = get("organization/page/organization/list", token = token, params = params)
        return parseSecondClassroomOrgsPage(json.opt("data"))
    }

    override suspend fun orgDetail(token: String, orgId: Long): SecondClassroomOrgDetail {
        val json = get("organization/detail", token = token, params = linkedMapOf("id" to orgId.toString()))
        val activities = runCatching {
            val aJson = get(
                "organization/activity-list",
                token = token,
                params = linkedMapOf("pageNum" to 1, "pageSize" to 10, "organizationId" to orgId.toString()),
            )
            parseSecondClassroomActivitiesPage(aJson.opt("data")).list
        }.getOrDefault(emptyList())
        return parseSecondClassroomOrgDetail(json.optJSONObject("data"), activities)
            ?: throw SecondClassroomApiException("未获取到学生组织详情")
    }

    override suspend fun evaluateApplyDetail(token: String, applyId: Long): EvaluateApplyDetail {
        val json = get("evaluate/project/apply/info_3_0_1", token = token, params = linkedMapOf("id" to applyId.toString()))
        return parseEvaluateApplyDetail(json.optJSONObject("data"))
            ?: throw SecondClassroomApiException("未获取到综合测评申报详情")
    }

    override suspend fun faqList(
        token: String,
        type: Int,
        keyWord: String,
        pageNum: Int,
        pageSize: Int,
    ): SecondClassroomPage<SecondClassroomFaqItem> {
        val params = linkedMapOf<String, Any?>(
            "pageNum" to pageNum,
            "pageSize" to pageSize,
            "type" to type,
            "keyWord" to keyWord.trim(),
        )
        val json = get("systempal/store/list", token = token, params = params)
        return parseSecondClassroomFaqPage(json.opt("data"))
    }

    override suspend fun noticeList(
        token: String,
        keyword: String,
        pageNum: Int,
        pageSize: Int,
    ): SecondClassroomPage<SecondClassroomNoticeItem> {
        val params = linkedMapOf<String, Any?>(
            "pageNum" to pageNum,
            "pageSize" to pageSize,
            "keyword" to keyword.trim(),
        )
        val json = get("message/notice/list", token = token, params = params)
        return parseSecondClassroomNoticePage(json.opt("data"))
    }

    override suspend fun todoSummary(token: String): SecondClassroomTodoSummary {
        val stats = runCatching { get("activity/processing/statistics", token = token).optJSONObject("data") }.getOrNull()
        val list = runCatching { get("activity/processing/list", token = token, params = emptyMap<String, Any?>()).opt("data") }.getOrNull()
        return parseSecondClassroomTodoSummary(stats, list)
    }

    override suspend fun dynamicFeed(
        token: String,
        pageNum: Int,
        pageSize: Int,
    ): SecondClassroomPage<SecondClassroomDynamicPost> {
        val params = linkedMapOf<String, Any?>("pageNum" to pageNum, "pageSize" to pageSize)
        val json = get("dynamic/list", token = token, params = params)
        return parseSecondClassroomDynamicPage(json.opt("data"))
    }

    override suspend fun creditUserRecords(
        token: String,
        type: Int,
        pageNum: Int,
        pageSize: Int,
    ): SecondClassroomPage<SecondClassroomCreditRecord> {
        val params = linkedMapOf<String, Any?>(
            "searchName" to "",
            "type" to type,
            "pageSize" to pageSize,
            "pageNum" to pageNum,
        )
        val json = get("credit/user/list", token = token, params = params)
        return parseSecondClassroomCreditRecordsPage(json.opt("data"))
    }

    override suspend fun clockTasks(token: String, dateMs: Long): List<SecondClassroomClockTask> {
        val json = get("sign/task/list", token = token, params = linkedMapOf("date" to dateMs))
        return parseSecondClassroomClockTasks(json.opt("data"))
    }

    override suspend fun siteList(
        token: String,
        name: String,
        useDateMs: Long,
        pageNum: Int,
        pageSize: Int,
    ): SecondClassroomPage<SecondClassroomSiteItem> {
        val params = linkedMapOf<String, Any?>(
            "name" to name.trim(),
            "pageNum" to pageNum,
            "pageSize" to pageSize,
            "useDate" to useDateMs,
        )
        val json = get("site/list", token = token, params = params)
        return parseSecondClassroomSitesPage(json.opt("data"))
    }

    override suspend fun ideologyStudios(token: String): List<SecondClassroomSpecialItem> {
        val json = get("ideology/studio/list", token = token)
        return parseSecondClassroomSpecialItems(json.opt("data"), defaultTag = "思政工作室")
    }

    override suspend fun innovationContests(token: String): List<SecondClassroomSpecialItem> {
        val contests = runCatching {
            parseSecondClassroomSpecialItems(get("innovate/contest/list", token = token).opt("data"), defaultTag = "项目竞赛")
        }.getOrDefault(emptyList())
        val joins = runCatching {
            parseSecondClassroomSpecialItems(get("innovate/join/list", token = token).opt("data"), defaultTag = "人才招募")
        }.getOrDefault(emptyList())
        return contests + joins
    }

    override suspend fun volunteerStatus(token: String): List<SecondClassroomSpecialItem> {
        val json = get("voluntary/query/volunteer", token = token)
        return parseSecondClassroomSpecialItems(json.opt("data"), defaultTag = "志愿公益")
    }

    override suspend fun practiceTopics(token: String): List<SecondClassroomSpecialItem> {
        val params = linkedMapOf<String, Any?>("searchName" to "", "pageNum" to 1, "pageSize" to 20)
        val json = get("topic/collect/list", token = token, params = params)
        return parseSecondClassroomSpecialItems(json.opt("data"), defaultTag = "社会实践")
    }

    override suspend fun buildActivities(
        token: String,
        pageNum: Int,
        pageSize: Int,
    ): SecondClassroomPage<SecondClassroomActivity> {
        val params = linkedMapOf<String, Any?>(
            "name" to "",
            "pageNum" to pageNum,
            "pageSize" to pageSize,
            "status" to "",
            "classify" to "",
            "startDate" to "",
            "endDate" to "",
            "organizationId" to "",
        )
        val json = get("buildActivity/list", token = token, params = params)
        return parseSecondClassroomActivitiesPage(json.opt("data"))
    }

    companion object {
        const val TOKEN_EXPIRED_CODE = 10001
        const val WRITE_BLOCKED_CODE = -59999
        private val FORM_MEDIA_TYPE = "application/x-www-form-urlencoded".toMediaType()
    }
}
