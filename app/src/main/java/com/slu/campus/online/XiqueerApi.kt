package com.slu.campus.online

import kotlinx.coroutines.CancellationException
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import org.json.JSONObject

interface XqeRemote {
    suspend fun schools(): List<XqeSchool>
    suspend fun login(schoolCode: String, account: String, rawPassword: String): XqeSession
    suspend fun terms(session: XqeSession): List<XqeTerm>
    suspend fun periodTimes(session: XqeSession): Map<Int, XqePeriodTime>
    suspend fun weekTimetable(
        session: XqeSession,
        termCode: String,
        week: Int,
        periods: Map<Int, XqePeriodTime> = emptyMap(),
    ): XqeWeek

    /** Returns a newer cache md5 learned from an errcode=-3 response, if the remote refreshed it. */
    fun refreshedCacheMd5(session: XqeSession): String? = null

    /** Available historical terms for grade inquiry (`action=getStucj&step=xnxq`). */
    suspend fun gradeTerms(session: XqeSession): List<XqeTerm> = emptyList()

    /** Term grades (`action=getStucj&step=detail&flag=0|1&xnxq=<term>`). */
    suspend fun grades(
        session: XqeSession,
        termCode: String,
        flag: XqeGradeFlag = XqeGradeFlag.RAW,
    ): XqeGradeSummary = XqeGradeSummary(termCode, flag, emptyList(), null, 0, 0, 0, null)

    /** Exam rounds (`action=oriKsap&step=list&xnxq=<term>`). Returned `termCode` may differ from requested term. */
    suspend fun examRounds(session: XqeSession, termCode: String): List<XqeExamRound> = emptyList()

    /** Exam schedule detail (`action=oriKsap&step=detail&xnxq=<listTermCode>&kslc=<roundCode>`). */
    suspend fun examDetail(
        session: XqeSession,
        termCode: String,
        roundCode: String,
    ): List<XqeExamItem> = emptyList()

    /** Student teaching evaluation task list (`action=xspj&step=getdefaulttemplate`). */
    suspend fun studentEvaluationTasks(session: XqeSession): XqeEvaluationTaskList = XqeEvaluationTaskList()

    /** Loads the questionnaire after the same getQjxz precheck used by the official client. */
    suspend fun studentEvaluationForm(
        session: XqeSession,
        task: XqeEvaluationTask,
    ): XqeEvaluationForm = XqeEvaluationForm(emptyList())

    /** Explicit user-confirmed submission only; never called by auto-fill helpers. */
    suspend fun submitStudentEvaluation(
        session: XqeSession,
        task: XqeEvaluationTask,
        answers: Map<String, String>,
    ): XqeEvaluationSubmitResult = XqeEvaluationSubmitResult(false, "当前客户端不支持提交评教")

    /** Teaching building directory for live free-room inquiry (`action=oriKxjs&step=jxl&flag=1`). */
    suspend fun freeRoomBuildings(session: XqeSession): List<XqeClassroomBuilding> = emptyList()

    /** Per-day, per-building 12-period room status matrix (`action=oriKxjs&step=detail&rq=YYYY-MM-DD&jxl=<dm>`). */
    suspend fun buildingFreeRooms(
        session: XqeSession,
        date: String,
        buildingCode: String,
    ): XqeBuildingFreeRoomsResult = XqeBuildingFreeRoomsResult(date = date, buildingCode = buildingCode)

    /** Whole-school teacher / course search (`action=oriCk&step=kc`, 10 items per page). */
    suspend fun searchCoursesAndTeachers(
        session: XqeSession,
        termCode: String,
        keyword: String,
        page: Int = 1,
    ): List<XqeCourseSearchItem> = emptyList()

    /** Weekly timetable of a specific teacher (`action=getKb&step=kbdetail_bz` with `usertype=TEA` and teacher `userId`). */
    suspend fun teacherWeekTimetable(
        session: XqeSession,
        teacherCode: String,
        termCode: String,
        week: Int,
        periods: Map<Int, XqePeriodTime> = emptyMap(),
    ): XqeWeek = XqeWeek(termCode = termCode, week = week, firstMonday = null, maxWeek = 20, days = emptyMap())
}

/**
 * Client for the Xique'er (Qingguo) gateway. It uses the signed request envelope
 * reverse engineered by the kingosoft_api / XiQueEr2ICS projects and verified
 * against the public gateway in December 2026.
 */
