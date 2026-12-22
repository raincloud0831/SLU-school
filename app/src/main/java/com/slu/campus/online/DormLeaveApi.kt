package com.slu.campus.online

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.bouncycastle.crypto.encodings.PKCS1Encoding
import org.bouncycastle.crypto.engines.RSAEngine
import org.bouncycastle.crypto.util.PrivateKeyFactory
import org.bouncycastle.crypto.util.PublicKeyFactory
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.SocketTimeoutException
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * RSA helper matching Hikvision eportal (`JSEncrypt` 2048-bit PKCS1v1.5) and
 * clpcs `gc` header (client-ephemeral RSA-1024 public key + private decrypt).
 *
 * Uses BouncyCastle's lightweight RSAEngine + PKCS1Encoding so encryption and
 * decryption behave identically across Android OEM JCA providers and JVM tests.
 */
internal object DormRsaCodec {
    fun encryptWithSpkiPublicKey(plainText: String, spkiBase64: String): String {
        val cleanKey = spkiBase64
            .replace("-----BEGIN PUBLIC KEY-----", "")
            .replace("-----END PUBLIC KEY-----", "")
            .replace(Regex("\\s+"), "")
        val keyBytes = Base64.getDecoder().decode(cleanKey)
        val pubParam = PublicKeyFactory.createKey(keyBytes)
        val engine = PKCS1Encoding(RSAEngine())
        engine.init(true, pubParam)
        val input = plainText.toByteArray(Charsets.UTF_8)
        val encrypted = engine.processBlock(input, 0, input.size)
        return Base64.getEncoder().encodeToString(encrypted)
    }

    fun generateEphemeralKeyPair(): KeyPair {
        val gen = KeyPairGenerator.getInstance("RSA")
        gen.initialize(1024)
        return gen.generateKeyPair()
    }

    fun encodePublicKeyBase64(keyPair: KeyPair): String =
        Base64.getEncoder().encodeToString(keyPair.public.encoded)

    fun decryptOrRaw(cipherBase64: String, keyPair: KeyPair): String {
        val clean = cipherBase64.trim()
        if (clean.isBlank()) return ""
        return runCatching {
            val bytes = Base64.getDecoder().decode(clean)
            val privParam = PrivateKeyFactory.createKey(keyPair.private.encoded)
            val engine = PKCS1Encoding(RSAEngine())
            engine.init(false, privParam)
            val plain = engine.processBlock(bytes, 0, bytes.size)
            String(plain, Charsets.UTF_8)
        }.getOrDefault(clean)
    }
}

/**
 * Native client for 安徽三联学院 宿舍考勤 / 外出报备系统 (`sskq.ahzhuke.cn`,
 * Hikvision Infovision iColleges-Safety + CLPCS).
 *
 * - Keeps all session cookies strictly in memory (`DormCookieJar`).
 * - Never logs passwords, cookies, or personal identifiers.
 * - Write/submit calls (`submitLeaveApply`, `cancelLeave`, `requestPass`) are
 *   guarded by [allowLiveWriteSubmit] (defaults to `false` for test safety;
 *   production ViewModel passes `true` behind user confirmation dialogs).
 */
