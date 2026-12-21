package com.slu.campus.online

import android.util.Log
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONObject
import java.time.LocalDate
import java.util.Base64
import java.io.IOException
import java.net.SocketTimeoutException
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Native WebVPN + OPAC client.
 *
 * Login flow (reverse-engineered from the official WebVPN SPA, no WebView involved):
 *  1. GET  /enclient/api/users/client/auth/generateKey  -> data.enToken
 *  2. POST /enclient/api/users/auth/login {account, AES-CBC(passwd)} with Bearer enToken
 *  3. GET/POST the WebVPN-proxied OPAC login.aspx as reader number (0), then verify Borrowing.aspx
 *
 * Cookies stay only in this object's in-memory OkHttp cookie jar. Passwords are never logged here.
 */
class LibraryApi : LibraryRemote {

    private val cookieJar = LibraryCookieJar()
    private val client: OkHttpClient = Http.client.newBuilder()
        .cookieJar(cookieJar)
        .build()

    @Volatile
    private var lastSearchState: CachedSearchState? = null

    private data class CachedSearchState(
        val query: String,
        val page: Int,
        val totalPages: Int,
        val html: String,
    )

    override suspend fun login(account: String, webVpnPassword: String, opacPassword: String): LibraryWebSession {
        val loginAccount = account.trim()
        if (loginAccount.isBlank()) throw LibraryLoginException("请输入学号")
        if (webVpnPassword.isBlank()) throw LibraryLoginException("请输入 WebVPN 密码")
        val opacPwd = opacPassword.ifBlank { loginAccount }
        if (opacPwd.isBlank()) throw LibraryLoginException("请输入图书馆密码")

        clearSession()
        val webVpnHost = "${LibraryDefaults.BASE_URL}/enclient"

        // 1. Ask the official WebVPN gateway for a one-time login key.
        val keyRequest = Request.Builder()
            .url("$webVpnHost/api/users/client/auth/generateKey")
            .header("User-Agent", LibraryDefaults.USER_AGENT)
            .header("Accept", "application/json, text/plain, */*")
            .header("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.8")
            .header("UseMode", "0")
            .header("ajax-Flow", "ajaxFlow")
            .get()
            .build()
        val keyRaw = try {
            Http.execute(keyRequest, client)
        } catch (e: OnlineException) {
            throw stageFailure("获取 WebVPN 登录密钥", e)
        }
        val keyObject = parseJson(keyRaw, "WebVPN 登录服务")
        if (codeOf(keyObject) != "200") {
            throw LibraryLoginException(messageOf(keyObject, "获取 WebVPN 登录密钥失败"))
        }
        val enToken = keyObject.optJSONObject("data")?.optString("enToken").orEmpty().trim()
        val loginKey = enToken.split("-").getOrNull(2).orEmpty()
        if (enToken.isBlank() || loginKey.length !in setOf(16, 24, 32)) {
            throw LibraryLoginException("WebVPN 登录密钥格式异常，请稍后重试")
        }

        // 2. AES-CBC with key=loginKey and iv=reversed(loginKey), PKCS#7 padding, Base64 ciphertext.
        val encryptedPassword = encryptLoginPassword(webVpnPassword, loginKey)
        val payload = JSONObject()
            .put("account", loginAccount)
            .put("passwd", encryptedPassword)
        val loginRequest = Request.Builder()
            .url("$webVpnHost/api/users/auth/login")
            .header("User-Agent", LibraryDefaults.USER_AGENT)
            .header("Accept", "application/json, text/plain, */*")
            .header("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.8")
            .header("Content-Type", "application/json")
            .header("Authorization", "Bearer $enToken")
            .header("UseMode", "0")
            .header("ajax-Flow", "ajaxFlow")
            .header("userProtocolState", "1")
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()
        val loginHttp = try {
            executeRaw(loginRequest)
        } catch (e: OnlineException) {
            throw stageFailure("WebVPN 登录", e)
        }
        val loginResult = runCatching { JSONObject(loginHttp.body.trim()) }.getOrNull()
        if (loginResult == null) {
            runCatching {
                Log.w(
                    "SLULibraryApi",
                    "login non-json http=${loginHttp.status} len=${loginHttp.body.length} prefix=${loginHttp.body.take(80).replace(Regex("[A-Za-z0-9_\\-]{12,}"), "…")}",
                )
            }
            throw LibraryLoginException("WebVPN 登录失败（HTTP ${loginHttp.status}），学校服务返回了异常页面")
        }
        val loginCode = codeOf(loginResult)
        if (loginCode == "2040") {
            val data = loginResult.optJSONObject("data")
            val challengeToken = data?.optString("entoken").orEmpty().trim()
            val aesKey = challengeToken.split("-").lastOrNull().orEmpty()
            if (challengeToken.isBlank() || aesKey.length !in setOf(16, 24, 32)) {
                throw LibraryLoginException("首次登录密码修改令牌异常，请稍后重试")
            }
            val passwordLength = data?.optInt("passwordLength", 8)?.coerceAtLeast(6) ?: 8
            val strengthLevel = if (data?.has("stongLevel") == true) data.optInt("stongLevel") else null
            throw LibraryFirstLoginRequiredException(
                LibraryFirstLoginChallenge(
                    enToken = challengeToken,
                    aesKey = aesKey,
                    passwordLength = passwordLength,
                    strengthLevel = strengthLevel,
                    message = messageOf(loginResult, "首次登录，请先修改 WebVPN 默认密码"),
                ),
            )
        }
        if (loginHttp.status !in 200..299) {
            runCatching { Log.w("SLULibraryApi", "login rejected http=${loginHttp.status} code=$loginCode messages=${messageOf(loginResult, "").take(100)}") }
            throw LibraryLoginException(messageOf(loginResult, "WebVPN 登录失败（HTTP ${loginHttp.status}）"))
        }
        if (loginCode != "200") {
            runCatching { Log.w("SLULibraryApi", "login rejected code=$loginCode messages=${messageOf(loginResult, "").take(100)}") }
            throw LibraryLoginException(messageOf(loginResult, "WebVPN 登录失败"))
        }

        // 3. Through the authenticated WebVPN session, log into the OPAC as 读者号.
        val session = LibraryWebSession()
        val loginHtml = try {
            fetchHtml(session, "login.aspx", allowLoginPage = true)
        } catch (e: LibraryAuthRequiredException) {
            throw LibraryLoginException("WebVPN 已登录，但无法打开图书馆登录页")
        } catch (e: OnlineException) {
            throw stageFailure("打开图书馆登录页", e)
        }
        val fields = LibraryPageParser.formFields(loginHtml)
        if (!fields.containsKey("TextBox1") || !fields.containsKey("TextBox2")) {
            throw LibraryLoginException(if (LibraryPageParser.isLoginPage(loginHtml)) {
                "图书馆登录页缺少必要字段，请稍后重试"
            } else {
                "无法打开图书馆登录页，请稍后重试"
            })
        }
        fields["DropDownList1"] = "0"
        fields["TextBox1"] = loginAccount
        fields["TextBox2"] = opacPwd
        fields["ImageButton1.x"] = "20"
        fields["ImageButton1.y"] = "10"
        try {
            fetchHtml(session, "login.aspx", fields, allowLoginPage = true)
        } catch (e: OnlineException) {
            throw stageFailure("提交图书馆登录", e)
        }
        try {
            // A real OPAC page proves both sessions and cookies are valid.
            fetchHtml(session, "Borrowing.aspx")
        } catch (e: LibraryAuthRequiredException) {
            throw LibraryLoginException("图书馆登录失败，请检查学号和图书馆密码")
        } catch (e: LibraryParseException) {
            throw LibraryLoginException("图书馆返回页面异常，请稍后重试")
        } catch (e: OnlineException) {
            throw stageFailure("登录后加载借阅页面", e)
        }
        return session
    }