class XiqueerApi(
    endpointUrl: String = DEFAULT_GATEWAY,
) : XqeRemote {

    private val endpoint: HttpUrl = endpointUrl.toHttpUrl()
    private val cacheMd5Overrides = java.util.concurrent.ConcurrentHashMap<String, String>()

    override fun refreshedCacheMd5(session: XqeSession): String? =
        cacheMd5Overrides[session.userId]?.takeIf { it != session.cacheMd5 }

    private fun signedForm(raw: String, token: String, appVersion: String): Map<String, String> {
        val nowMs = System.currentTimeMillis()
        return XiqueerCrypto.signedForm(
            raw = raw,
            token = token,
            appVersion = appVersion,
            timestampSeconds = nowMs / 1000,
            echo = "echo" + nowMs.toString().takeLast(8),
        )
    }

    private suspend fun postSigned(raw: String, token: String, appVersion: String): String {
        val form = FormBody.Builder()
        signedForm(raw, token, appVersion).forEach { (key, value) -> form.add(key, value) }
        val request = Request.Builder()
            .url(endpoint)
            .header("User-Agent", "okhttp/3.10.0")
            .post(form.build())
            .build()
        return Http.execute(request)
    }

    private suspend fun getSigned(
        raw: String,
        session: XqeSession,
        appVersion: String = APP_VERSION,
        attempt: Int = 0,
    ): JSONObject {
        val form = signedForm(raw, session.token, appVersion)
        val urlBuilder = endpoint.newBuilder()
        form.forEach { (key, value) -> urlBuilder.addQueryParameter(key, value) }
        val request = Request.Builder()
            .url(urlBuilder.build())
            .header("User-Agent", "okhttp/3.10.0")
            .get()
            .build()
        val body = Http.execute(request).trim()
        if (body.isEmpty()) {
            throw OnlineException("课表接口返回空内容，请确认账号已绑定教务课表或稍后重试")
        }
        val json = runCatching { JSONObject(body) }.getOrElse {
            throw OnlineException("课表服务返回了无法识别的数据")
        }
        val errcode = json.stringOrNull("errcode")
        if (errcode != null && errcode != "0") {
            val message = json.stringOrNull("message") ?: json.stringOrNull("msg") ?: "课表服务返回错误（$errcode）"
            if (isCacheUpdateError(errcode, message) && attempt < 2) {
                val newMd5 = json.optJSONObject("cache")?.let {
                    it.stringOrNull("md5") ?: it.stringOrNull("cacheMd5")
                }?.takeIf { it.length >= 16 }
                if (newMd5 != null) {
                    cacheMd5Overrides[session.userId] = newMd5
                    val retryRaw = raw.split("&").joinToString("&") { pair ->
                        if (pair.startsWith("md5=")) "md5=$newMd5" else pair
                    }
                    if (retryRaw != raw) {
                        return getSigned(retryRaw, session.copy(cacheMd5 = newMd5), appVersion, attempt + 1)
                    }
                }
            }
            throw onlineError(message, errcode.toIntOrNull())
        }
        return json
    }

    /** Official gateway form-POST variant used by write endpoints such as student evaluation. */
    private suspend fun postAuthedJson(
        raw: String,
        session: XqeSession,
        appVersion: String = APP_VERSION,
    ): JSONObject {
        val body = postSigned(raw, session.token, appVersion).trim()
        if (body.isEmpty()) throw OnlineException("喜鹊儿服务返回空内容，请稍后重试")
        val json = runCatching { JSONObject(body) }.getOrElse {
            throw OnlineException("喜鹊儿服务返回了无法识别的数据")
        }
        val errcode = json.stringOrNull("errcode")
        if (errcode != null && errcode != "0") {
            val message = json.stringOrNull("message") ?: json.stringOrNull("msg") ?: "喜鹊儿服务返回错误（$errcode）"
            throw onlineError(message, errcode.toIntOrNull())
        }
        return json
    }

    private fun isCacheUpdateError(errcode: String?, message: String): Boolean =
        errcode == "-3" || message.contains("缓存需要更新") || message.contains("接口缓存")

    private fun onlineError(message: String, code: Int?): OnlineException {
        val lower = message.lowercase()
        val expired = code == -1 ||
            listOf("口令失败", "过期", "失效", "token", "重新登录", "未登录").any { lower.contains(it) }
        return OnlineException(message, code = code, sessionExpired = expired)
    }

    override suspend fun schools(): List<XqeSchool> {
        val form = FormBody.Builder()
            .add("action", "getAgent")
            .add("xxmc", "")
            .add("appver", APP_VERSION)
            .build()
        val request = Request.Builder()
            .url(endpoint)
            .header("User-Agent", "okhttp/3.10.0")
            .post(form)
            .build()
        val body = Http.execute(request)
        return parseXqeSchools(body)
    }

    override suspend fun login(schoolCode: String, account: String, rawPassword: String): XqeSession {
        var lastMessage = "登录失败"
        for (version in VERSION_CANDIDATES) {
            val pairs = listOf(
                "loginId" to account.trim(),
                "xxdm" to schoolCode.trim(),
                "pwd" to XiqueerCrypto.jsEscape(rawPassword),
                "pwdsfzm" to "1",
                "action" to "getLoginInfoNew",
                "zddl" to "1",
                "isky" to "1",
                "sjbz" to "",
                "sswl" to "",
                "sjxh" to "MI 8",
                "os" to "Android",
                "xtbb" to "10",
                "loginmode" to "0",
                "appver" to version,
            )
            val raw = pairs.joinToString("&") { "${it.first}=${it.second}" }
            val response = postSigned(raw, token = "00000", appVersion = version).trim()
            if (response.isEmpty()) {
                lastMessage = "登录响应为空，请稍后重试"
                continue
            }
            if (response.startsWith("{")) {
                val json = runCatching { JSONObject(response) }.getOrNull()
                lastMessage = json?.stringOrNull("message") ?: json?.stringOrNull("msg") ?: "登录失败"
                if (looksLikeVersionGate(lastMessage)) continue
                throw OnlineException(lastMessage)
            }
            val plain = runCatching { XiqueerCrypto.decryptLoginResponse(response) }.getOrElse {
                throw OnlineException("登录响应解析失败，请稍后重试")
            }
            val json = runCatching { JSONObject(plain) }.getOrElse {
                throw OnlineException("登录响应解析失败，请稍后重试")
            }
            val flag = json.stringOrNull("flag")
            if (flag == "0") {
                val userId = json.stringOrNull("userid") ?: json.stringOrNull("userId")
                    ?: throw OnlineException("登录响应缺少用户编号")
                val token = json.stringOrNull("token") ?: throw OnlineException("登录响应缺少会话令牌")
                val userType = json.stringOrNull("usertype") ?: "STU"
                val cacheMd5 = json.optJSONObject("cache")?.stringOrNull("md5").orEmpty()
                return XqeSession(
                    schoolCode = json.stringOrNull("xxdm") ?: schoolCode.trim(),
                    schoolName = json.stringOrNull("xxmc").orEmpty(),
                    account = account.trim(),
                    userId = userId,
                    userType = userType,
                    uuid = json.stringOrNull("uuid") ?: userId,
                    token = token,
                    name = json.stringOrNull("xm").orEmpty(),
                    cacheMd5 = cacheMd5,
                    serviceUrl = json.stringOrNull("serviceUrl").orEmpty(),
                    className = json.stringOrNull("bjmc")
                        ?: json.stringOrNull("xzbmc")
                        ?: json.stringOrNull("className").orEmpty(),
                )
            }
            lastMessage = json.stringOrNull("msg") ?: json.stringOrNull("memo") ?: "登录失败"
            if (!looksLikeVersionGate(lastMessage)) throw OnlineException(lastMessage)
        }
        throw OnlineException(lastMessage)
    }

    private fun looksLikeVersionGate(message: String): Boolean =
        listOf("更新", "升级", "版本").any { message.contains(it) }

    private fun authedRaw(session: XqeSession, pairs: List<Pair<String, String>>): String {
        val result = pairs.toMutableList()
        val keys = result.map { it.first }.toMutableSet()
        result.add("xqerxm" to XiqueerCrypto.jsEscape(session.name))
        if ("uuid" !in keys) result.add("uuid" to session.uuid)
        result.add("md5" to (cacheMd5Overrides[session.userId] ?: session.cacheMd5))
        if ("userId" !in keys) {
            result.add("userId" to session.userId)
            keys.add("userId")
        }
        if ("usertype" !in keys) result.add("usertype" to session.userType)
        return result.joinToString("&") { "${it.first}=${it.second}" }
    }

    override suspend fun terms(session: XqeSession): List<XqeTerm> {
        val primary = authedRaw(
            session,
            listOf(
                "userId" to session.userId,
                "usertype" to session.userType,
                "action" to "getXtgn",
                "step" to "xnxq",
            ),
        )
        val json = getSigned(primary, session)
        val terms = parseXqeTerms(json)
        if (terms.isNotEmpty()) return terms

        val fallback = authedRaw(
            session,
            listOf(
                "userId" to session.userId,
                "usertype" to session.userType,
                "action" to "getKb",
                "step" to "xnxq",
            ),
        )
        return parseXqeTerms(getSigned(fallback, session))
    }

    override suspend fun periodTimes(session: XqeSession): Map<Int, XqePeriodTime> {
        val sources = listOf(
            "action" to "jwsj",
            "action" to "sksj",
        )
        val steps = listOf("gettime", "obtainSksj")
        for (index in sources.indices) {
            val raw = authedRaw(
                session,
                listOf(
                    "action" to sources[index].second,
                    "step" to steps[index],
                    "userId" to session.userId,
                    "usertype" to session.userType,
                ),
            )
            val json = try {
                getSigned(raw, session)
            } catch (e: CancellationException) {
                throw e
            } catch (e: OnlineException) {
                if (e.sessionExpired) throw e
                null
            } catch (_: Throwable) {
                null
            } ?: continue
            val parsed = parseXqePeriods(json.opt("sksj"))
            if (parsed.isNotEmpty()) return parsed
        }
        return DEFAULT_XQE_PERIODS
    }

    override suspend fun weekTimetable(
        session: XqeSession,
        termCode: String,
        week: Int,
        periods: Map<Int, XqePeriodTime>,
    ): XqeWeek {
        val raw = authedRaw(
            session,
            listOf(
                "usertype" to session.userType,
                "action" to "getKb",
                "step" to "kbdetail_bz",
                "bjdm" to "",
                "jsdm" to "",
                "xnxq" to termCode,
                "week" to week.toString(),
                "userId" to session.userId,
                "channel" to "jrkb",
            ),
        )
        val json = getSigned(raw, session)
        return parseXqeWeek(json, termCode, week, periods.ifEmpty { DEFAULT_XQE_PERIODS })
    }

    override suspend fun gradeTerms(session: XqeSession): List<XqeTerm> {
        val raw = authedRaw(
            session,
            listOf(
                "action" to "getStucj",
                "step" to "xnxq",
                "userId" to session.userId,
                "usertype" to session.userType,
            ),
        )
        return parseXqeTerms(getSigned(raw, session))
    }

    override suspend fun grades(
        session: XqeSession,
        termCode: String,
        flag: XqeGradeFlag,
    ): XqeGradeSummary {
        val raw = authedRaw(
            session,
            listOf(
                "flag" to flag.value,
                "xnxq" to termCode,
                "action" to "getStucj",
                "usertype" to session.userType,
                "step" to "detail",
                "userId" to session.userId,
                "sfid" to session.userId,
                "uuid" to session.uuid,
            ),
        )
        return parseXqeGrades(getSigned(raw, session), termCode = termCode, flag = flag)
    }

    override suspend fun examRounds(session: XqeSession, termCode: String): List<XqeExamRound> {
        val raw = authedRaw(
            session,
            listOf(
                "xnxq" to termCode,
                "action" to "oriKsap",
                "step" to "list",
                "userId" to session.userId,
                "usertype" to session.userType,
            ),
        )
        return parseXqeExamRounds(getSigned(raw, session))
    }

    override suspend fun examDetail(
        session: XqeSession,
        termCode: String,
        roundCode: String,
    ): List<XqeExamItem> {
        val raw = authedRaw(
            session,
            listOf(
                "xnxq" to termCode,
                "kslc" to roundCode,
                "action" to "oriKsap",
                "step" to "detail",
                "userId" to session.userId,
                "usertype" to session.userType,
            ),
        )
        return parseXqeExams(getSigned(raw, session))
    }

    override suspend fun studentEvaluationTasks(session: XqeSession): XqeEvaluationTaskList {
        val raw = authedRaw(
            session,
            listOf(
                "lcid" to "xspj",
                "xxdm" to session.schoolCode,
                "yhzh" to session.account,
                "action" to "xspj",
                "usertype" to session.userType,
                "step" to "getdefaulttemplate",
                "userId" to session.userId,
                "systemsource" to "jw",
            ),
        )
        return parseXqeEvaluationTasks(postAuthedJson(raw, session))
    }

    override suspend fun studentEvaluationForm(
        session: XqeSession,
        task: XqeEvaluationTask,
    ): XqeEvaluationForm {
        val hide = encodeXqeEvaluationHideKey(task.hideKey)
        val base = listOf(
            "hidekey" to hide,
            "usertype" to session.userType,
            "action" to "xspj",
            "userId" to session.userId,
            "systemsource" to "jw",
        )
        val precheckRaw = authedRaw(
            session,
            base + listOf(
                "step" to "getQjxz",
                "dataset" to "%7B%7D",
            ),
        )
        val precheck = postAuthedJson(precheckRaw, session)
        if (precheck.optString("flag") != "1") {
            val message = precheck.stringOrNull("msg").orEmpty().ifBlank { "当前无法进入该教师的评教问卷" }
            throw OnlineException(message)
        }
        val raw = authedRaw(
            session,
            base + listOf(
                "step" to "getXq",
                "dataset" to "",
            ),
        )
        return parseXqeEvaluationForm(postAuthedJson(raw, session))
    }

    override suspend fun submitStudentEvaluation(
        session: XqeSession,
        task: XqeEvaluationTask,
        answers: Map<String, String>,
    ): XqeEvaluationSubmitResult {
        val hideValues = task.hideKey
        val raw = authedRaw(
            session,
            listOf(
                "hidekey" to encodeXqeEvaluationHideKey(hideValues),
                "usertype" to session.userType,
                "action" to "xspj",
                "step" to "submitgetTj",
                "userId" to session.userId,
                "dataset" to encodeXqeEvaluationForm(answers),
                "systemsource" to "jw",
            ),
        )
        return parseXqeEvaluationSubmitResult(postAuthedJson(raw, session))
    }

    override suspend fun freeRoomBuildings(session: XqeSession): List<XqeClassroomBuilding> {
        val raw = authedRaw(
            session,
            listOf(
                "action" to "oriKxjs",
                "step" to "jxl",
                "flag" to "1",
                "userId" to session.userId,
                "usertype" to session.userType,
            ),
        )
        return parseXqeClassroomBuildings(getSigned(raw, session))
    }

    override suspend fun buildingFreeRooms(
        session: XqeSession,
        date: String,
        buildingCode: String,
    ): XqeBuildingFreeRoomsResult {
        val cleanDate = date.trim()
        val cleanBuilding = buildingCode.trim()
        val raw = authedRaw(
            session,
            listOf(
                "action" to "oriKxjs",
                "step" to "detail",
                "rq" to cleanDate,
                "jxl" to cleanBuilding,
                "userId" to session.userId,
                "usertype" to session.userType,
            ),
        )
        return parseXqeBuildingFreeRooms(
            json = getSigned(raw, session),
            date = cleanDate,
            buildingCode = cleanBuilding,
        )
    }

    override suspend fun searchCoursesAndTeachers(
        session: XqeSession,
        termCode: String,
        keyword: String,
        page: Int,
    ): List<XqeCourseSearchItem> {
        val cleanTerm = termCode.trim()
        val xn = cleanTerm.take(4)
        val xq = cleanTerm.drop(4).ifBlank { "0" }
        val escaped = XiqueerCrypto.jsEscape(keyword.trim())
        val raw = authedRaw(
            session,
            listOf(
                "action" to "oriCk",
                "step" to "kc",
                "xnxq" to cleanTerm,
                "xn" to xn,
                "xq" to xq,
                "cs" to escaped,
                "cxnr" to escaped,
                "page" to page.coerceAtLeast(1).toString(),
                "userId" to session.userId,
                "usertype" to session.userType,
            ),
        )
        return parseXqeCourseSearch(getSigned(raw, session))
    }

    override suspend fun teacherWeekTimetable(
        session: XqeSession,
        teacherCode: String,
        termCode: String,
        week: Int,
        periods: Map<Int, XqePeriodTime>,
    ): XqeWeek {
        val cleanTeacher = teacherCode.trim()
        val schoolPrefix = session.schoolCode.trim()
            .ifBlank { session.userId.substringBefore('_').trim() }
        val teacherUserId = if (cleanTeacher.contains('_') || schoolPrefix.isBlank()) {
            cleanTeacher
        } else {
            "${schoolPrefix}_$cleanTeacher"
        }
        val raw = authedRaw(
            session,
            listOf(
                "usertype" to "TEA",
                "action" to "getKb",
                "step" to "kbdetail_bz",
                "bjdm" to "",
                "jsdm" to "",
                "xnxq" to termCode.trim(),
                "week" to week.coerceAtLeast(1).toString(),
                "userId" to teacherUserId,
                "channel" to "jrkb",
            ),
        )
        val json = getSigned(raw, session)
        return parseXqeWeek(json, termCode.trim(), week.coerceAtLeast(1), periods.ifEmpty { DEFAULT_XQE_PERIODS })
    }

    companion object {
        const val APP_VERSION = "2.6.452"
        const val DEFAULT_GATEWAY = "https://api.xiqueer.com/manager/wap/wapController.jsp"
        private val VERSION_CANDIDATES = listOf("2.6.452", "2.6.500", "2.6.600", "2.7.0", "2.6.455", "2.6.459")
    }
}
