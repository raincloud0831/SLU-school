package com.slu.campus.online

import okhttp3.FormBody
import okhttp3.Request
import org.json.JSONObject

/**
 * Read-only contract for Xiqueer's H5 `wap/jwApi.jsp` endpoint (REPORT §9.4).
 * Uses the independent H5 signature keyed by school code (`xxdm`) rather than `ENC_KEY`.
 */
interface XqeJwRemote {
    suspend fun trainingPlan(session: XqeSession): XqeTrainingPlan
    suspend fun levelExams(session: XqeSession): List<XqeLevelExamItem>
    suspend fun schoolCalendar(session: XqeSession, termCode: String): XqeSchoolCalendar
    suspend fun bellSchedule(session: XqeSession): List<XqeJwBellPeriod>
    suspend fun freeClassrooms(session: XqeSession): List<XqeFreeClassroom>
}

/**
 * Client for `POST {serviceUrl}wap/jwApi.jsp`.
 * Read-only: never invokes attendance check-in or write actions.
 */
class XiqueerJwApi(
    private val endpointOverride: String? = null,
) : XqeJwRemote {

    private fun resolveEndpoint(session: XqeSession): String {
        if (!endpointOverride.isNullOrBlank()) return endpointOverride
        val base = session.serviceUrl.trim().ifBlank { DEFAULT_SERVICE_URL }
        val normalized = if (base.endsWith("/")) base else "$base/"
        return if (normalized.endsWith("wap/jwApi.jsp/")) {
            normalized.removeSuffix("/")
        } else {
            "${normalized}wap/jwApi.jsp"
        }
    }

    private suspend fun postJw(
        session: XqeSession,
        type: String,
        step: String,
        extra: Map<String, String> = emptyMap(),
    ): JSONObject {
        val formMap = XiqueerCrypto.jwApiForm(
            userId = session.userId,
            userType = session.userType,
            type = type,
            step = step,
            extra = extra,
            schoolCode = session.schoolCode.takeIf { it.isNotBlank() },
        )
        val form = FormBody.Builder()
        formMap.forEach { (k, v) -> form.add(k, v) }
        val request = Request.Builder()
            .url(resolveEndpoint(session))
            .header("User-Agent", "okhttp/3.10.0")
            .post(form.build())
            .build()
        val body = Http.execute(request).trim()
        if (body.isEmpty()) {
            throw OnlineException("教务接口返回空内容，学校可能暂未开放该功能")
        }
        val json = runCatching { JSONObject(body) }.getOrElse {
            throw OnlineException("教务接口返回了无法识别的数据")
        }
        val err = json.stringOrNull("err") ?: json.stringOrNull("errcode")
        if (err != null && err != "0") {
            val msg = json.stringOrNull("msg") ?: json.stringOrNull("message") ?: "教务查询失败（$err）"
            val expired = err == "-1" && listOf("过期", "失效", "登录", "token").any { msg.lowercase().contains(it) }
            throw OnlineException(msg, code = err.toIntOrNull(), sessionExpired = expired)
        }
        return json
    }

    override suspend fun trainingPlan(session: XqeSession): XqeTrainingPlan =
        parseXqeTrainingPlan(postJw(session, type = "pyfa", step = "list"))

    override suspend fun levelExams(session: XqeSession): List<XqeLevelExamItem> =
        parseXqeLevelExams(postJw(session, type = "djkscj", step = "detail"))

    override suspend fun schoolCalendar(session: XqeSession, termCode: String): XqeSchoolCalendar =
        parseXqeSchoolCalendar(
            postJw(session, type = "xlcx", step = "detail", extra = mapOf("xnxq" to termCode)),
            termCode = termCode,
        )

    override suspend fun bellSchedule(session: XqeSession): List<XqeJwBellPeriod> =
        parseXqeJwBellPeriods(postJw(session, type = "zxsj", step = "detail"))

    override suspend fun freeClassrooms(session: XqeSession): List<XqeFreeClassroom> =
        parseXqeFreeClassrooms(postJw(session, type = "kxjs", step = "detail"))

    companion object {
        const val DEFAULT_SERVICE_URL = "https://api.xiqueer.com/manager/"
    }
}