    override suspend fun changeFirstLoginPassword(
        challenge: LibraryFirstLoginChallenge,
        oldPassword: String,
        newPassword: String,
    ): String {
        if (oldPassword.isBlank()) throw LibraryLoginException("请输入原密码")
        if (newPassword.isBlank()) throw LibraryLoginException("请输入新密码")
        if (oldPassword == newPassword) throw LibraryLoginException("新密码不能与原密码相同")
        if (challenge.enToken.isBlank() || challenge.aesKey.length !in setOf(16, 24, 32)) {
            throw LibraryLoginException("首次登录密码修改令牌异常，请重新登录")
        }
        val payload = JSONObject()
            .put("oldPwd", encryptLoginPassword(oldPassword, challenge.aesKey))
            .put("newPwd", encryptLoginPassword(newPassword, challenge.aesKey))
        val request = Request.Builder()
            .url("${LibraryDefaults.BASE_URL}/enclient/api/users/auth/modifyPwd")
            .header("User-Agent", LibraryDefaults.USER_AGENT)
            .header("Accept", "application/json, text/plain, */*")
            .header("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.8")
            .header("Content-Type", "application/json")
            .header("Authorization", "Bearer ${challenge.enToken}")
            .header("UseMode", "0")
            .header("ajax-Flow", "ajaxFlow")
            .header("userProtocolState", "1")
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()
        val modifyHttp = try {
            executeRaw(request)
        } catch (e: OnlineException) {
            throw stageFailure("修改 WebVPN 密码", e)
        }
        val result = runCatching { JSONObject(modifyHttp.body.trim()) }.getOrNull()
            ?: throw LibraryLoginException("修改 WebVPN 密码失败（HTTP ${modifyHttp.status}），学校服务返回了异常页面")
        return if (codeOf(result) == "200") {
            messageOf(result, "密码修改成功，请重新登录")
        } else {
            runCatching { Log.w("SLULibraryApi", "modifyPwd rejected http=${modifyHttp.status} code=${codeOf(result)} messages=${messageOf(result, "").take(100)}") }
            throw LibraryLoginException(messageOf(result, "修改密码失败，请检查新密码是否符合学校规则"))
        }
    }

