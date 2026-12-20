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

    companion object {
        const val APP_VERSION = "2.6.452"
        const val DEFAULT_GATEWAY = "https://api.xiqueer.com/manager/wap/wapController.jsp"
        private val VERSION_CANDIDATES = listOf("2.6.452", "2.6.500", "2.6.600", "2.7.0")
    }
}