class DormLeaveApi(
    private val baseUrl: String = DormDefaults.BASE_URL,
    private val allowLiveWriteSubmit: Boolean = false,
) : DormLeaveRemote {

    private val cookieJar = DormCookieJar()
    private val client: OkHttpClient = Http.client.newBuilder()
        .cookieJar(cookieJar)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val gcKeyPair: KeyPair by lazy { DormRsaCodec.generateEphemeralKeyPair() }
    private val gcHeaderValue: String by lazy { DormRsaCodec.encodePublicKeyBase64(gcKeyPair) }

    override fun clearSession() {
        cookieJar.clear()
    }

    override suspend fun login(account: String, password: String, verifyCode: String?): DormSession {
        val cleanAccount = account.trim()
        if (cleanAccount.isBlank()) throw OnlineException("请输入学号 / 账号")
        if (password.isBlank()) throw OnlineException("请输入密码")

        // Keep cookies if submitting captcha on an existing challenge; reset on fresh login.
        if (verifyCode.isNullOrBlank()) {
            cookieJar.clear()
            // Establish initial portal cookie context.
            runCatching {
                executeRaw(
                    Request.Builder()
                        .url("$baseUrl/portal/mobile/login?service=${DormDefaults.SERVICE_URL}")
                        .header("User-Agent", DormDefaults.USER_AGENT)
                        .get()
                        .build(),
                )
            }
        }

        // 1. Fetch RSA-2048 public key (Referer header required by portal CSRF filter).
        val keyJson = getJson("$baseUrl/portal/front/public/key", referer = loginReferer())
        assertSuccessCode(keyJson, "获取登录公钥失败")
        val publicKey = keyJson.optJSONObject("data")?.string("publicKey").orEmpty().trim()
        if (publicKey.isBlank()) throw OnlineException("登录公钥获取异常，请稍后重试")

        // 2. RSA-PKCS1v1.5 encrypt account & password.
        val encUser = runCatching { DormRsaCodec.encryptWithSpkiPublicKey(cleanAccount, publicKey) }
            .getOrElse { throw OnlineException("账号加密失败，请稍后重试") }
        val encPwd = runCatching { DormRsaCodec.encryptWithSpkiPublicKey(password, publicKey) }
            .getOrElse { throw OnlineException("密码加密失败，请稍后重试") }

        val body = JSONObject()
            .put("userName", encUser)
            .put("password", encPwd)
            .put("loginType", "u0")
            .put("language", "zh_CN")
            .put("serviceUrl", serviceUrl())
            .put("pwdLevel", DormValidation.computePasswordLevel(password))
        val cleanCode = verifyCode?.trim().orEmpty()
        if (cleanCode.isNotBlank()) {
            body.put("verifyCode", cleanCode)
        }

        val loginJson = postJson("$baseUrl/portal/front/mobile/login", body, referer = loginReferer())
        val code = loginJson.string("code")
        val msg = loginJson.string("msg").ifBlank { "登录失败，请检查账号和密码" }
        val dataObj = loginJson.optJSONObject("data")
        val needCaptcha = dataObj?.optBoolean("needVerifyCode", false) == true
        if (code != "0") {
            if (needCaptcha) {
                val challenge = runCatching { fetchCaptcha(cleanAccount) }.getOrNull()
                if (challenge != null && challenge.base64Image.isNotBlank()) {
                    throw DormCaptchaRequiredException(msg, challenge)
                }
            }
            throw OnlineException(msg)
        }

        // 3. Complete CAS ticket redirect to establish HttpOnly cookies.
        val redirectUrl = extractLoginRedirectUrl(loginJson)
        if (redirectUrl.isNotBlank()) {
            val resolved = resolveUrl(redirectUrl)
            executeRaw(
                Request.Builder()
                    .url(resolved)
                    .header("User-Agent", DormDefaults.USER_AGENT)
                    .header("Referer", loginReferer())
                    .get()
                    .build(),
            )
        }

        // 4. Warm CLPCS context (may perform an internal CAS hop to set clpcs session cookies).
        runCatching {
            executeRaw(
                Request.Builder()
                    .url("$baseUrl/clpcs/h5/page/parentManage/inOutSchoolRecordManage?type=school&portal=true")
                    .header("User-Agent", DormDefaults.USER_AGENT)
                    .header("Referer", "$baseUrl/portal/mobile/mobileIndex")
                    .get()
                    .build(),
            )
        }

        // 5. Fetch person profile & campus context.
        val personInfoJson = runCatching {
            getJson("$baseUrl/portal/front/mobile/index/getPersonInfo", referer = "$baseUrl/portal/mobile/mobileIndex")
        }.getOrNull()
        val currentPersonJson = runCatching {
            getJson("$baseUrl/clpcs/ui/leavingFlow/v1/currentPerson", referer = applyReferer())
        }.getOrNull()

        val session = parseSessionFromResponses(
            account = cleanAccount,
            personInfoJson = personInfoJson,
            currentPersonJson = currentPersonJson,
            campusOption = null,
        )
        val campuses = runCatching { fetchCampuses(session.effectivePersonId) }.getOrDefault(emptyList())
        return session.copy(
            campusId = campuses.firstOrNull()?.value.orEmpty(),
            campusName = campuses.firstOrNull()?.label.orEmpty(),
        )
    }

    override suspend fun fetchCaptcha(account: String): DormCaptchaChallenge {
        val cleanAccount = account.trim()
        val body = JSONObject().put("accountName", cleanAccount)
        val resp = postJson("$baseUrl/portal/front/mobile/user/verifyCode", body, referer = loginReferer())
        assertSuccessCode(resp, "获取图形验证码失败")
        val data = resp.optJSONObject("data")
            ?: throw OnlineException("未返回验证码图片，请稍后重试")
        val b64 = data.string("base64Image")
        if (b64.isBlank()) throw OnlineException("验证码图片为空，请点击重试")
        return DormCaptchaChallenge(
            base64Image = b64,
            verifyCodeId = data.string("verifyCodeId"),
        )
    }

    override suspend fun fetchOverview(sessionHint: DormSession): DormOverviewSnapshot {
        // Ensure clpcs session cookies are warmed if coming from portal.
        val currentPersonJson = getJson(
            "$baseUrl/clpcs/ui/leavingFlow/v1/currentPerson",
            referer = applyReferer(),
        )
        assertSuccessCode(currentPersonJson, "获取当前学生信息失败")

        val baseSession = parseSessionFromResponses(
            account = sessionHint.account,
            personInfoJson = null,
            currentPersonJson = currentPersonJson,
            campusOption = null,
            fallback = sessionHint,
        )

        val leaveTypesJson = getJson(
            "$baseUrl/clpcs/ui/leavingFlow/v1/leaveTypes",
            referer = applyReferer(),
        )
        assertSuccessCode(leaveTypesJson, "获取报备类型失败")
        val leaveTypes = parseLeaveTypes(leaveTypesJson)

        val campuses = runCatching { fetchCampuses(baseSession.effectivePersonId) }.getOrDefault(emptyList())
        val updatedSession = baseSession.copy(
            campusId = campuses.firstOrNull()?.value ?: baseSession.campusId,
            campusName = campuses.firstOrNull()?.label ?: baseSession.campusName,
        )

        val leavingOneJson = runCatching {
            getJson(
                "$baseUrl/clpcs/h5/v1/studentAccess/get/leavingOne?type=1&_t=${System.currentTimeMillis()}",
                referer = hubReferer(),
                extraHeaders = mapOf("gc" to gcHeaderValue),
            )
        }.getOrNull()
        val (latestRecord, totalCount) = if (leavingOneJson != null && leavingOneJson.string("code") == "0") {
            parseLeavingOne(leavingOneJson)
        } else {
            null to 0
        }

        return DormOverviewSnapshot(
            session = updatedSession,
            leaveTypes = leaveTypes,
            campuses = campuses,
            latestRecord = latestRecord,
            totalCount = totalCount,
        )
    }

    override suspend fun fetchRecords(pageNo: Int, pageSize: Int, type: String): DormLeavePageResult {
        val body = JSONObject()
            .put("leavingName", "")
            .put("pageNo", pageNo.coerceAtLeast(1))
            .put("pageSize", pageSize.coerceIn(1, 50))
            .put("type", type.ifBlank { "1" })
        val json = postJson(
            "$baseUrl/clpcs/h5/v1/studentAccess/get/leavingPage",
            body,
            referer = "$baseUrl/clpcs/h5/page/leavingRecord?type=$type",
            extraHeaders = mapOf("gc" to gcHeaderValue),
        )
        assertSuccessCode(json, "获取报备记录失败")
        return parseLeavingPage(json, pageNo.coerceAtLeast(1))
    }

    override suspend fun submitLeaveApply(payload: DormApplyPayload) {
        val validationError = DormValidation.validateApply(payload)
        if (validationError != null) throw OnlineException(validationError)
        if (!allowLiveWriteSubmit) {
            throw OnlineException("测试保护已开启：提交请求已在本地拦截，未发送到学校服务器")
        }
        val body = buildApplyRequestBody(payload)
        val json = postJson(
            "$baseUrl/clpcs/ui/leavingFlow/v1/apply",
            body,
            referer = applyReferer(),
        )
        assertSuccessCode(json, "提交外出报备失败")
    }

    override suspend fun cancelLeave(recordId: String) {
        val cleanId = recordId.trim()
        if (cleanId.isBlank()) throw OnlineException("记录编号无效")
        if (!allowLiveWriteSubmit) {
            throw OnlineException("测试保护已开启：销假请求已在本地拦截，未发送到学校服务器")
        }
        val url = "$baseUrl/clpcs/h5/v1/operation/cancelLeave?recordId=${encodeQuery(cleanId)}"
        val json = getJson(url, referer = hubReferer())
        assertSuccessCode(json, "销假失败")
    }

    override suspend fun requestPass(recordId: String) {
        val cleanId = recordId.trim()
        if (cleanId.isBlank()) throw OnlineException("记录编号无效")
        if (!allowLiveWriteSubmit) {
            throw OnlineException("测试保护已开启：刷新通行权限请求已在本地拦截，未发送到学校服务器")
        }
        val url = "$baseUrl/clpcs/h5/v1/operation/reqPass?recordId=${encodeQuery(cleanId)}"
        val json = getJson(url, referer = hubReferer())
        assertSuccessCode(json, "请求刷新通行权限失败")
    }

    private suspend fun fetchCampuses(personId: String): List<DormCampusOption> {
        if (personId.isBlank()) return emptyList()
        val body = JSONObject()
            .put("applicant_type", "0")
            .put("applicant_id", personId)
            .put("leaving_id", personId)
        val json = postJson("$baseUrl/clpcs/ui/leavingFlow/v1/regions", body, referer = applyReferer())
        if (json.string("code") != "0") return emptyList()
        return parseCampuses(json)
    }

    private suspend fun getJson(
        url: String,
        referer: String,
        extraHeaders: Map<String, String> = emptyMap(),
    ): JSONObject {
        val builder = Request.Builder()
            .url(url)
            .header("User-Agent", DormDefaults.USER_AGENT)
            .header("Accept", "application/json, text/plain, */*")
            .header("Referer", referer)
            .header("X-Requested-With", "XMLHttpRequest")
            .get()
        extraHeaders.forEach { (k, v) -> builder.header(k, v) }
        val raw = executeRaw(builder.build())
        return parseCheckedJson(raw)
    }

    private suspend fun postJson(
        url: String,
        body: JSONObject,
        referer: String,
        extraHeaders: Map<String, String> = emptyMap(),
    ): JSONObject {
        val builder = Request.Builder()
            .url(url)
            .header("User-Agent", DormDefaults.USER_AGENT)
            .header("Accept", "application/json, text/plain, */*")
            .header("Content-Type", "application/json;charset=UTF-8")
            .header("Origin", baseUrl.trimEnd('/'))
            .header("Referer", referer)
            .header("X-Requested-With", "XMLHttpRequest")
            .post(body.toString().toRequestBody(JSON_MEDIA_TYPE))
        extraHeaders.forEach { (k, v) -> builder.header(k, v) }
        val raw = executeRaw(builder.build())
        return parseCheckedJson(raw)
    }

    private data class RawHttpResponse(
        val status: Int,
        val finalUrl: String,
        val refreshUrlHeader: String,
        val body: String,
    )

    private suspend fun executeRaw(request: Request): RawHttpResponse = suspendCancellableCoroutine { cont ->
        val call = client.newCall(request)
        cont.invokeOnCancellation { call.cancel() }
        call.enqueue(
            object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (!cont.isActive) return
                    val mapped = if (e is SocketTimeoutException) {
                        OnlineException("宿舍考勤服务请求超时，请检查网络后重试")
                    } else {
                        OnlineException("无法连接宿舍考勤服务器，请检查网络后重试")
                    }
                    cont.resumeWithException(mapped)
                }

                override fun onResponse(call: Call, response: Response) {
                    try {
                        response.use { resp ->
                            val text = resp.body?.string().orEmpty()
                            val raw = RawHttpResponse(
                                status = resp.code,
                                finalUrl = resp.request.url.toString(),
                                refreshUrlHeader = resp.header("refresh-url").orEmpty(),
                                body = text,
                            )
                            if (cont.isActive) cont.resume(raw)
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: IOException) {
                        if (cont.isActive) {
                            cont.resumeWithException(OnlineException("读取宿舍考勤响应失败，请稍后重试"))
                        }
                    }
                }
            },
        )
    }

    private fun parseCheckedJson(raw: RawHttpResponse): JSONObject {
        if (raw.status == 401 || raw.status == 403) {
            throw OnlineException("智慧校园登录状态已失效，请重新登录", code = raw.status, sessionExpired = true)
        }
        if (raw.finalUrl.contains("/portal/mobile/login", ignoreCase = true) ||
            raw.refreshUrlHeader.contains("/login", ignoreCase = true)
        ) {
            throw OnlineException("智慧校园会话已过期，请重新登录", sessionExpired = true)
        }
        val trimmed = raw.body.trim()
        if (trimmed.startsWith("<!DOCTYPE", ignoreCase = true) || trimmed.startsWith("<html", ignoreCase = true)) {
            throw OnlineException("智慧校园会话已过期，请重新登录", sessionExpired = true)
        }
        if (raw.status !in 200..299) {
            throw OnlineException("宿舍考勤服务暂时不可用（HTTP ${raw.status}）", code = raw.status)
        }
        val json = runCatching { JSONObject(trimmed) }.getOrNull()
            ?: throw OnlineException("宿舍考勤服务返回了异常格式，请稍后重试")
        // Hikvision CLPCS uses errorCode + refresh-url header for expired CAS sessions.
        if (raw.refreshUrlHeader.isNotBlank() && json.string("code") != "0") {
            throw OnlineException("智慧校园会话已过期，请重新登录", sessionExpired = true)
        }
        return json
    }

    private fun assertSuccessCode(json: JSONObject, fallbackMessage: String) {
        val code = json.string("code")
        if (code == "0") return
        val msg = json.string("msg").ifBlank { json.string("message") }.ifBlank { fallbackMessage }
        val expired = code.equals("0x00000401", ignoreCase = true) ||
            msg.contains("登录失效") || msg.contains("未登录") || msg.contains("会话过期")
        throw OnlineException(msg, sessionExpired = expired)
    }

    private fun resolveUrl(target: String): String {
        if (target.startsWith("http://") || target.startsWith("https://")) return target
        val base = baseUrl.trimEnd('/')
        return if (target.startsWith("/")) "$base$target" else "$base/$target"
    }

    private fun loginReferer(): String = "${baseUrl.trimEnd('/')}/portal/mobile/login?service=${serviceUrl()}"
    private fun serviceUrl(): String =
        if (baseUrl.trimEnd('/') == DormDefaults.BASE_URL) DormDefaults.SERVICE_URL else "${baseUrl.trimEnd('/')}/portal/"
    private fun hubReferer(): String = "${baseUrl.trimEnd('/')}/clpcs/h5/page/parentManage/inOutSchoolRecordManage?type=school&portal=true"
    private fun applyReferer(): String = "${baseUrl.trimEnd('/')}/clpcs/h5/page/front/leavingManageNative/apply?mode=report"

    private fun encodeQuery(raw: String): String =
        java.net.URLEncoder.encode(raw, Charsets.UTF_8.name())

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        fun buildApplyRequestBody(payload: DormApplyPayload): JSONObject = JSONObject()
            .put("leavingId", payload.leavingId.trim())
            .put("typeId", payload.typeId.trim())
            .put("beginTime", payload.beginTime.trim())
            .put("finishTime", payload.finishTime.trim())
            .put("leavingReason", payload.leavingReason.trim())
            .put("flowNeedApproval", payload.flowNeedApproval)

        fun extractLoginRedirectUrl(loginJson: JSONObject): String {
            return when (val rawData: Any? = loginJson.opt("data")) {
                null -> ""
                is String -> rawData.trim()
                is JSONObject -> rawData.string("url").ifBlank { rawData.string("redirectUrl") }
                else -> ""
            }
        }

        fun parseSessionFromResponses(
            account: String,
            personInfoJson: JSONObject?,
            currentPersonJson: JSONObject?,
            campusOption: DormCampusOption?,
            fallback: DormSession? = null,
        ): DormSession {
            val pData = personInfoJson?.optJSONObject("data")
            val pInfo = pData?.optJSONObject("personInfo")
            val cData = currentPersonJson?.optJSONObject("data")

            val userId = cData?.string("personId").orEmpty()
                .ifBlank { pData?.string("userId").orEmpty() }
                .ifBlank { fallback?.userId.orEmpty() }
            val personId = cData?.string("personId").orEmpty()
                .ifBlank { pData?.string("personId").orEmpty() }
                .ifBlank { pInfo?.string("personId").orEmpty() }
                .ifBlank { fallback?.personId.orEmpty() }
            val personName = cData?.string("name").orEmpty()
                .ifBlank { pInfo?.string("personName").orEmpty() }
                .ifBlank { fallback?.personName.orEmpty() }
            val orgId = cData?.string("orgId").orEmpty()
                .ifBlank { pInfo?.string("orgIndexCode").orEmpty() }
                .ifBlank { fallback?.orgId.orEmpty() }
            val orgPathName = cData?.string("orgPathName").orEmpty()
                .ifBlank { pInfo?.string("orgPathName").orEmpty() }
                .ifBlank { fallback?.orgPathName.orEmpty() }

            return DormSession(
                account = account.ifBlank { fallback?.account.orEmpty() },
                userId = userId,
                personId = personId,
                personName = personName,
                orgId = orgId,
                orgPathName = orgPathName,
                campusId = campusOption?.value ?: fallback?.campusId.orEmpty(),
                campusName = campusOption?.label ?: fallback?.campusName.orEmpty(),
                schoolName = fallback?.schoolName?.ifBlank { DormDefaults.SCHOOL_NAME } ?: DormDefaults.SCHOOL_NAME,
            )
        }

        fun parseLeaveTypes(json: JSONObject): List<DormLeaveType> {
            val array: JSONArray = json.optJSONArray("data") ?: return emptyList()
            return array.objects().mapNotNull { obj ->
                val typeId = obj.string("typeId").ifBlank { obj.string("modelDataId") }
                val typeName = obj.string("typeName")
                val enable = obj.string("enable", "1") == "1"
                val isDel = obj.string("isDel", "0") == "1"
                if (typeId.isBlank() || typeName.isBlank() || !enable || isDel) return@mapNotNull null
                DormLeaveType(
                    typeId = typeId,
                    typeName = typeName,
                    sort = obj.int("sort", 0),
                    enable = enable,
                    isDel = isDel,
                )
            }.sortedBy { it.sort }
        }

        fun parseCampuses(json: JSONObject): List<DormCampusOption> {
            val data = json.optJSONObject("data") ?: return emptyList()
            val selected = data.string("selected")
            val list = data.optJSONArray("list")?.objects().orEmpty().mapNotNull { obj ->
                val value = obj.string("value")
                val label = obj.string("label")
                if (value.isBlank() || label.isBlank()) null else DormCampusOption(value = value, label = label)
            }
            if (selected.isBlank()) return list
            return list.sortedByDescending { it.value == selected }
        }

        fun parseLeavingOne(json: JSONObject): Pair<DormLeaveRecord?, Int> {
            val data = json.optJSONObject("data") ?: return null to 0
            val count = data.int("count", 0).coerceAtLeast(0)
            val id = data.string("id")
            if (id.isBlank()) return null to count
            return parseRecordObject(data) to count
        }

        fun parseLeavingPage(json: JSONObject, fallbackPageNo: Int = 1): DormLeavePageResult {
            val data = json.optJSONObject("data")
                ?: return DormLeavePageResult(emptyList(), 0, fallbackPageNo, 0)
            val records = data.optJSONArray("records")?.objects().orEmpty()
                .map(::parseRecordObject)
                .filter { it.id.isNotBlank() || it.flowId.isNotBlank() || it.leavingReason.isNotBlank() }
            return DormLeavePageResult(
                records = records,
                total = data.int("total", records.size).coerceAtLeast(records.size),
                pageNo = data.int("current", fallbackPageNo).coerceAtLeast(1),
                totalPages = data.int("pages", if (records.isEmpty()) 0 else 1).coerceAtLeast(0),
            )
        }

        private fun parseRecordObject(obj: JSONObject): DormLeaveRecord = DormLeaveRecord(
            id = obj.string("id"),
            flowId = obj.string("flowId"),
            leavingId = obj.string("leavingId"),
            leavingName = obj.string("leavingName"),
            jobNo = obj.string("jobNo"),
            typeId = obj.string("typeId"),
            typeName = obj.string("typeName"),
            beginTime = obj.string("beginTimeString").ifBlank { obj.string("beginTime") },
            finishTime = obj.string("finishTimeString").ifBlank { obj.string("finishTime") },
            leavingReason = obj.string("leavingReason"),
            createTime = obj.string("createTime"),
            campusName = obj.string("campusName"),
            flowState = obj.int("flowState", -1),
            authorityStatus = obj.intOrNull("authorityStatus"),
            cancellationTime = obj.string("cancellationTime"),
            guardConfirmTime = obj.string("guardConfirmTime"),
            orgLeaderNames = obj.string("orgLeaderNames"),
        )
    }
}

private class DormCookieJar : CookieJar {
    private val store = ConcurrentHashMap<String, MutableList<Cookie>>()

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        if (cookies.isEmpty()) return
        val now = System.currentTimeMillis()
        cookies.forEach { incoming ->
            val domainKey = incoming.domain.lowercase()
            val bucket = store.computeIfAbsent(domainKey) { mutableListOf() }
            synchronized(bucket) {
                bucket.removeAll { it.name == incoming.name && it.path == incoming.path }
                if (incoming.expiresAt > now) {
                    bucket.add(incoming)
                }
            }
        }
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        val now = System.currentTimeMillis()
        val matched = mutableListOf<Cookie>()
        store.values.forEach { bucket ->
            synchronized(bucket) {
                val it = bucket.iterator()
                while (it.hasNext()) {
                    val cookie = it.next()
                    if (cookie.expiresAt <= now) {
                        it.remove()
                    } else if (cookie.matches(url)) {
                        matched.add(cookie)
                    }
                }
            }
        }
        return matched
    }

    fun clear() {
        store.clear()
    }
}