    override fun clearSession() {
        cookieJar.clear()
        lastSearchState = null
    }

    override suspend fun loans(session: LibraryWebSession): List<LibraryLoan> {
        val html = fetchHtml(session, "Borrowing.aspx")
        return LibraryPageParser.parseLoans(html).sortedWith(
            compareBy<LibraryLoan>({ it.dueLocalDate ?: LocalDate.MAX }, { it.title }),
        )
    }

    override suspend fun renew(session: LibraryWebSession, loan: LibraryLoan): String {
        val checkboxName = loan.checkboxName?.takeIf { it.isNotBlank() }
            ?: throw LibraryParseException("该图书当前不可续借")
        if (!loan.renewable) throw LibraryParseException("该图书当前不可续借")
        val html = fetchHtml(session, "Borrowing.aspx")
        val checkbox = org.jsoup.Jsoup.parse(html)
            .select("input[type=checkbox]")
            .firstOrNull { it.attr("name") == checkboxName }
            ?: throw LibraryParseException("借阅信息已变化，请刷新后再试")
        if (checkbox.hasAttr("disabled")) throw LibraryParseException("该图书当前不可续借")
        val fields = LibraryPageParser.formFields(html)
        fields[checkboxName] = checkbox.attr("value").ifBlank { "on" }
        fields["ctl00\$ContentPlaceHolder1\$XuJieBt"] = "续借"
        val resultHtml = fetchHtml(session, "Borrowing.aspx", fields)
        return LibraryPageParser.parseAlert(resultHtml)
    }

    override suspend fun history(session: LibraryWebSession): List<LibraryHistoryItem> {
        val firstHtml = fetchHtml(session, "BorrowHistory.aspx")
        val firstItems = LibraryPageParser.parseHistory(firstHtml)

        val collected = LinkedHashMap<String, LibraryHistoryItem>()
        fun addAll(items: List<LibraryHistoryItem>): Int {
            var added = 0
            items.forEach { item ->
                val key = "${item.title}|${item.callNumber}|${item.borrowDate}|${item.returnDate}|${item.renewDate}"
                if (collected.putIfAbsent(key, item) == null) added++
            }
            return added
        }
        addAll(firstItems)

        var fetchedPages = 1
        var latestHtml = firstHtml
        val maxExtraPages = 24

        // 1. School OPAC's BorrowHistory.aspx uses GridView First/Prev/Next/Last image buttons
        //    (`__doPostBack('ctl00$ContentPlaceHolder1$GridView1','Page$Next')`).
        if (LibraryPageParser.parseHistoryNextPage(firstHtml) != null) {
            for (step in 1..maxExtraPages) {
                val nextTrigger = LibraryPageParser.parseHistoryNextPage(latestHtml) ?: break
                val fields = LibraryPageParser.formFields(latestHtml)
                if (fields.isEmpty()) break
                fields["__EVENTTARGET"] = nextTrigger.first
                fields["__EVENTARGUMENT"] = nextTrigger.second
                val nextHtml = runCatching { fetchHtml(session, "BorrowHistory.aspx", fields) }.getOrNull()
                    ?: break
                latestHtml = nextHtml
                val parsed = LibraryPageParser.parseHistory(nextHtml)
                val added = addAll(parsed)
                fetchedPages++
                if (parsed.isEmpty() || added == 0) break
            }
        } else {
            // 2. Fallback for AspNetPager or numeric GridView Page$N pagers.
            val pager = LibraryPageParser.parseHistoryPager(firstHtml)
            val totalPages = pager?.totalPages?.coerceAtLeast(1) ?: 1
            if (pager != null && totalPages > 1) {
                for (page in 2..minOf(totalPages, 1 + maxExtraPages)) {
                    val fields = LibraryPageParser.formFields(latestHtml)
                    if (fields.isEmpty()) break
                    fields["__EVENTTARGET"] = pager.eventTarget
                    fields["__EVENTARGUMENT"] = "${pager.argPrefix}$page"
                    val nextHtml = runCatching { fetchHtml(session, "BorrowHistory.aspx", fields) }.getOrNull() ?: break
                    latestHtml = nextHtml
                    val parsed = LibraryPageParser.parseHistory(nextHtml)
                    val added = addAll(parsed)
                    fetchedPages++
                    if (parsed.isEmpty() || added == 0) break
                }
            }
        }

        runCatching { Log.d("SLULibraryApi", "history pages=$fetchedPages items=${collected.size}") }
        if (fetchedPages <= 1) return firstItems
        return collected.values.sortedWith(
            compareByDescending<LibraryHistoryItem> { parseLibraryDate(it.borrowDate) ?: LocalDate.MIN }
                .thenByDescending { it.borrowDate },
        )
    }

    override suspend fun search(session: LibraryWebSession, query: String): List<LibraryBookResult> {
        val first = searchPage(session, query, page = 1)
        if (first.totalPages <= 1) return first.items
        val collected = LinkedHashMap<String, LibraryBookResult>()
        first.items.forEach { collected[it.id] = it }
        val limit = first.totalPages.coerceAtMost(MAX_SEARCH_PAGES)
        for (page in 2..limit) {
            val next = searchPage(session, query, page = page)
            var added = 0
            next.items.forEach { book ->
                if (book.id !in collected) {
                    collected[book.id] = book
                    added++
                }
            }
            if (next.items.isEmpty() || added == 0) break
        }
        return collected.values.toList()
    }

    override suspend fun searchPage(session: LibraryWebSession, query: String, page: Int): LibrarySearchPage {
        val keyword = query.trim()
        if (keyword.isBlank()) return LibrarySearchPage("", 1, 1, emptyList())
        if (keyword.length > 100) throw LibraryParseException("检索词过长，请控制在 100 字以内")
        val requestedPage = page.coerceAtLeast(1)

        // Reuse the latest Search.aspx viewstate when paging within the same keyword.
        val cached = lastSearchState?.takeIf { it.query == keyword }
        val targetHtml = if (cached != null && requestedPage > 1) {
            val clamped = requestedPage.coerceAtMost(cached.totalPages.coerceAtLeast(1))
            val pageFields = LibraryPageParser.formFields(cached.html)
            pageFields["__EVENTTARGET"] = "ctl00\$ContentPlaceHolder1\$AspNetPager1"
            pageFields["__EVENTARGUMENT"] = clamped.toString()
            pageFields["ctl00\$ContentPlaceHolder1\$TBSerchWord"] = keyword
            fetchHtml(session, "Search.aspx", pageFields)
        } else {
            val formHtml = fetchHtml(session, "Search.aspx")
            val fields = LibraryPageParser.formFields(formHtml)
            fields["ctl00\$ContentPlaceHolder1\$TBSerchWord"] = keyword
            fields["ctl00\$ContentPlaceHolder1\$SearchButton.x"] = "20"
            fields["ctl00\$ContentPlaceHolder1\$SearchButton.y"] = "10"
            val firstHtml = fetchHtml(session, "Search.aspx", fields)
            if (requestedPage == 1) {
                firstHtml
            } else {
                val pages = LibraryPageParser.parseSearchPageCount(firstHtml).coerceIn(1, MAX_SEARCH_PAGES)
                val clamped = requestedPage.coerceAtMost(pages)
                if (clamped <= 1) {
                    firstHtml
                } else {
                    val pageFields = LibraryPageParser.formFields(firstHtml)
                    pageFields["__EVENTTARGET"] = "ctl00\$ContentPlaceHolder1\$AspNetPager1"
                    pageFields["__EVENTARGUMENT"] = clamped.toString()
                    pageFields["ctl00\$ContentPlaceHolder1\$TBSerchWord"] = keyword
                    fetchHtml(session, "Search.aspx", pageFields)
                }
            }
        }

        val items = LibraryPageParser.parseSearchResults(targetHtml)
        val totalPages = maxOf(
            LibraryPageParser.parseSearchPageCount(targetHtml).coerceIn(1, MAX_SEARCH_PAGES),
            cached?.totalPages ?: 1,
            1,
        )
        val effectivePage = requestedPage.coerceIn(1, totalPages)
        lastSearchState = CachedSearchState(
            query = keyword,
            page = effectivePage,
            totalPages = totalPages,
            html = targetHtml,
        )
        runCatching { Log.d("SLULibraryApi", "searchPage page=$effectivePage/$totalPages items=${items.size}") }
        return LibrarySearchPage(
            query = keyword,
            page = effectivePage,
            totalPages = totalPages,
            items = items,
        )
    }

    override suspend fun book(session: LibraryWebSession, id: String): LibraryBookDetail {
        if (!Regex("""[A-Za-z0-9_-]{1,64}""").matches(id)) {
            throw LibraryParseException("图书编号无效")
        }
        return LibraryPageParser.parseBookDetail(fetchHtml(session, "Book.aspx?id=$id"), id)
    }

    private suspend fun fetchHtml(
        session: LibraryWebSession,
        page: String,
        postFields: Map<String, String>? = null,
        allowLoginPage: Boolean = false,
    ): String {
        val prefix = normalizePrefix(session.prefix)
        val url = LibraryDefaults.BASE_URL + prefix + "/" + page
        val builder = Request.Builder()
            .url(url)
            .header("User-Agent", session.userAgent.ifBlank { LibraryDefaults.USER_AGENT })
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            .header("Accept-Language", "zh-CN,zh;q=0.9")
        if (postFields != null) {
            val body = FormBody.Builder().apply {
                postFields.forEach { (name, value) -> add(name, value) }
            }.build()
            builder.post(body)
        } else {
            builder.get()
        }
        val html = Http.execute(builder.build(), client)
        if (!allowLoginPage && (LibraryPageParser.isLoginPage(html) || !html.contains("ctl00_ContentPlaceHolder1"))) {
            throw LibraryAuthRequiredException()
        }
        if (html.isBlank()) throw LibraryAuthRequiredException()
        return html
    }

    private fun parseJson(raw: String, serviceName: String): JSONObject {
        return try {
            JSONObject(raw.trim())
        } catch (_: Exception) {
            throw LibraryLoginException("$serviceName 返回了无法识别的内容，请稍后重试")
        }
    }

    private fun codeOf(obj: JSONObject): String = obj.opt("code")?.toString().orEmpty()

    private fun messageOf(obj: JSONObject, fallback: String): String =
        obj.optString("messages").ifBlank { obj.optString("message") }.ifBlank { fallback }

    /** Keeps the failing stage and HTTP status visible while avoiding credentials/tokens in logs. */
    private fun stageFailure(stage: String, error: OnlineException): LibraryLoginException {
        runCatching { Log.w("SLULibraryApi", "$stage failed: http=${error.code} sessionExpired=${error.sessionExpired}") }
        val detail = when (error.code) {
            401 -> "学校服务器要求重新认证（HTTP 401）"
            403 -> "学校服务器拒绝访问（HTTP 403）"
            null -> error.message ?: "网络或服务异常"
            else -> "HTTP ${error.code}：${error.message ?: "服务异常"}"
        }
        return LibraryLoginException("${stage}失败：$detail")
    }

    /** Raw HTTP response so account-specific non-2xx JSON (e.g. first-login 2040) can still be handled. */
    private suspend fun executeRaw(request: Request): RawHttpResponse = suspendCancellableCoroutine { continuation ->
        val call = client.newCall(request)
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (!continuation.isActive) return
                val mapped = when (e) {
                    is SocketTimeoutException -> OnlineException("请求超时，请检查网络后重试")
                    else -> OnlineException("网络连接失败，请检查网络后重试")
                }
                continuation.resumeWithException(mapped)
            }

            override fun onResponse(call: Call, response: Response) {
                try {
                    response.use { resp ->
                        val body = resp.body?.string().orEmpty()
                        if (continuation.isActive) continuation.resume(RawHttpResponse(resp.code, body))
                    }
                } catch (_: Exception) {
                    if (continuation.isActive) {
                        continuation.resumeWithException(OnlineException("读取学校响应失败，请稍后重试"))
                    }
                }
            }
        })
    }

    private data class RawHttpResponse(val status: Int, val body: String)

    private fun encryptLoginPassword(password: String, loginKey: String): String {
        return try {
            val keyBytes = loginKey.toByteArray(Charsets.UTF_8)
            val ivBytes = loginKey.reversed().toByteArray(Charsets.UTF_8)
            val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
            cipher.init(
                Cipher.ENCRYPT_MODE,
                SecretKeySpec(keyBytes, "AES"),
                IvParameterSpec(ivBytes),
            )
            val encrypted = cipher.doFinal(password.toByteArray(Charsets.UTF_8))
            Base64.getEncoder().encodeToString(encrypted)
        } catch (_: Exception) {
            throw LibraryLoginException("WebVPN 密码加密失败，请稍后重试")
        }
    }

    private fun normalizePrefix(raw: String): String {
        val value = raw.trim().trimEnd('/')
        if (!Regex("""/http/webvpn[0-9a-fA-F]{16,}""").matches(value)) {
            throw LibraryParseException("WebVPN 图书馆地址前缀无效，请重新登录")
        }
        return value
    }

    private class LibraryCookieJar : CookieJar {
        private val cookies = mutableListOf<Cookie>()

        override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
            synchronized(this) {
                cookies.forEach { incoming ->
                    val index = this.cookies.indexOfFirst {
                        it.name == incoming.name && it.domain == incoming.domain && it.path == incoming.path
                    }
                    if (index >= 0) this.cookies[index] = incoming else this.cookies.add(incoming)
                }
            }
        }

        override fun loadForRequest(url: HttpUrl): List<Cookie> = synchronized(this) {
            cookies.filter { it.matches(url) }
        }

        fun clear() = synchronized(this) { cookies.clear() }
    }

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private const val MAX_SEARCH_PAGES = 500
    }
}
